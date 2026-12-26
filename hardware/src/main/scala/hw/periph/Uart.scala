// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}
import spinal.lib.com.uart.{UartCtrlGenerics, UartCtrlRx, UartCtrlTx, UartParityType, UartStopType}

/** The UART's two lines, from the peripheral's side. */
case class UartPins() extends Bundle {
  val txd = out Bool()
  val rxd = in Bool()
}

/**
 * A UART, 8N1, on any RegisterBus (status item 220, step 3.6), with a FIFO each
 * way. The line is spinal.lib's transmitter and receiver, not its UartCtrl,
 * which joins the two: while the receive line is held low (a cable not plugged
 * in, on some boards) that throws away every byte to be sent.
 *
 * NOT JOP's console (jop.io.Uart): the microcode boots through that one, at
 * registers of its own.
 *
 * Read RXDATA only while STATUS says RX_VALID. The byte a read returns is the
 * byte it takes, on a bus that samples the data a cycle before the read's
 * effect too: RegIf's APB3 does, and a byte arriving between the two would be
 * taken and never seen. So a byte is offered from its second cycle in the FIFO.
 *
 * @param fifoDepth entries in each FIFO
 * @param divider   the clock divider at reset: clock / (8 * baud) - 1
 */
class Uart[P <: Bundle with IMasterSlave](bus: RegisterBus[P], fifoDepth: Int, divider: Int)
    extends Component with RegisterDevice with RegisterPort[P] {
  require(fifoDepth >= 2, s"a UART FIFO of $fifoDepth")
  require(divider >= 0 && divider < (1 << Uart.DIVIDER_BITS), s"a UART divider is ${Uart.DIVIDER_BITS} bits: $divider")

  val ioBus: P = slave(bus.port(Uart.WORDS))
  /** A level: high while an enabled condition holds. */
  val levelInterrupt = out Bool()
  val io = UartPins()

  val registers = bus.interface(ioBus, "Uart")
  def registerWords: Int = Uart.WORDS

  val TXDATA = registers.newWrFifo("The byte to send; lost if TX_READY is 0")
  TXDATA.field(8, "the byte")("DATA")
  val RXDATA = registers.newRdFifo("The byte received; read it only while RX_VALID is 1")
  RXDATA.field(8, "the byte")("DATA")
  val STATUS = registers.newReg("What the UART can do now, and what went wrong")
  private val txReady = STATUS.field(Bool(), AccessType.RO, "TXDATA has room")(SymbolName("TX_READY"))
  private val rxValid = STATUS.field(Bool(), AccessType.RO, "RXDATA has a byte")(SymbolName("RX_VALID"))
  private val txIdle = STATUS.field(Bool(), AccessType.RO, "every byte written has left the UART")(SymbolName("TX_IDLE"))
  private val overrun = STATUS.field(Bool(), AccessType.W1C, "a byte arrived with no room for it; write 1 to clear")(SymbolName("OVERRUN"))
  private val framing = STATUS.field(Bool(), AccessType.W1C, "a byte arrived without its stop bit; write 1 to clear")(SymbolName("FRAMING"))
  val DIVIDER = registers.newReg("The bit rate")
  private val dividerValue = DIVIDER.field(UInt(Uart.DIVIDER_BITS bits), AccessType.RW, divider,
    "clock / (8 * baud) - 1")(SymbolName("DIVIDER"))
  val INT_ENABLE = registers.newReg("What interrupts")
  private val rxInterrupt = INT_ENABLE.field(Bool(), AccessType.RW, "while RX_VALID")(SymbolName("RX_VALID"))
  private val txInterrupt = INT_ENABLE.field(Bool(), AccessType.RW, "while TX_READY")(SymbolName("TX_READY"))

  private val generics = UartCtrlGenerics()          // 8 samples a bit
  private val sampleTick = Reg(Bool()) init (False)
  private val sampleCount = Reg(UInt(Uart.DIVIDER_BITS bits)) init (0)
  sampleCount := sampleCount - 1
  when(sampleCount === 0)(sampleCount := dividerValue)
  sampleTick := sampleCount === 0

  // ---- sending ----
  private val sender = new UartCtrlTx(generics)
  private val txFifo = StreamFifo(Bits(8 bits), fifoDepth)
  txFifo.io.push.valid := TXDATA.bus.valid
  txFifo.io.push.payload := TXDATA.bus.payload(7 downto 0)
  sender.io.samplingTick := sampleTick
  sender.io.cts := False
  sender.io.break := False
  sender.io.write << txFifo.io.pop
  io.txd := sender.io.txd
  txReady := txFifo.io.push.ready
  // The sender takes the byte as its stop bit begins, so the byte is in the
  // FIFO until then. The stop bit is a bit time more, and the line a register.
  private val stopBit = Reg(UInt(log2Up(generics.rxSamplePerBit + 2) bits)) init (0)
  when(txFifo.io.pop.fire)(stopBit := generics.rxSamplePerBit + 1)
    .elsewhen(sampleTick && stopBit =/= 0)(stopBit := stopBit - 1)
  txIdle := !txFifo.io.pop.valid && stopBit === 0

  // ---- receiving ----
  private val receiver = new UartCtrlRx(generics)
  receiver.io.samplingTick := sampleTick
  receiver.io.rxd := io.rxd
  receiver.io.read.ready := True
  for (frame <- Seq(sender.io.configFrame, receiver.io.configFrame)) {
    frame.dataLength := 7
    frame.stop := UartStopType.ONE
    frame.parity := UartParityType.NONE
  }
  private val rxFifo = StreamFifo(Bits(8 bits), fifoDepth)
  rxFifo.io.push.valid := receiver.io.read.valid
  rxFifo.io.push.payload := receiver.io.read.payload
  // Offered from the entry's SECOND cycle at the head, so that a bus which
  // samples in one cycle and pops in the next pops what it sampled.
  private val offered = rxFifo.io.pop.valid && RegNext(rxFifo.io.pop.valid && !rxFifo.io.pop.ready, init = False)
  RXDATA.bus.valid := offered
  RXDATA.bus.payload := rxFifo.io.pop.payload.resized
  rxFifo.io.pop.ready := RXDATA.bus.ready && offered
  // The FIFO's own: a byte it shows now is offered by the next access, and
  // `offered` drops for a cycle after each read with more bytes waiting.
  rxValid := rxFifo.io.pop.valid

  // After the fields' own write-one-to-clear: an error in that cycle is kept.
  when(receiver.io.read.valid && !rxFifo.io.push.ready)(overrun := True)
  when(receiver.io.error)(framing := True)

  levelInterrupt := (rxInterrupt && rxValid) || (txInterrupt && txReady)
}

object Uart {
  /** Eight words: five registers, and room for three. */
  val WORDS = 8
  val DIVIDER_BITS = 20
  /** The divider for `baud`, as close as the clock allows. */
  def divider(clock: HertzNumber, baud: Int): Int =
    (clock.toBigDecimal / (BigDecimal(baud) * 8)).setScale(0, BigDecimal.RoundingMode.HALF_UP).toInt - 1
}
