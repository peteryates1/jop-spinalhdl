// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import hw.PllRole

/** `with=<device>:<preset>`: a device as another design for the same board has it, and `with=<device>:no`, none
  * (status item 231). */
class DevicesSwitchTest extends AnyFunSuite {
  private def refused(preset: String, switches: String*): String =
    intercept[IllegalArgumentException](Presets(preset, switches: _*)).getMessage
  private def roles(c: JopConfig) = c.plls.flatMap(_.outputs.map(_.role))

  test("a device taken out and put back leaves every preset as it was, its clocks too") {
    for (name <- PresetFiles.default.names; c = Presets(name) if c.systems.size == 1; (d, i) <- c.systems.head.devices if i.deviceType != DeviceType.Uart) {
      val without = DevicesOverride(c, s"$d:no")
      assert(without.systems.head.devices == c.systems.head.devices - d, s"$name without $d")
      assert(DevicesOverride(without, s"$d:$name") == c, s"$name with $d again")
    }
  }

  test("the board's full design is its plain one with each device added") {
    val full = Presets("ep4cgx150Serial", "with=eth:ep4cgx150DbFull,vgaText:ep4cgx150DbFull,sdNative:ep4cgx150DbFull")
    assert(full.systems.head.devices == Presets("ep4cgx150DbFull").systems.head.devices)
    assert(full.plls == Presets("ep4cgx150DbFull").plls)
  }

  test("a clock comes with the device that needs it, and goes with it") {
    assert(roles(Presets("ep4cgx150DbV5Mii", "with=eth:ep4cgx150DbV5Eth")) == roles(Presets("ep4cgx150DbV5Eth")))
    assert(roles(Presets("ep4cgx150DbV5Eth", "with=eth:ep4cgx150DbV5Mii")) == roles(Presets("ep4cgx150DbV5Mii")))
    assert(!roles(Presets("ep4cgx150DbFull", "with=vgaText:no")).contains(PllRole.Vga))
    // The clock switch reaches the PLL whatever comes after it.
    assert(Presets("wukongSdrFull", "mhz=75", "with=eth:no").system.clkFreq.toBigDecimal == 75000000)
  }

  test("what cannot be is refused by name") {
    assert(refused("ep4cgx150Serial", "with=eth").contains("<device>:<preset>"))
    assert(refused("ep4cgx150Serial", "with=eth:wukongFull").contains("is for wukong-xc7a100t"))
    assert(refused("ep4cgx150Serial", "with=eth:ep4cgx150Gpio").contains("ep4cgx150DbFull"))
    assert(refused("ep4cgx150Serial", "with=eth:nosuch").contains("nosuch"))
    assert(refused("ep4cgx150Serial", "with=eth:no").contains("has no eth"))
    assert(refused("ep4cgx150Serial", "with=uart:no").contains("console"))
    assert(refused("wukongDualSmp", "with=eth:wukongFull").contains("has 2 systems"))
  }
}
