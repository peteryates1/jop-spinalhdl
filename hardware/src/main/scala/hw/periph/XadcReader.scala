// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._

/** One thing the XADC measures: the register it keeps it in (UG480, table 3-1). */
case class XadcMeasurement(name: String, address: Int, doc: String)

/**
 * The XADC, the analogue converter every Xilinx 7-series FPGA has one of (status
 * item 238): what is read from it, how it is set up, and its codes.
 */
object XadcSensor {
  /** What the reader reads, in the order the device has them. */
  val measurements: Seq[XadcMeasurement] = Seq(
    XadcMeasurement("TEMPERATURE", 0x00, "The chip's temperature"),
    XadcMeasurement("TEMPERATURE_MAX", 0x20, "The highest temperature so far"),
    XadcMeasurement("VCCINT", 0x01, "The logic's supply, 1.0 V"),
    XadcMeasurement("VCCINT_MIN", 0x25, "The lowest VCCINT so far"),
    XadcMeasurement("VCCAUX", 0x02, "The auxiliary supply, 1.8 V"),
    XadcMeasurement("VCCAUX_MIN", 0x26, "The lowest VCCAUX so far"),
    XadcMeasurement("VCCBRAM", 0x06, "The block RAMs' supply, 1.0 V"),
    XadcMeasurement("VCCBRAM_MIN", 0x27, "The lowest VCCBRAM so far"))
  /** The alarms' register, read after them. */
  val FLAGS = 0x3F

  /** The 12-bit code of a temperature in degrees Celsius, and of a supply in
    * volts (UG480, equation 4-1 and figure 2-10), as the sensor rounds them: down. */
  def temperatureCode(celsius: Double): Int = ((celsius + 273.15) * 4096 / 503.975).toInt
  def supplyCode(volts: Double): Int = (volts * 4096 / 3).toInt

  /** The chip shuts itself down here, and the alarm HOT is on from HOT to COOL. */
  val SHUTDOWN = 125.0
  val HOT = 85.0
  val COOL = 60.0

  /** The converter's clock is at most 26 MHz (UG480, table 5-1), and 1 MHz at
    * least: the divider that makes it from a clock of `hz`. */
  def divider(hz: BigInt): Int = {
    val d = ((hz + 26000000 - 1) / 26000000).toInt.max(2)
    require(d <= 255 && hz >= 2000000, s"the XADC cannot run from a clock of $hz Hz")
    d
  }

  /** The sensor on `clock`, which runs at `hz`, and never reset. */
  def on(clock: Bool, hz: BigInt): XadcReadings = {
    val never = ClockDomain(clock, config = ClockDomainConfig(resetKind = BOOT))
    new ClockingArea(never) { val sensor = new XadcSensor(hz).setName("sensor") }.sensor.readings
  }

  /** The registers it starts with, for a clock of `hz`. */
  def setup(hz: BigInt): Seq[(Int, Int)] = {
    def limit(code: Int, low: Int = 0) = (code << 4) | low
    Seq(
      // 16 samples averaged: the DDR3 controller asks for that on the temperature.
      0x40 -> 0x1000,
      // Continuous sequence, corrected by calibration. A 1 in bits 0-3 or 8-11
      // turns an alarm OFF, and bit 0's is the shutdown: only the four alarms of
      // supplies this chip does not have (9-11) are. The MIG's own monitor writes
      // 2FFF here, all of them off, the shutdown too.
      0x41 -> 0x2EF0,
      0x42 -> (divider(hz) << 8),
      // In the sequence: calibration, temperature, VCCINT, VCCAUX, VCCBRAM; and
      // which of them are averaged.
      0x48 -> 0x4701, 0x49 -> 0x0000, 0x4A -> 0x4700, 0x4B -> 0x0000,
      0x4C -> 0x0000, 0x4D -> 0x0000, 0x4E -> 0x0000, 0x4F -> 0x0000,
      // The alarms' limits, upper and lower.
      0x50 -> limit(temperatureCode(HOT)), 0x54 -> limit(temperatureCode(COOL)),
      0x51 -> limit(supplyCode(1.03)), 0x55 -> limit(supplyCode(0.97)),
      0x52 -> limit(supplyCode(1.89)), 0x56 -> limit(supplyCode(1.75)),
      0x58 -> limit(supplyCode(1.05)), 0x5C -> limit(supplyCode(0.95)),
      // The shutdown, which a 3 in the low bits turns on, and its end.
      0x53 -> limit(temperatureCode(SHUTDOWN), 3), 0x57 -> limit(temperatureCode(70)))
  }
}

