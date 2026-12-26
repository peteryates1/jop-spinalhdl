// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.{ConstGenerator, JavaDriver, PinResolver}
import jop.io.DeviceTypes

/**
 * Two devices of one type in a design (status item 220, step 3.8): the preset
 * ep4cgx150TwoGpio has a GPIO on the DB_FPGA V4's display and one on its LEDs.
 *
 * Until 2026-12-26 the top made one set of `gpio_` ports and dropped the second
 * device's, while the constraints bound each name to both devices' balls;
 * nothing refused it but Const.java.
 */
class TwoDevicesTest extends AnyFunSuite {
  private lazy val config = Presets("ep4cgx150TwoGpio")
  private val display = (0 until 11).map(i => s"gpio_$i")
  private val leds = (0 until 5).map(i => s"leds_$i")

  test("each device has ports of its own, and drives them") {
    val top = TopElaboration.elaborate("two", config, "TwoDevicesTest")
    val ports = top.getOrdredNodeIo.map(_.getName()).filter(n => n.startsWith("gpio_") || n.startsWith("leds_"))
    assert(ports.toSet == (display ++ leds).toSet && ports.distinct == ports)
    val v = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
      jop.generate.BuildLayout.default.standaloneDir("TwoDevicesTest-two"), s"${top.definitionName}.v")))
    for (p <- display ++ leds) assert(s"""assign $p\\b""".r.findFirstIn(v).isDefined, s"$p is never driven")
  }

  test("two of one width are one module, and still two devices") {
    val same = config.copy(systems = Seq(config.system.copy(devices = config.system.devices.map {
      case ("gpio", d) => "gpio" -> d.copy(params = Map("width" -> 5))
      case other => other })))
    val ports = TopElaboration.elaborate("same", same, "TwoDevicesTest").getOrdredNodeIo.map(_.getName()).toSet
    assert((display.take(5) ++ leds).forall(ports) && !ports("gpio_5"))
  }

  test("a port SpinalHDL renames is refused, not left without its pin") {
    // Two modules named Gpio: SpinalHDL calls the second Gpio_1, as it did here.
    val taken = config.copy(systems = Seq(config.system.copy(devices = config.system.devices.map {
      case (n, d) if d.deviceType == DeviceType.Gpio => n -> d.copy(deviceType = NamedAlike)
      case other => other })))
    val m = intercept[IllegalArgumentException](TopElaboration.elaborate("taken", taken, "TwoDevicesTest")).getMessage
    assert(m.contains("gpio_1") && m.contains("renamed"), m)
  }

  test("each device's ports are on its own board part's balls") {
    val balls = PinResolver.bindings(config).map(b => b.port -> b.ball)
    val led = config.assembly.pinMapping("LED_GPIO")
    val segments = config.assembly.pinMapping("SEVEN_SEG_GPIO")
    assert(balls.filter(b => leds.contains(b._1)).toMap == leds.indices.map(i => leds(i) -> led(s"IO$i")).toMap)
    assert(balls.filter(b => display.contains(b._1)).toMap == display.indices.map(i => display(i) -> segments(s"IO$i")).toMap)
  }

  test("no design binds a port twice") {
    for ((name, c) <- AllConfigs.named if c.systems.size == 1) {
      val ports = PinResolver.bindings(c).map(_.port)
      assert(ports.diff(ports.distinct).isEmpty, s"$name: ${ports.diff(ports.distinct).mkString(", ")}")
    }
  }

  private def constants(c: JopConfig): Map[String, String] =
    """(?m)^\tpublic static final \w+ (\w+) = ([^;]+);""".r.findAllMatchIn(ConstGenerator.generate(c)).map(m => m.group(1) -> m.group(2)).toMap

  test("Const.java has each device's address, interrupt and fields") {
    val c = constants(config)
    val at = config.ioAddressMap
    for ((name, const) <- Seq("gpio" -> "GPIO", "leds" -> "LEDS")) {
      assert(c(s"IO_$const") == jop.memory.JopIoSpace.wordAddress(at(name)).toString)
      assert(c(s"HAS_$const") == "true")
      assert(c(s"INT_$const") == DeviceTypes.interruptNumbers(config.system.effectiveDevices)(name).toString)
    }
    assert(c("IO_GPIO") != c("IO_LEDS") && c("INT_GPIO") != c("INT_LEDS"))
    assert(c("GPIO_OUT_PINS_MASK") == "2047" && c("LEDS_OUT_PINS_MASK") == "31")
  }

  test("the type's one driver reaches each device, with a handle for each") {
    val d = ConstGenerator.drivers(config).head
    val src = JavaDriver.generate(d)
    val handles = """static\s+int\s+([\w\s,]+);""".r.findFirstMatchIn(src).get.group(1).split(",").length
    assert(handles == 2 * jop.memory.HandleLayout.SIZE)
    assert(src.contains("make(new Gpio(), Const.IO_GPIO, Native.rdIntMem(Const.RAM_CP))"), src)
    assert(src.contains("JVMHelp.makeHWObject(new Gpio(), Const.IO_LEDS, 1, Native.rdIntMem(Const.RAM_CP))"), src)
  }

  test("JopSim has a model of each, at its address and with its interrupt") {
    val at = config.ioAddressMap.map { case (n, a) => n -> jop.memory.JopIoSpace.wordAddress(a) }
    val int = DeviceTypes.interruptNumbers(config.system.effectiveDevices)
    val order = Seq("gpio", "leds").sortBy(at)
    val sim = ConstGenerator.simDevices(config)
    assert(sim.contains(order.map(at).mkString("BASE = { ", ", ", " }")), sim)
    assert(sim.contains(order.map(int).mkString("INT = { ", ", ", " }")), sim)
    assert("new GpioSim\\((\\d+)\\)".r.findAllMatchIn(sim).map(_.group(1)).toSeq ==
      order.map(Map("gpio" -> "11", "leds" -> "5")), sim)
    assert(ConstGenerator.simDevices(Presets("ep4cgx150Serial")).contains("BASE = {  }"))
  }

  test("the SVD has a peripheral for each") {
    val svd = ConstGenerator.svd(config, "two").get
    assert("<peripheral>\\s*<name>(\\w+)</name>".r.findAllMatchIn(svd).map(_.group(1)).toSeq == Seq("GPIO", "LEDS"), svd)
  }

  test("a device alone of its type has the type's names, whatever the design calls it") {
    val base = Presets("ep4cgx150Gpio")
    val renamed = base.copy(systems = Seq(base.system.copy(devices =
      base.system.devices.map { case (n, d) => (if (n == "gpio") "display" else n) -> d })))
    assert(PinResolver.bindings(renamed).map(b => b.port -> b.ball).toSet == PinResolver.bindings(base).map(b => b.port -> b.ball).toSet)
    assert(constants(renamed)("HAS_GPIO") == "true" && !constants(renamed).contains("IO_DISPLAY"))
  }

  test("two devices whose ports meet are refused, not merged") {
    val s = config.system
    val clash = s.devices + ("vga1" -> DeviceInstance(DeviceType.VgaText)) + ("vga2" -> DeviceInstance(DeviceType.VgaDma))
    val m = intercept[IllegalArgumentException](DeviceTypes.portRequests(clash.toSeq, hw.Manufacturer.Altera)).getMessage
    assert(m.contains("port vga_") && m.contains("vga1") && m.contains("vga2"), m)
  }

  test("a second device of a type with one set of constants is refused by the design") {
    val s = Presets("ep4cgx150DbFull").system
    val eth = s.devices.find(_._2.deviceType == DeviceType.Ethernet).get
    val m = intercept[IllegalArgumentException](s.copy(devices = s.devices + ("eth2" -> eth._2))).getMessage
    assert(m.contains("eth2") && m.contains(eth._1) && m.contains("ethernet"), m)
  }
}

/** The GPIO, its module named without its width. */
private object NamedAlike extends RegIfDeviceType {
  val key = "gpio"
  val device = "Gpio"
  val addrBits: Int = DeviceType.Gpio.addrBits
  val interruptCount = 1
  override val parameters = DeviceType.Gpio.parameters
  override def ports(p: Map[String, Any], manufacturer: hw.Manufacturer) = DeviceType.Gpio.ports(p, manufacturer)
  override def topWiring = DeviceType.Gpio.topWiring
  def component(p: Map[String, Any]) = new Gpio(int(p, "width"))
  class Gpio(width: Int) extends hw.periph.Gpio(jop.io.JopRegisterBus, width) with jop.io.RegIfDevice {
    override def busInterrupts = Seq(changeInterrupt)
    override def busExternalIo = Some(io)
  }
}
