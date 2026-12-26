// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * General-purpose pins on JOP's I/O bus (status item 220, step 3.3.2): the
 * peripheral is hw.periph.Gpio, which any bus can have (step 3.6). JOP's first
 * device described with RegIf.
 */
case class Gpio(width: Int) extends hw.periph.Gpio(JopRegisterBus, width) with RegIfDevice {
  // By its width: two of different widths are two modules, and the second would
  // be `Gpio_1`, which SpinalHDL takes for the top's port `gpio_1` too.
  setDefinitionName(s"Gpio${width}Pins")
  override def busInterrupts: Seq[Bool] = Seq(changeInterrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}

object Gpio {
  val ADDR_BITS: Int = log2Up(hw.periph.Gpio.WORDS)
}