/** What the reader has read, from its side. */
case class XadcReadings() extends Bundle {
  /** XadcSensor.measurements, in its order: the 12 bits of each. */
  val values = Vec(Bits(12 bits), XadcSensor.measurements.size)
  /** The chip is past the shutdown's limit; is hot; and a supply is out of range. */
  val overTemperature, hot, vccintBad, vccauxBad, vccbramBad = Bool()
  /** Every value has been read since the FPGA was configured. */
  val ready = Bool()
  def temperature: Bits = values(0)
}

/** The XADC's register port, the logic's side of it. */
case class XadcPort() extends Bundle {
  val address = out Bits(7 bits)
  val enable = out Bool()
  val data = in Bits(16 bits)
  val dataReady = in Bool()
  /** JTAG has the sensor to itself, or it has only just been given its clock. */
  val locked = in Bool()
}

/**
 * Reads the XADC's registers in turn, one in `slot` clock cycles, and holds them.
 *
 * AN ANSWER CAN BE LATE, OR NEVER COME. A read made while JTAG has one of its own
 * waits for it, and one made while JTAG holds the port is lost. A second read must not
 * be made before the first is answered (UG480, "DRP Arbitration"). So nothing is asked
 * while the port is locked, and a read is given up only after `patience` cycles, far
 * longer than any transaction of JTAG's.
 */
case class XadcReader(slot: Int, patience: Int = 1 << 16) extends Component {
  require(slot >= 8 && patience > slot)
  val port = XadcPort()
  val readings = out(XadcReadings())

  private val addresses = XadcSensor.measurements.map(_.address) :+ XadcSensor.FLAGS
  private val last = addresses.size - 1

  private val locked = RegNext(port.locked, init = True)
  private val index = Reg(UInt(log2Up(addresses.size) bits)) init(0)
  private val timer = Reg(UInt(log2Up(patience + 1) bits)) init(0)
  private val waiting = Reg(Bool()) init(False)
  private val enable = Reg(Bool()) init(False)
  private val values = Vec.fill(addresses.size)(Reg(Bits(16 bits)) init(0))
  private val ready = Reg(Bool()) init(False)

  port.address := index.muxListDc(addresses.zipWithIndex.map { case (a, i) => i -> B(a, 7 bits) })
  port.enable := enable

  enable := False
  timer := timer + 1
  when(waiting) {
    when(port.dataReady) {
      waiting := False
      values(index) := port.data
      when(index === last) { index := 0; ready := True } otherwise { index := index + 1 }
    } elsewhen(timer === patience) {
      waiting := False
      timer := 0
    }
  } elsewhen(!locked && timer >= slot - 1) {
    enable := True
    waiting := True
    timer := 0
  }

  for (i <- 0 until last) readings.values(i) := values(i)(15 downto 4)
  private val flags = values(last)
  readings.hot := flags(0)
  readings.vccintBad := flags(1)
  readings.vccauxBad := flags(2)
  readings.overTemperature := flags(3)
  readings.vccbramBad := flags(4)
  readings.ready := ready
}

/** The primitive. */
class XadcPrimitive(hz: BigInt) extends BlackBox {
  setDefinitionName("XADC")
  for ((address, value) <- XadcSensor.setup(hz)) addGeneric(f"INIT_$address%02X", B(value, 16 bits))
  addGeneric("SIM_DEVICE", "7SERIES")

  val DO = out Bits(16 bits)
  val DRDY = out Bool()
  val JTAGLOCKED = out Bool()
  val DADDR = in Bits(7 bits)
  val DCLK, DEN, DWE = in Bool()
  val DI = in Bits(16 bits)
  val RESET, CONVST, CONVSTCLK, VN, VP = in Bool()
  val VAUXN, VAUXP = in Bits(16 bits)
  mapCurrentClockDomain(clock = DCLK)
}

/**
 * The sensor, read all the time. NOTHING RESETS IT but the FPGA's configuration: a DDR3
 * controller goes on using the temperature while the system it serves is in reset, and
 * would shift its timing for a chip at -273 degrees.
 */
class XadcSensor(hz: BigInt) extends Component {
  val readings = out(XadcReadings())
  /** A read a microsecond, so all nine in 9 us; the sensor has new values in 170. */
  private val reader = XadcReader(slot = (hz / 1000000).toInt.max(8))
  private val xadc = new XadcPrimitive(hz)
  xadc.DADDR := reader.port.address
  xadc.DEN := reader.port.enable
  xadc.DWE := False
  xadc.DI := 0
  xadc.RESET := False
  xadc.CONVST := False
  xadc.CONVSTCLK := False
  xadc.VN := False
  xadc.VP := False
  xadc.VAUXN := 0
  xadc.VAUXP := 0
  reader.port.data := xadc.DO
  reader.port.dataReady := xadc.DRDY
  reader.port.locked := xadc.JTAGLOCKED
  readings := reader.readings
}
