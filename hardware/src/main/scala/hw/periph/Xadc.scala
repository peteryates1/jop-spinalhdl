// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}

/**
 * The FPGA's temperature and supply voltages, on any RegisterBus (status item 238). JOP's
 * is jop.io.Xadc. It only shows what an XadcReader has read: the reader is outside, as it
 * runs when the system this is in does not.
 *
 * A value is the sensor's 12-bit code: C = code * 503.975 / 4096 - 273.15, and
 * V = code * 3 / 4096.
 */
class Xadc[P <: Bundle with IMasterSlave](bus: RegisterBus[P])
    extends Component with RegisterDevice with RegisterPort[P] {
  val ioBus: P = slave(bus.port(Xadc.WORDS))
  val io = XadcPins()

  val registers = bus.interface(ioBus, "Xadc")
  def registerWords: Int = Xadc.WORDS

  for ((m, i) <- XadcSensor.measurements.zipWithIndex)
    registers.newReg(m.doc)(SymbolName(m.name))
      .field(Bits(12 bits), AccessType.RO, "the sensor's code")(SymbolName("CODE")) := io.readings.values(i)

  val STATUS = registers.newReg("Whether the values are read, and the sensor's alarms")
  for ((name, flag, doc) <- Seq(
      ("READY", io.readings.ready, "every value has been read since the FPGA was configured"),
      ("HOT", io.readings.hot, s"${XadcSensor.HOT.toInt} C or more, until below ${XadcSensor.COOL.toInt}"),
      ("OVER_TEMPERATURE", io.readings.overTemperature, s"${XadcSensor.SHUTDOWN.toInt} C or more: the FPGA shuts down"),
      ("VCCINT_BAD", io.readings.vccintBad, "VCCINT is outside 0.97 to 1.03 V"),
      ("VCCAUX_BAD", io.readings.vccauxBad, "VCCAUX is outside 1.75 to 1.89 V"),
      ("VCCBRAM_BAD", io.readings.vccbramBad, "VCCBRAM is outside 0.95 to 1.05 V")))
    STATUS.field(Bool(), AccessType.RO, doc)(SymbolName(name)) := flag
}

/** What the reader gives it. A named class, so that a system can clone it. */
case class XadcPins() extends Bundle {
  val readings = in(XadcReadings())
}

object Xadc {
  /** Nine registers, and room for seven. */
  val WORDS = 16
}
