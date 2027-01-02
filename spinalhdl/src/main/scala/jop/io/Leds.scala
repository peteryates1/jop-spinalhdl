// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/** The board's lights that a design leaves to its programs, on JOP's I/O bus: the
  * peripheral is hw.periph.Leds. Which they are is BoardLights' to say. */
case class Leds(count: Int) extends hw.periph.Leds(JopRegisterBus, count) with RegIfDevice {
  // Not `Leds`: SpinalHDL takes a module's name for the top's port `leds` too, and renames that.
  setDefinitionName("LedsDevice")
  override def busExternalIo: Option[Bundle] = Some(io)
}

object Leds {
  val ADDR_BITS: Int = log2Up(hw.periph.Leds.WORDS)
}
