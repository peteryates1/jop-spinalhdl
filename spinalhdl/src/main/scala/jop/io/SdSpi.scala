// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._

/**
 * SPI-mode SD card controller with JOP I/O register interface.
 *
 * This is a raw SPI master for SD cards in SPI mode. Software handles
 * the SD protocol (CMD0, CMD8, ACMD41, etc.); hardware handles byte-level
 * SPI shifting and chip-select control.
 *
 * SPI Mode 0: CPOL=0, CPHA=0. SCLK idles low. Data is sampled on the
 * rising edge and shifted out on the falling edge, so MOSI holds across the
 * edge the card samples it on. MSB first.
 *
 * Pin mapping (directly on SD card):
 *   sd_clk      -> SCLK output
 *   sd_cmd_din  -> MOSI output
 *   sd_d[0]_dout -> MISO input
 *   sd_d[3]_cs  -> CS active-low output
 *   sd_cd       -> Card detect input (active low)
 *
 * Register map (4-bit sub-address):
 *   0x0 read  -- Status: bit0=busy, bit1=cardPresent, bit2=intEnable
 *   0x0 write -- Control: bit0=csAssert (1=CS low), bit1=intEnable
 *   0x1 read  -- RX byte (last received) [7:0]
 *   0x1 write -- TX byte (starts 8-bit SPI transfer) [7:0]
 *   0x2 read  -- Clock divider [15:0]
 *   0x2 write -- Set clock divider [15:0]
 *
 * SPI_CLK = sys_clk / (2 * (divider + 1)).
 * Default divider=199 gives ~200 kHz at 80 MHz (safe for SD init <= 400 kHz).
 *
 * @param clkDivInit Initial value for the clock divider register
 */
case class SdSpi(clkDivInit: Int = 199) extends Component with HasBusIo {
  val bus = new Bundle {
    val addr   = in UInt(2 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
    val interrupt = out Bool()
  }

  val io = new Bundle {
    val sclk = out Bool()
    val mosi = out Bool()
    val miso = in Bool()
    val cs   = out Bool()     // Active low
    val cd   = in Bool()      // Card detect (active low)
  }

  // ========================================================================
  // Card Detect (active-low input, 2-stage synchronizer)
  // ========================================================================

  val cdSync = BufferCC(io.cd, init = True)
  val cardPresent = !cdSync

  // ========================================================================
  // Control Registers
  // ========================================================================

  val csAssertReg = Reg(Bool()) init(False)    // 1 = CS driven low
  val intEnableReg = Reg(Bool()) init(False)
  val clkDivReg = Reg(UInt(16 bits)) init(clkDivInit)

  // CS output: active low, so invert csAssertReg
  io.cs := !csAssertReg

  // ========================================================================
  // SPI Engine (Mode 0: CPOL=0, CPHA=0)
  // ========================================================================

  val busy = Reg(Bool()) init(False)
  val sclkReg = Reg(Bool()) init(False)
  val shiftReg = Reg(Bits(8 bits)) init(0xFF)
  val rxData = Reg(Bits(8 bits)) init(0)
  val bitCounter = Reg(UInt(4 bits)) init(0)
  val divCounter = Reg(UInt(16 bits)) init(0)
  // MISO as sampled on the last rising edge; shifted in on the falling edge
  val misoBit = Reg(Bool()) init(True)

  // SCLK idles low when not busy
  io.sclk := sclkReg
  // MOSI always reflects shift register MSB
  io.mosi := shiftReg(7)

  when(busy) {
    divCounter := divCounter + 1
    when(divCounter === clkDivReg) {
      divCounter := 0
      sclkReg := !sclkReg

      // The card samples MOSI on the rising edge, so MOSI (shiftReg's MSB)
      // may change only on the falling edge. Shifting on the rising edge, as
      // this engine once did, moved MOSI on the same clock edge that raised
      // SCLK -- zero hold time at the card (status item 65).
      when(!sclkReg) {
        // Rising edge of SCLK: sample MISO; MOSI holds
        misoBit := io.miso
      } otherwise {
        // Falling edge of SCLK: shift -- next MOSI bit out, sampled bit in
        val shifted = shiftReg(6 downto 0) ## misoBit
        shiftReg := shifted
        bitCounter := bitCounter + 1
        when(bitCounter === 7) {
          // 8 bits done: latch received byte (MSB = first bit received)
          busy := False
          sclkReg := False
          rxData := shifted
        }
      }
    }
  }

  // ========================================================================
  // Interrupt Generation
  // ========================================================================

  // Pulse on falling edge of busy when intEnable is set
  val busyDly = RegNext(busy) init(False)
  bus.interrupt := intEnableReg && !busy && busyDly

  // ========================================================================
  // Register Read Mux
  // ========================================================================

  bus.rdData := 0
  switch(bus.addr) {
    is(0) {
      // Status: bit0=busy, bit1=cardPresent, bit2=intEnable
      bus.rdData(0) := busy
      bus.rdData(1) := cardPresent
      bus.rdData(2) := intEnableReg
    }
    is(1) {
      // RX byte
      bus.rdData(7 downto 0) := rxData
    }
    is(2) {
      // Clock divider
      bus.rdData(15 downto 0) := clkDivReg.asBits
    }
  }

  // ========================================================================
  // Register Write Handling
  // ========================================================================

  when(bus.wr) {
    switch(bus.addr) {
      is(0) {
        // Control: bit0=csAssert, bit1=intEnable
        csAssertReg := bus.wrData(0)
        intEnableReg := bus.wrData(1)
      }
      is(1) {
        // TX byte: load shift register, start transfer
        shiftReg := bus.wrData(7 downto 0)
        busy := True
        bitCounter := 0
        divCounter := 0
        sclkReg := False
      }
      is(2) {
        // Clock divider
        clkDivReg := bus.wrData(15 downto 0).asUInt
      }
    }
  }

  // HasBusIo implementation
  override def busAddr: UInt   = bus.addr
  override def busRd: Bool     = bus.rd
  override def busWr: Bool     = bus.wr
  override def busWrData: Bits = bus.wrData
  override def busRdData: Bits = bus.rdData
  override def busInterrupts: Seq[Bool] = Seq(bus.interrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}
