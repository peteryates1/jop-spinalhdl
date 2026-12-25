// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, ClassName, SymbolName}

/**
 * General-purpose pins, each an input or an output (status item 220, step
 * 3.3.2): JOP's first device described with RegIf.
 *
 * IN reads the pins themselves, so a pin this drives reads back through its
 * own pad. CHANGED holds a pin's change until a one is written to it; a pin's
 * first level after reset may count as one, so clear it before use.
 *
 * THE INTERRUPT IS A PULSE PER CHANGE, not the level of CHANGED & INT_ENABLE.
 * Sys keeps a request's flag set for as long as the request is high, so a
 * level would run the handler a second time after it had cleared the bit. And
 * a pulse on the level's rise alone would lose a second pin's change while the
 * first is still unread.
 */
case class Gpio(width: Int) extends Component with RegIfDevice {
  require(width >= 1 && width <= 32, s"a GPIO has 1 to 32 pins, not $width")

  val ioBus = slave(JopIoBus(Gpio.ADDR_BITS))
  val changeInterrupt = out Bool()
  val io = new Bundle {
    val pinsIn  = in Bits(width bits)
    val pinsOut = out Bits(width bits)
    /** Drive the pin, per pin. */
    val pinsOe  = out Bits(width bits)
  }

  val registers = JopIoBusInterface(ioBus)(ClassName("Gpio"))

  private def pins = Bits(width bits)
  val OUT = registers.newReg("The level each driven pin has")
  val outPins = OUT.field(pins, AccessType.RW, "bit i is pin i's level")(SymbolName("PINS"))
  val DIR = registers.newReg("Which pins are driven")
  val dirPins = DIR.field(pins, AccessType.RW, "1 drives the pin, 0 leaves it an input")(SymbolName("PINS"))
  val IN = registers.newReg("The pins as they are")
  val inPins = IN.field(pins, AccessType.RO, "bit i is pin i's level, two clock cycles late")(SymbolName("PINS"))
  val CHANGED = registers.newReg("Which pins have changed")
  val changedPins = CHANGED.field(pins, AccessType.W1C, "set when the pin changes; write 1 to clear")(SymbolName("PINS"))
  val INT_ENABLE = registers.newReg("Which pins interrupt")
  val intEnablePins = INT_ENABLE.field(pins, AccessType.RW, "1 interrupts when the pin changes")(SymbolName("PINS"))

  io.pinsOut := outPins
  io.pinsOe  := dirPins

  private val synced = BufferCC(io.pinsIn, init = B(0, width bits))
  inPins := synced
  private val change = synced ^ RegNext(synced, init = B(0, width bits))
  // After the field's own write-one-to-clear, so that a change in the cycle
  // of its clear is kept.
  for (i <- 0 until width) when(change(i))(changedPins(i) := True)

  private val enabledNow = intEnablePins & ~RegNext(intEnablePins, init = B(0, width bits))
  changeInterrupt := ((change & intEnablePins) | (changedPins & enabledNow)).orR

  override def busInterrupts: Seq[Bool] = Seq(changeInterrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}

object Gpio {
  /** Eight words: five registers, and room for three. */
  val ADDR_BITS = 3
}
