// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}

/** The pins, from the peripheral's side. A named class, so that a system can
  * clone it to pass the pins up its hierarchy. */
case class GpioPins(pins: Int) extends Bundle {
  val pinsIn  = in Bits(pins bits)
  val pinsOut = out Bits(pins bits)
  /** Drive the pin, per pin. */
  val pinsOe  = out Bits(pins bits)
}

/**
 * General-purpose pins, each an input or an output, on any RegisterBus (status
 * item 220, steps 3.3.2 and 3.6). JOP's is jop.io.Gpio.
 *
 * IN reads the pins themselves, so a pin this drives reads back through its
 * own pad. CHANGED holds a pin's change until a one is written to it; a pin's
 * first level after reset may count as one, so clear it before use.
 *
 * THE INTERRUPT IS A PULSE PER CHANGE, not the level of CHANGED & INT_ENABLE.
 * JOP's Sys keeps a request's flag set for as long as the request is high, so
 * a level would run the handler a second time after it had cleared the bit.
 * And a pulse on the level's rise alone would lose a second pin's change while
 * the first is still unread. A controller that wants a level (a RISC-V PLIC)
 * takes `pending`.
 */
class Gpio[P <: Bundle with IMasterSlave](bus: RegisterBus[P], pins: Int)
    extends Component with RegisterDevice with RegisterPort[P] {
  require(pins >= 1 && pins <= 32, s"a GPIO has 1 to 32 pins, not $pins")

  val ioBus: P = slave(bus.port(Gpio.WORDS))
  val changeInterrupt = out Bool()
  val io = GpioPins(pins)

  val registers = bus.interface(ioBus, "Gpio")
  def registerWords: Int = Gpio.WORDS

  private def field = Bits(pins bits)
  val OUT = registers.newReg("The level each driven pin has")
  val outPins = OUT.field(field, AccessType.RW, "bit i is pin i's level")(SymbolName("PINS"))
  val DIR = registers.newReg("Which pins are driven")
  val dirPins = DIR.field(field, AccessType.RW, "1 drives the pin, 0 leaves it an input")(SymbolName("PINS"))
  val IN = registers.newReg("The pins as they are")
  val inPins = IN.field(field, AccessType.RO, "bit i is pin i's level, two clock cycles late")(SymbolName("PINS"))
  val CHANGED = registers.newReg("Which pins have changed")
  val changedPins = CHANGED.field(field, AccessType.W1C, "set when the pin changes; write 1 to clear")(SymbolName("PINS"))
  val INT_ENABLE = registers.newReg("Which pins interrupt")
  val intEnablePins = INT_ENABLE.field(field, AccessType.RW, "1 interrupts when the pin changes")(SymbolName("PINS"))

  io.pinsOut := outPins
  io.pinsOe  := dirPins

  private val synced = BufferCC(io.pinsIn, init = B(0, pins bits))
  inPins := synced
  private val change = synced ^ RegNext(synced, init = B(0, pins bits))
  // After the field's own write-one-to-clear, so that a change in the cycle
  // of its clear is kept.
  for (i <- 0 until pins) when(change(i))(changedPins(i) := True)

  private val enabledNow = intEnablePins & ~RegNext(intEnablePins, init = B(0, pins bits))
  changeInterrupt := ((change & intEnablePins) | (changedPins & enabledNow)).orR

  /** The interrupt as a level: high while an enabled pin's change is unread.
    * Made where it is asked for, so a design that does not has no logic for it. */
  def pending(): Bool = (changedPins & intEnablePins).orR
}

object Gpio {
  /** Eight words: five registers, and room for three. */
  val WORDS = 8
}
