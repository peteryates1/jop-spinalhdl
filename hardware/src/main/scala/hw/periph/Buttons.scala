// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}

/**
 * A board's buttons, on any RegisterBus: 1 is pressed. What level that is at the pin is
 * the board's, and whoever connects `pressed` sees to it. JOP's is jop.io.Buttons.
 *
 * A BUTTON BOUNCES for some milliseconds. It is looked at once in `sampleCycles`, which is
 * to be longer than that: of a bounce one look at most falls into it, and sees the button as
 * it was or as it will be. So a press is one press, seen that much later at most.
 *
 * CLICKED keeps a press until a one is written to it, so none is lost to a program that is
 * busy. The interrupt is a pulse for each press, as Gpio's is for each change, and why it is
 * one is told there.
 */
class Buttons[P <: Bundle with IMasterSlave](bus: RegisterBus[P], count: Int, sampleCycles: BigInt)
    extends Component with RegisterDevice with RegisterPort[P] {
  require(count >= 1 && count <= 32, s"1 to 32 buttons, not $count")
  require(sampleCycles >= 2, s"a button is looked at once in $sampleCycles cycles, which is too often")

  val ioBus: P = slave(bus.port(Buttons.WORDS))
  val clickInterrupt = out Bool()
  val io = ButtonsPins(count)

  val registers = bus.interface(ioBus, "Buttons")
  def registerWords: Int = Buttons.WORDS

  private def field = Bits(count bits)
  val PRESSED = registers.newReg("The buttons as they are")
  val pressedNow = PRESSED.field(field, AccessType.RO, "bit i is button i: 1 is pressed, on any board")(SymbolName("BUTTONS"))
  val CLICKED = registers.newReg("Which have been pressed")
  val clicked = CLICKED.field(field, AccessType.W1C, "set when the button goes down; write 1 to clear")(SymbolName("BUTTONS"))
  val INT_ENABLE = registers.newReg("Which buttons interrupt")
  val intEnable = INT_ENABLE.field(field, AccessType.RW, "1 interrupts when the button goes down")(SymbolName("BUTTONS"))
  val COUNT = registers.newReg("How many buttons there are")
  COUNT.field(Bits(6 bits), AccessType.RO, "1 to 32")(SymbolName("BUTTONS")) := B(count, 6 bits)

  private def none = B(0, count bits)
  private val synced = BufferCC(io.pressed, init = none)
  private val look = CounterFreeRun(sampleCycles).willOverflow
  private val held = RegNextWhen(synced, look, init = none)
  pressedNow := held

  private val down = held & ~RegNext(held, init = none)
  // After the field's own write-one-to-clear, so that a press in the cycle of its clear is kept.
  for (i <- 0 until count) when(down(i))(clicked(i) := True)

  private val enabledNow = intEnable & ~RegNext(intEnable, init = none)
  clickInterrupt := ((down & intEnable) | (clicked & enabledNow)).orR
}

/** A named class, so that a system can clone it. */
case class ButtonsPins(count: Int) extends Bundle {
  /** Right from the pins: nothing has synchronised them yet. */
  val pressed = in Bits(count bits)
}

object Buttons {
  val WORDS = 4
}
