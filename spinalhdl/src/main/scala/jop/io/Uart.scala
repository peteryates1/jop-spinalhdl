// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.com.uart._
import jop.debug.DebugLink

/**
 * UART I/O device — matches VHDL sc_uart.vhd
 *
 * Provides buffered UART TX and RX with register bus interface.
 * TX and RX each have FIFOs.
 *
 * Register map (bus.addr, 2 registers):
 *   0x0 read  — Status: bit 0 = TDRE, bit 1 = RDRF, bit 2 = TX int enabled, bit 3 = RX int enabled
 *   0x0 write — Interrupt control: bit 0 = TX int enable, bit 1 = RX int enable
 *   0x1 read  — RX data (consumes from RX FIFO)
 *   0x1 write — TX data (pushes to TX FIFO)
 *
 * @param baudRate UART baud rate in Hz
 * @param clkFreq Clock frequency (avoids dependency on ClockDomain frequency)
 * @param debug   Its line can be the debugger's (jop.debug.DebugLink)
 */
case class Uart(baudRate: Int = 1000000, clkFreq: HertzNumber = HertzNumber(100000000), debug: Boolean = false)
    extends Component with HasBusIo {
  val bus = new Bundle {
    val addr   = in UInt(1 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
    val rxInterrupt = out Bool()
    val txInterrupt = out Bool()
  }

  val io = new Bundle {
    val txd = out Bool()
    val rxd = in  Bool()
  }
  val link = debug generate master(DebugLink())

  // UART controller with 5x oversampling.
  //
  // JopUartCtrl, not SpinalHDL's UartCtrl: the latter divides the clock by an
  // INTEGER, which cannot express 2 Mbaud on either 91.676 MHz (Wukong DDR3,
  // +1.86 %) or 75 MHz (A-E115FB, +7.14 % — which is why that board's notes say
  // 2 M "does NOT work"). JopUartCtrl uses a fractional accumulator and is
  // exact to about one part in 10^7 on any clock. Same UartCtrlTx/UartCtrlRx
  // underneath, same 8N1 frame.
  val uartCtrl = JopUartCtrl(baudRate, clkFreq, UartCtrlGenerics(
    preSamplingSize = 1, samplingSize = 3, postSamplingSize = 1
  ), dropInBreak = !debug)
  uartCtrl.io.writeBreak := False

  // TX FIFO
  val txFifo = StreamFifo(Bits(8 bits), 16)
  if (!debug) {
    uartCtrl.io.write.valid := txFifo.io.pop.valid
    uartCtrl.io.write.payload := txFifo.io.pop.payload
    txFifo.io.pop.ready := uartCtrl.io.write.ready
  }

  // RX FIFO: UartCtrl.read.valid is a ONE-CYCLE PULSE (RegNext(False)),
  // so we must buffer it. Matches VHDL sc_uart which uses a FIFO for RX.
  // 512 entries: at 2 Mbaud, provides ~2.5 ms of buffering. This prevents
  // overflow during DDR3 write stalls where the microcode blocks on 'wait'
  // while the host continues streaming.
  val rxFifo = StreamFifo(Bits(8 bits), 512)
  if (!debug) rxFifo.io.push.valid := uartCtrl.io.read.valid
  rxFifo.io.push.payload := uartCtrl.io.read.payload
  uartCtrl.io.read.ready := rxFifo.io.push.ready

  if (debug) {
    val escape = UartEscape(uartCtrl, clkFreq)
    val enter  = escape.asked('D')
    val active = Reg(Bool()) init(False)
    when(link.leave) { active := False }
    when(enter) { active := True }
    link.active := active
    link.enter := enter

    // What comes in: to the one or to the other.
    rxFifo.io.push.valid := uartCtrl.io.read.valid && !active && !enter
    link.transport.rxByte.valid := uartCtrl.io.read.valid && active
    link.transport.rxByte.payload := uartCtrl.io.read.payload

    // What goes out. The transmitter reads a byte while it sends it, so the line changes
    // hands between two.
    val theirs = Reg(Bool()) init(False)
    val write  = uartCtrl.io.write
    when(!write.valid || write.ready) { theirs := active }
    write.valid := Mux(theirs, link.transport.txByte.valid, txFifo.io.pop.valid)
    write.payload := Mux(theirs, link.transport.txByte.payload, txFifo.io.pop.payload)
    link.transport.txByte.ready := theirs && write.ready
    link.console.valid := theirs && txFifo.io.pop.valid
    link.console.payload := txFifo.io.pop.payload
    link.waiting := Mux(theirs, txFifo.io.occupancy, U(0))
    txFifo.io.pop.ready := Mux(theirs, link.console.ready, write.ready)
  }

  // UART pins
  io.txd := uartCtrl.io.txd
  uartCtrl.io.rxd := io.rxd

  // Interrupt enable registers
  val rxIntEnaReg = Reg(Bool()) init(False)
  val txIntEnaReg = Reg(Bool()) init(False)

  // Interrupt generation — single-cycle pulses (Sys intstate is an SR flip-flop)
  // RX: pulse on rising edge of "RX FIFO non-empty" when enabled
  val rxNonEmpty = rxFifo.io.pop.valid
  val rxNonEmptyDly = RegNext(rxNonEmpty) init(False)
  bus.rxInterrupt := rxIntEnaReg && rxNonEmpty && !rxNonEmptyDly

  // TX: pulse on rising edge of "TX FIFO empty" when enabled
  val txEmpty = txFifo.io.occupancy === 0
  val txEmptyDly = RegNext(txEmpty) init(True)
  bus.txInterrupt := txIntEnaReg && txEmpty && !txEmptyDly

  // Read mux (combinational)
  bus.rdData := 0
  rxFifo.io.pop.ready := False
  switch(bus.addr) {
    is(0) {
      // Status: bit 0 = TDRE, bit 1 = RDRF, bit 2 = TX int enabled, bit 3 = RX int enabled
      bus.rdData := B(0, 28 bits) ## rxIntEnaReg.asBits ## txIntEnaReg.asBits ## rxFifo.io.pop.valid.asBits ## txFifo.io.availability.orR.asBits
    }
    is(1) {
      // Data read: return RX byte and consume from FIFO
      bus.rdData := B(0, 24 bits) ## rxFifo.io.pop.payload
      when(bus.rd) {
        rxFifo.io.pop.ready := True
      }
    }
  }

  // Write handling
  txFifo.io.push.valid := False
  txFifo.io.push.payload := 0
  when(bus.wr) {
    switch(bus.addr) {
      is(0) {
        // Interrupt control: bit 0 = TX int enable, bit 1 = RX int enable
        txIntEnaReg := bus.wrData(0)
        rxIntEnaReg := bus.wrData(1)
      }
      is(1) {
        txFifo.io.push.valid := True
        txFifo.io.push.payload := bus.wrData(7 downto 0)
      }
    }
  }

  // HasBusIo implementation
  override def busAddr: UInt   = bus.addr
  override def busRd: Bool     = bus.rd
  override def busWr: Bool     = bus.wr
  override def busWrData: Bits = bus.wrData
  override def busRdData: Bits = bus.rdData
  override def busInterrupts: Seq[Bool] = Seq(bus.rxInterrupt, bus.txInterrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}
