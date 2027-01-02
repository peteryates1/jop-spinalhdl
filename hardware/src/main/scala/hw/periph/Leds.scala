// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}

/**
 * A board's lights, on any RegisterBus: 1 is lit. What level lights one is the
 * board's (`Board.ledActiveHigh`), and whoever connects `lights` to the pins sees to it.
 * JOP's is jop.io.Leds.
 */
class Leds[P <: Bundle with IMasterSlave](bus: RegisterBus[P], count: Int)
    extends Component with RegisterDevice with RegisterPort[P] {
  require(count >= 1 && count <= 32, s"1 to 32 lights, not $count")

  val ioBus: P = slave(bus.port(Leds.WORDS))
  val io = LedsPins(count)

  val registers = bus.interface(ioBus, "Leds")
  def registerWords: Int = Leds.WORDS

  val ON = registers.newReg("Which lights are on")
  io.lights := ON.field(Bits(count bits), AccessType.RW, "bit i is light i: 1 is lit, on any board")(SymbolName("LIGHTS"))
  val COUNT = registers.newReg("How many lights there are")
  COUNT.field(Bits(6 bits), AccessType.RO, "1 to 32")(SymbolName("LIGHTS")) := B(count, 6 bits)
}

/** A named class, so that a system can clone it. */
case class LedsPins(count: Int) extends Bundle {
  val lights = out Bits(count bits)
}

object Leds {
  /** Two registers, and room for two. */
  val WORDS = 4
}
