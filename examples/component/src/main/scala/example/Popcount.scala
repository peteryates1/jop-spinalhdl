// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package example

import spinal.core._
import spinal.lib.{CountOne, slave}
import spinal.lib.bus.regif.{AccessType, SymbolName}

import jop.config.RegIfDeviceType
import jop.io.{JopRegisterBus, RegIfDevice}

/** The smallest useful component: counts the ones in a word. */
case class Popcount() extends Component with RegIfDevice {
  val ioBus = slave(JopRegisterBus.port(PopcountType.WORDS))
  val registers = JopRegisterBus.interface(ioBus, "Popcount")

  val VALUE = registers.newReg("The word to count in")
  private val value = VALUE.field(Bits(32 bits), AccessType.RW, "any word")(SymbolName("WORD"))
  val ONES = registers.newReg("How many ones VALUE has")
  ONES.field(UInt(6 bits), AccessType.RO, "0 to 32")(SymbolName("COUNT")) := CountOne(value)
}

/** What a preset names: `type = "example.PopcountType"`. */
object PopcountType extends RegIfDeviceType {
  val WORDS = 2
  val key = "popcount"
  val device = "Popcount"
  val addrBits: Int = log2Up(WORDS)
  val interruptCount = 0
  def component(p: Map[String, Any]) = Popcount()
  override def simModel(p: Map[String, Any]) = Some("new example.PopcountSim()")
}
