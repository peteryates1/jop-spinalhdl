// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * VGA controller with BMB master DMA for reading an RGB565 framebuffer
 * from SDRAM, plus a JOP I/O register interface for CPU control.
 *
 * Two interfaces:
 *   1. JOP I/O registers (system clock domain) for CPU control
 *   2. BMB master port (system clock domain) for DMA reads from SDRAM
 *
 * Reads a 640x480 RGB565 framebuffer and outputs standard VGA signals
 * through a CDC FIFO into the pixel clock domain (25 MHz).
 *
 * Register map (sub-addresses relative to assigned I/O device slot):
 *   0x0 read  -- Status: bit0=enabled, bit1=vsyncPending, bit2=underrun
 *   0x0 write -- Control: bit0=enable, bit1=clearVsync
 *   0x1 read  -- Framebuffer base address
 *   0x1 write -- Set framebuffer base address (word-aligned)
 *   0x2 read  -- Framebuffer size in bytes
 *   0x2 write -- Set framebuffer size (default: 640x480x2 = 614400)
 *   0x3       -- Reserved (H timing)
 *   0x4       -- Reserved (V timing)
 *
 * @param bmbParam  BMB parameters (must match system arbiter requirements)
 * @param vgaCd     Pixel clock domain (25 MHz for 640x480@60Hz)
 * @param fifoDepth CDC FIFO depth in 32-bit words (must be power of 2, >= 2)
 */
