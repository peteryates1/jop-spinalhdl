// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite

/**
 * A component from another repository, plugged into components/ (status item 220,
 * step 3.8): its presets are found, and a preset names its device type by its
 * Scala object. thirdparty.gpio stands in for the component's code, which the
 * build compiles with JOP's; CI's component step runs a whole one.
 */
class ComponentsTest extends AnyFunSuite {
  private val preset = new String(Files.readAllBytes(PresetFiles.default.file("wukongSdram")), "UTF-8") +
    "\n[systems.devices.leds]\ntype = \"thirdparty.gpio.GpioOutType\"\nwidth = 4\n"

  /** components/ holding `gpio`, whose one preset is `text`, called `name`. */
  private def plugged[T](name: String, text: String)(body: Components => T): T = {
    val dir = Files.createTempDirectory("components")
    val file = dir.resolve(s"gpio/presets/wukong-xc7a100t/$name.toml")
    try { Files.createDirectories(file.getParent); Files.write(file, text.getBytes("UTF-8")); body(Components(dir)) }
    finally { val s = Files.walk(dir); try s.sorted(java.util.Comparator.reverseOrder[Path]).forEach(p => Files.delete(p)) finally s.close() }
  }
  private def resolve(name: String, c: Components) = Presets.resolve(name, Array(name), components = c)

  test("a component's preset is found, with its device type") {
    plugged("wukongLeds", preset) { c =>
      val leds = resolve("wukongLeds", c).system.devices("leds")
      assert(leds.deviceType == thirdparty.gpio.GpioOutType && leds.params == Map("width" -> 4))
    }
  }

  test("a preset in two places is refused, naming both") {
    plugged("wukongSdram", preset) { c =>
      val m = intercept[IllegalArgumentException](resolve("wukongSdram", c)).getMessage
      assert(m.contains("presets and ") && m.contains("gpio/presets"), m)
    }
  }

  test("an unknown preset is refused with the component's among the known") {
    plugged("wukongLeds", preset) { c =>
      val m = intercept[IllegalArgumentException](resolve("wukongLed", c)).getMessage
      assert(m.contains("wukongLeds") && m.contains("wukongSdram"), m)
    }
  }

  test("a type nobody has, or an object that is not one, is refused by name") {
    for ((name, why) <- Seq("sha257.Sha257Type" -> "no Scala object", "jop.config.Presets" -> "not a device type",
                            "sha256" -> "Scala object")) {
      val m = intercept[IllegalArgumentException](DeviceRegistry.builtin(name)).getMessage
      assert(m.contains(name) && m.contains(why), m)
    }
  }

  test("a configuration with a component's device is written and read back the same") {
    plugged("wukongLeds", preset) { c =>
      val config = resolve("wukongLeds", c)
      assert(ConfigToml.read(ConfigToml.write(config)).system.devices == config.system.devices)
    }
  }

  test("a checkout with no components has none") {
    assert(Components(Paths.get("no such folder")).names.isEmpty)
  }
}
