// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package thirdparty.gpio

import org.scalatest.funsuite.AnyFunSuite

import hw.{Board, BoardDevice}
import jop.config.{DeviceInstance, DeviceRegistry, JopConfig, NetIdentity, TopElaboration}
import jop.generate.{ConstGenerator, PinResolver}
import jop.system.JopTopVerilog

/**
 * A device type from outside JOP's packages joins a design with no edit to
 * them (status item 220, step 3.1): GpioOutType, on the Wukong's J11 header,
 * beside wukongSdram's console. Its parameters are checked, its port is made
 * and wired, its pins are bound to the board, and it gets an I/O address and
 * its register constant.
 *
 * Before step 3.1, `DeviceType` was sealed: a type had to be added to
 * jop.config, and its ports and wiring to the tables JopPorts.of and
 * DeviceTopWirings matched on.
 */
class OutsideDeviceTypeTest extends AnyFunSuite {

  /** What is plugged into J11: four outputs, J11 pins 1-4 (H4, F4, A4, A5). */
  val rig = Board(name = "gpio-out-on-j11", devices = Seq(BoardDevice("GPIO_OUT4",
    mapping = (0 until 4).map(i => s"OUT$i" -> s"J11:${i + 1}").toMap)))

  lazy val config: JopConfig = {
    val base = JopTopVerilog.resolvePreset("wukongSdram", Array("wukongSdram"))
    base.copy(
      assembly = base.assembly.copy(boards = base.assembly.boards :+ rig),
      systems = Seq(base.system.copy(devices = base.system.devices +
        ("gpio" -> DeviceInstance(GpioOutType, params = Map("width" -> 4), devicePart = Some("GPIO_OUT4"))))))
  }

  test("a registry takes it beside the built-in types, by its key") {
    val registry = DeviceRegistry.builtin + GpioOutType
    assert(registry.byKey("gpioout").contains(GpioOutType))
    assert(registry.byKey("uart").isDefined)
  }

  test("its parameters are checked as a built-in type's are") {
    for (bad <- Seq[(String, Any)]("width" -> 0, "width" -> 33, "width" -> "4", "widht" -> 4)) {
      val m = intercept[IllegalArgumentException](DeviceInstance(GpioOutType, params = Map(bad))).getMessage
      assert(m.contains("gpioout") && m.contains(bad._1), m)
    }
  }

  test("its pins bind to the board device's balls") {
    val pins = PinResolver.bindings(config).filter(_.port.startsWith("gpio_out"))
    assert(pins.map(b => b.port -> b.ball).toMap ==
      Map("gpio_out[0]" -> "H4", "gpio_out[1]" -> "F4", "gpio_out[2]" -> "A4", "gpio_out[3]" -> "A5"))
  }

  test("it gets an I/O address and its register constant") {
    val const = ConstGenerator.generate(config, NetIdentity.shared)
    assert(config.ioAddressMap.contains("gpio"))
    assert(const.contains("public static final int IO_GPIO = IO_BASE + "), const)
    assert(const.contains("public static final int IO_GPIO_DATA = IO_GPIO;"), const)
  }

  test("JopTop makes its port and drives it from the device") {
    val top = TopElaboration.elaborate("gpioOut", config, "OutsideDeviceTypeTest")
    val port = top.getOrdredNodeIo.find(_.getName() == "gpio_out")
    assert(port.exists(p => p.isOutput && p.getBitsWidth == 4), top.getOrdredNodeIo.map(_.getName()))
    // Driven, not floating: the generated top assigns it.
    val dir = jop.generate.BuildLayout.default.standaloneDir("OutsideDeviceTypeTest-gpioOut")
    val v = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(dir, s"${top.definitionName}.v")))
    assert("""assign gpio_out = """.r.findFirstIn(v).isDefined, "gpio_out is never assigned")
  }
}
