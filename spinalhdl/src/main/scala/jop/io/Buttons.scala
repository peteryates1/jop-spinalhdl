// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/** The board's buttons on JOP's I/O bus: the peripheral is hw.periph.Buttons. */
case class Buttons(count: Int, sampleCycles: BigInt) extends hw.periph.Buttons(JopRegisterBus, count, sampleCycles) with RegIfDevice {
  // Not `Buttons`, for the top has a port of that name; see Leds.
  setDefinitionName("ButtonsDevice")
  override def busInterrupts: Seq[Bool] = Seq(clickInterrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}

object Buttons {
  val ADDR_BITS: Int = log2Up(hw.periph.Buttons.WORDS)

  /** Cycles in `micros` microseconds of `clock`. */
  def cycles(clock: HertzNumber, micros: Int): BigInt =
    (clock.toBigDecimal * micros / 1000000).toBigInt.max(2)
}
