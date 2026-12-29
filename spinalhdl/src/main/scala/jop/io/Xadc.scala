// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/** The FPGA's temperature and supply voltages on JOP's I/O bus (status item
  * 238): the peripheral is hw.periph.Xadc, which any bus can have. */
case class Xadc() extends hw.periph.Xadc(JopRegisterBus) with RegIfDevice {
  override def busExternalIo: Option[Bundle] = Some(io)
}

object Xadc {
  val ADDR_BITS: Int = log2Up(hw.periph.Xadc.WORDS)

  /** The readings where there is no sensor, in a simulation: 45 degrees and each supply as
    * it should be, no alarm. JopSim's XadcSim gives the same. */
  def nominal(r: hw.periph.XadcReadings): Unit = {
    import hw.periph.XadcSensor._
    val codes = Seq(temperatureCode(45), temperatureCode(45)) ++
      Seq(1.0, 1.0, 1.8, 1.8, 1.0, 1.0).map(supplyCode)
    for ((v, c) <- r.values.zip(codes)) v := B(c, 12 bits)
    r.ready := True
    for (alarm <- Seq(r.overTemperature, r.hot, r.vccintBad, r.vccauxBad, r.vccbramBad)) alarm := False
  }
}
