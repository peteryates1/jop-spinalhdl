// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system
import jop.config._
import hw._

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._
import spinal.lib.memory.sdram._
import spinal.lib.memory.sdram.sdr._
import jop.io.{SyncIn, SyncOut}
import jop.memory.{BmbSdramCtrl32, SdramDeviceInfo}

/**
 * JOP Core with SDR SDRAM Backend
 *
 * Complete JOP system using BmbSdramCtrl32 for external 16-bit SDRAM.
 * The BmbSdramCtrl32 handles 32-bit BMB to 16-bit SDRAM width conversion
 * internally by issuing two SDRAM operations per 32-bit transaction.
 *
 * I/O subsystem (Sys, Uart) is internal to JopCore.
 *
 * Target: W9825G6JH6 on QMTECH EP4CGX150 board.
 */
case class JopCoreWithSdram(
  config: JopCoreConfig = JopCoreConfig(),
  memDevice: MemoryDevice = MemoryDevice.W9825G6JH6,
  useAlteraCtrl: Boolean = false,
  clockFreqHz: Long = 100000000L,
  romInit: Option[Seq[BigInt]] = None,
  ramInit: Option[Seq[BigInt]] = None,
  jbcInit: Option[Seq[BigInt]] = None,
  /** BmbSdramCtrl32's command register (status item 73); None = its default,
    * which follows `useAlteraCtrl`. A simulation sets Some(true) to run the
    * Altera boards' command timing against SdramCtrlNoCke. */
  registerSdramCmd: Option[Boolean] = None
) extends Component {

  val io = new Bundle {
    // SDRAM interface (directly exposed)
    val sdram = master(SdramInterface(SdramDeviceInfo.layoutFor(memDevice)))

    // CmpSync interface
    val syncIn  = in(SyncOut())
    val syncOut = out(SyncIn())

    // Watchdog from Sys
    val wd = out Bits(32 bits)

    // UART
    val txd = out Bool()
    val rxd = in Bool()

    // Pipeline status
    val pc        = out UInt(config.pcWidth bits)
    val jpc       = out UInt((config.jpcWidth + 1) bits)
    val instr     = out Bits(config.instrWidth bits)
    val jfetch    = out Bool()
    val jopdfetch = out Bool()

    // Stack outputs
    val aout      = out Bits(config.dataWidth bits)
    val bout      = out Bits(config.dataWidth bits)

    // Memory controller status
    val memBusy   = out Bool()

    // Debug: UART TX snoop
    val uartTxData  = out Bits(8 bits)
    val uartTxValid = out Bool()

    // Memory controller debug
    val debugMemState = out UInt(5 bits)
    val debugMemHandleActive = out Bool()
    val debugFillBusy = out Bool()   // SDR block-fill in progress (GC zeroing)
    val debugFillStart = out UInt(config.memConfig.addressWidth bits)
    val debugFillEnd   = out UInt(config.memConfig.addressWidth bits)

    // BMB debug
    val bmbCmdValid  = out Bool()
    val bmbCmdReady  = out Bool()
    val bmbCmdAddr   = out UInt(config.memConfig.bmbParameter.access.addressWidth bits)
    val bmbCmdOpcode = out Bits(1 bits)
    val bmbRspValid  = out Bool()
    val bmbRspLast   = out Bool()
    val bmbRspData   = out Bits(32 bits)

    // SDRAM controller debug
    val debugSdramCtrl = out(new Bundle {
      val sendingHigh   = Bool()
      val burstActive   = Bool()
      val ctrlCmdValid  = Bool()
      val ctrlCmdReady  = Bool()
      val ctrlCmdWrite  = Bool()
      val ctrlRspValid  = Bool()
      val ctrlRspIsHigh = Bool()
      val lowHalfData   = Bits(16 bits)
    })
  }

  // JOP Core core
  val jopCore = JopCore(config, romInit, ramInit, jbcInit)

  // 32-bit BMB to 16-bit SDRAM bridge (handles width conversion internally)
  val sdramCtrl = BmbSdramCtrl32(
    bmbParameter = config.memConfig.bmbParameter,
    layout = SdramDeviceInfo.layoutFor(memDevice),
    timing = SdramDeviceInfo.timingFor(memDevice),
    CAS = memDevice.casLatency,
    useAlteraCtrl = useAlteraCtrl,
    clockFreqHz = clockFreqHz,
    registerCmd = registerSdramCmd
  )

  // Connect JOP BMB directly to SDRAM controller
  sdramCtrl.io.bmb <> jopCore.io.bmb

  // Block-fill sideband: connect the core's fill master to the SDRAM backend,
  // or tie the backend's fill request off when the core has no fill port.
  io.debugFillBusy := sdramCtrl.io.fill.busy
  io.debugFillStart := sdramCtrl.io.fill.start
  io.debugFillEnd := sdramCtrl.io.fill.end
  jopCore.io.fill match {
    case Some(f) => f <> sdramCtrl.io.fill
    case None =>
      sdramCtrl.io.fill.cmd   := False
      sdramCtrl.io.fill.start := 0
      sdramCtrl.io.fill.end   := 0
      sdramCtrl.io.fill.value := 0
  }

  // SDRAM interface
  io.sdram <> sdramCtrl.io.sdram

  // CmpSync passthrough
  jopCore.io.syncIn := io.syncIn
  io.syncOut := jopCore.io.syncOut

  // UART passthrough (via dynamic devicePins)
  if (jopCore.hasDeviceOf(DeviceType.Uart)) {
    io.txd := jopCore.devicePinOf[Bool](DeviceType.Uart, "txd")
    jopCore.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.rxd
  } else {
    io.txd := True  // Idle when no UART
  }

  // Watchdog passthrough
  io.wd := jopCore.io.wd

  // Pipeline outputs
  io.pc := jopCore.io.pc
  io.jpc := jopCore.io.jpc
  io.instr := jopCore.io.instr
  io.jfetch := jopCore.io.jfetch
  io.jopdfetch := jopCore.io.jopdfetch

  io.aout := jopCore.io.aout
  io.bout := jopCore.io.bout

  io.memBusy := jopCore.io.memBusy

  // Memory controller debug
  io.debugMemState := jopCore.io.debugMemState
  io.debugMemHandleActive := jopCore.io.debugMemHandleActive

  // Debug passthrough
  io.uartTxData := jopCore.io.uartTxData
  io.uartTxValid := jopCore.io.uartTxValid

  // Tie unused debug inputs
  jopCore.io.debugRamAddr := 0
  jopCore.io.debugHalt := False

  // Tie off snoop (single-core, no other cores to snoop from)
  jopCore.io.snoopIn.foreach { si =>
    si.valid   := False
    si.isArray := False
    si.handle  := 0
    si.index   := 0
  }

  // BMB debug
  io.bmbCmdValid := jopCore.io.bmb.cmd.valid
  io.bmbCmdReady := jopCore.io.bmb.cmd.ready
  io.bmbCmdAddr := jopCore.io.bmb.cmd.fragment.address
  io.bmbCmdOpcode := jopCore.io.bmb.cmd.fragment.opcode.asBits.resized
  io.bmbRspValid := jopCore.io.bmb.rsp.valid
  io.bmbRspLast := jopCore.io.bmb.rsp.last
  io.bmbRspData := jopCore.io.bmb.rsp.fragment.data

  // SDRAM controller debug (wire individually — SpinalHDL can't assign anonymous Bundles)
  io.debugSdramCtrl.sendingHigh   := sdramCtrl.io.debug.sendingHigh
  io.debugSdramCtrl.burstActive   := sdramCtrl.io.debug.burstActive
  io.debugSdramCtrl.ctrlCmdValid  := sdramCtrl.io.debug.ctrlCmdValid
  io.debugSdramCtrl.ctrlCmdReady  := sdramCtrl.io.debug.ctrlCmdReady
  io.debugSdramCtrl.ctrlCmdWrite  := sdramCtrl.io.debug.ctrlCmdWrite
  io.debugSdramCtrl.ctrlRspValid  := sdramCtrl.io.debug.ctrlRspValid
  io.debugSdramCtrl.ctrlRspIsHigh := sdramCtrl.io.debug.ctrlRspIsHigh
  io.debugSdramCtrl.lowHalfData   := sdramCtrl.io.debug.lowHalfData
}

/**
 * Generate Verilog for JopCoreWithSdram
 */
object JopCoreWithSdramVerilog extends App {
  SpinalConfig(
    mode = Verilog,
    targetDirectory = jop.generate.BuildLayout.default.standaloneDir("JopCoreWithSdram"),
    defaultClockDomainFrequency = FixedFrequency(100 MHz)
  ).generate(JopCoreWithSdram())
}
