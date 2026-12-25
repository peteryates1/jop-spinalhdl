// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.{BuildLayout, PinResolver}

/**
 * The GPIO in a design (status item 220, step 3.3.2): the preset
 * ep4cgx150Gpio puts one on the DB_FPGA V4's seven-segment display.
 */
class GpioDeviceTest extends AnyFunSuite {
  private lazy val config = Presets("ep4cgx150Gpio")

  test("ep4cgx150Gpio is ep4cgx150Serial and a GPIO") {
    val serial = Presets("ep4cgx150Serial")
    def withoutGpio(c: JopConfig) = c.copy(systems = c.resolvedSystems.map(s => s.copy(devices = s.devices - "gpio")))
    assert(withoutGpio(config) == withoutGpio(serial))
    assert(config.system.devices("gpio").deviceType == DeviceType.Gpio)
  }

  test("each pin is on the display's own ball") {
    val display = config.assembly.pinMapping("SEVEN_SEG")
    val pins = PinResolver.bindings(config).filter(_.port.startsWith("gpio_")).map(b => b.port -> b.ball).toMap
    val signals = Seq("A", "B", "C", "D", "E", "F", "G", "DP", "SEL0", "SEL1", "SEL2")
    assert(pins == signals.zipWithIndex.map { case (s, i) => s"gpio_$i" -> display(s) }.toMap)
  }

  test("JopTop makes each pin a tri-state of its own, and drives it") {
    val top = TopElaboration.elaborate("gpio", config, "GpioDeviceTest")
    val ports = top.getOrdredNodeIo.filter(_.getName().startsWith("gpio_"))
    assert(ports.map(_.getName()).toSet == (0 until 11).map(i => s"gpio_$i").toSet)
    assert(ports.forall(p => p.isInOut && p.getBitsWidth == 1))
    val v = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
      BuildLayout.default.standaloneDir("GpioDeviceTest-gpio"), s"${top.definitionName}.v")))
    // InOutWrapper's form: `if(<enable>) gpio_3[0] = <level>` or an assign from one.
    for (i <- 0 until 11)
      assert(s"""assign gpio_$i\\b""".r.findFirstIn(v).isDefined, s"gpio_$i is never driven")
  }
}