case class VgaBmbDma(
  bmbParam: BmbParameter,
  vgaCd: ClockDomain,
  fifoDepth: Int = 512
) extends Component with HasBusIo {

  val bus = new Bundle {
    val addr   = in UInt(2 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
    val bmb = master(Bmb(bmbParam))
    val vsyncInterrupt = out Bool()
  }

  val io = new Bundle {
    val vgaHsync = out Bool()
    val vgaVsync = out Bool()
    val vgaR     = out Bits(5 bits)
    val vgaG     = out Bits(6 bits)
    val vgaB     = out Bits(5 bits)
  }

  // ========================================================================
  // VGA 640x480@60Hz Timing Constants
  // ========================================================================

  val hActive    = 640
  val hSyncStart = 656
  val hSyncEnd   = 752
  val hTotal     = 800

  val vActive    = 480
  val vSyncStart = 490
  val vSyncEnd   = 492
  val vTotal     = 525

  // ========================================================================
  // DMA Configuration
  // ========================================================================

  // Burst length in bytes: determined by lengthWidth from BMB parameters.
  // lengthWidth encodes (length - 1), so max burst = (1 << lengthWidth) bytes.
  // JOP with burstLen=4 has lengthWidth=4, so max burst = 16 bytes = 4 words.
  val burstBytes = 1 << bmbParam.access.lengthWidth
  val burstWords = burstBytes / (bmbParam.access.dataWidth / 8)
  val maxPending = 4

  // ========================================================================
  // Control Registers (system clock domain)
  // ========================================================================

  val enabled       = Reg(Bool()) init(False)
  val baseAddr      = Reg(UInt(bmbParam.access.addressWidth bits)) init(0)
  val fbSize        = Reg(UInt(bmbParam.access.addressWidth bits)) init(614400)
  val vsyncPending  = Reg(Bool()) init(False)
  val underrunFlag  = Reg(Bool()) init(False)

  // ========================================================================
  // CDC FIFO (system clock -> pixel clock)
  // ========================================================================

  val fifo = StreamFifoCC(
    dataType = Bits(32 bits),
    depth = fifoDepth,
    pushClock = ClockDomain.current,
    popClock = vgaCd
  )

  // ========================================================================
  // DMA Engine (system clock domain)
  // ========================================================================

  val offset       = Reg(UInt(bmbParam.access.addressWidth bits)) init(0)
  val pendingCount = Reg(UInt(log2Up(maxPending + 1) bits)) init(0)
  val frameDone    = Reg(Bool()) init(False)

  // Backpressure: stop issuing when FIFO is nearly full.
  // Reserve space for all in-flight bursts plus current burst.
  val fifoSpaceOk = fifo.io.pushOccupancy < (fifoDepth - (maxPending + 1) * burstWords)
  val pendingOk   = pendingCount < maxPending

  // BMB command generation — stop after reading one full frame
  bus.bmb.cmd.valid   := enabled && pendingOk && fifoSpaceOk && !frameDone
  bus.bmb.cmd.opcode  := B(Bmb.Cmd.Opcode.READ, 1 bits)
  bus.bmb.cmd.address := baseAddr + offset
  bus.bmb.cmd.length  := U(burstBytes - 1, bmbParam.access.lengthWidth bits)
  bus.bmb.cmd.last    := True
  bus.bmb.cmd.source  := U(0, bmbParam.access.sourceWidth bits)
  bus.bmb.cmd.context := B(0, bmbParam.access.contextWidth bits)
  if (bmbParam.access.canWrite) {
    bus.bmb.cmd.data := B(0, bmbParam.access.dataWidth bits)
    if (bmbParam.access.canMask) {
      bus.bmb.cmd.mask := B(0, bmbParam.access.maskWidth bits)
    }
  }

  when(bus.bmb.cmd.fire) {
    val nextOffset = offset + burstBytes
    when(nextOffset >= fbSize) {
      frameDone := True
    } otherwise {
      offset := nextOffset
    }
  }

  // Pending transaction tracking
  val cmdFire = bus.bmb.cmd.fire
  val rspLast = bus.bmb.rsp.fire && bus.bmb.rsp.last
  when(cmdFire && !rspLast) {
    pendingCount := pendingCount + 1
  } elsewhen (!cmdFire && rspLast) {
    pendingCount := pendingCount - 1
  }

  // BMB response handling: push data into CDC FIFO.
  // The FIFO push stream mirrors the BMB response handshake directly:
  // push.valid = rsp.valid, rsp.ready = push.ready. The FIFO accepts
  // data when both valid and ready are asserted (same as Stream protocol).
  fifo.io.push.valid   := bus.bmb.rsp.valid
  fifo.io.push.payload := bus.bmb.rsp.data
  bus.bmb.rsp.ready     := fifo.io.push.ready

  // ========================================================================
  // Pixel Clock Domain (25 MHz VGA output)
  // ========================================================================

  val vgaArea = new ClockingArea(vgaCd) {
    val hCounter = Reg(UInt(log2Up(hTotal) bits)) init(0)
    val vCounter = Reg(UInt(log2Up(vTotal) bits)) init(0)

    val hWillOverflow = hCounter === (hTotal - 1)

    when(hWillOverflow) {
      hCounter := 0
      when(vCounter === (vTotal - 1)) {
        vCounter := 0
      } otherwise {
        vCounter := vCounter + 1
      }
    } otherwise {
      hCounter := hCounter + 1
    }

    val hSync  = !(hCounter >= hSyncStart && hCounter < hSyncEnd)
    val vSync  = !(vCounter >= vSyncStart && vCounter < vSyncEnd)
    val active = hCounter < hActive && vCounter < vActive

    // Pixel unpacking: 2 RGB565 pixels per 32-bit word
    // halfSel=False: pop cycle (first pixel), halfSel=True: second pixel
    val halfSel = Reg(Bool()) init(False)
    val wordReg = Reg(Bits(32 bits)) init(0)
    val underrun = Reg(Bool()) init(False)

    fifo.io.pop.ready := False
    when(active) {
      when(!halfSel) {
        // First pixel: pop new word from FIFO
        fifo.io.pop.ready := True
        when(fifo.io.pop.valid) {
          wordReg := fifo.io.pop.payload
          halfSel := True
          underrun := False
        } otherwise {
          underrun := True
        }
      } otherwise {
        // Second pixel: use high 16 bits, no FIFO pop needed
        halfSel := False
      }
    } otherwise {
      halfSel := False
      // Drain stale data from FIFO during early vertical blanking
      // (between end of active and DMA restart point)
      when(vCounter >= vActive && vCounter < vSyncEnd) {
        fifo.io.pop.ready := fifo.io.pop.valid
      }
    }

    // Pixel selection: use combinational FIFO payload for the first pixel
    // (pop cycle) to avoid 1-cycle register latency. For the second pixel,
    // use the registered word.
    val popFiring = active && !halfSel && fifo.io.pop.valid
    val pixel = Mux(popFiring, fifo.io.pop.payload(15 downto 0),
                Mux(halfSel, wordReg(31 downto 16),
                    B(0, 16 bits)))

    val displayActive = active && !underrun
    io.vgaR     := Mux(displayActive, pixel(15 downto 11), B"5'd0")
    io.vgaG     := Mux(displayActive, pixel(10 downto 5), B"6'd0")
    io.vgaB     := Mux(displayActive, pixel(4 downto 0), B"5'd0")
    io.vgaHsync := hSync
    io.vgaVsync := vSync

    // DMA restart signal: at end of vsync (start of back porch).
    // This gives 33 lines (26,400 pixel clocks) for DMA to pre-fill FIFO
    // before active display begins.
    val dmaRestart = (vCounter === vSyncEnd) && (hCounter === 0)
  }

  // ========================================================================
  // DMA Restart (pixel clock -> system clock)
  // ========================================================================
  // Restart DMA at end of vsync (start of back porch), giving 33 lines
  // (~8000 system clocks) to pre-fill FIFO before active display begins.

  val dmaRestartSync = BufferCC(vgaArea.dmaRestart, False)
  val dmaRestartRise = dmaRestartSync.rise(False)
  when(dmaRestartRise) {
    offset := 0
    frameDone := False
  }

  // ========================================================================
  // VSync Interrupt (pixel clock -> system clock)
  // ========================================================================

  val vsyncSync = BufferCC(vgaArea.vSync, True)
  val vsyncFall = vsyncSync.fall(True)
  when(vsyncFall) {
    vsyncPending := True
  }
  bus.vsyncInterrupt := vsyncFall

  // ========================================================================
  // Underrun Detection (pixel clock -> system clock)
  // ========================================================================

  val underrunSync = BufferCC(vgaArea.underrun, False)
  when(underrunSync.rise(False)) {
    underrunFlag := True
  }

  // ========================================================================
  // Register Read Mux
  // ========================================================================

  // By name: the map is jop.io.VgaDmaRegs, which Const.java and VgaDma.java
  // share (status item 211).
  import VgaDmaRegs.{Status, Ctrl}
  bus.rdData := 0
  switch(bus.addr) {
    is(VgaDmaRegs.STATUS) {
      bus.rdData(Status.ENABLED)       := enabled
      bus.rdData(Status.VSYNC_PENDING) := vsyncPending
      bus.rdData(Status.UNDERRUN)      := underrunFlag
    }
    is(VgaDmaRegs.BASE) {
      // Framebuffer base address
      bus.rdData := baseAddr.asBits.resized
    }
    is(VgaDmaRegs.SIZE) {
      // Framebuffer size
      bus.rdData := fbSize.asBits.resized
    }
  }

  // ========================================================================
  // Register Write Handling
  // ========================================================================

  when(bus.wr) {
    switch(bus.addr) {
      is(VgaDmaRegs.STATUS) {
        enabled := bus.wrData(Ctrl.ENABLE)
        when(bus.wrData(Ctrl.CLEAR_VSYNC)) {
          vsyncPending := False
        }
      }
      is(VgaDmaRegs.BASE) {
        // Set framebuffer base address
        baseAddr := U(bus.wrData).resized
      }
      is(VgaDmaRegs.SIZE) {
        // Set framebuffer size
        fbSize := U(bus.wrData).resized
      }
    }
  }

  // HasBusIo implementation
  override def busAddr: UInt   = bus.addr
  override def busRd: Bool     = bus.rd
  override def busWr: Bool     = bus.wr
  override def busWrData: Bits = bus.wrData
  override def busRdData: Bits = bus.rdData
  override def busInterrupts: Seq[Bool] = Seq(bus.vsyncInterrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
  override def busDmaBmb: Option[Bmb] = Some(bus.bmb)
}
