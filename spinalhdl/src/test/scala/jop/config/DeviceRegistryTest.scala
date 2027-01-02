// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import hw.Manufacturer

/**
 * The device registry (status item 220, step 3.1): the device types a design
 * can name by key -- the built-in ones, and any a component adds. Step 3.2's
 * data files name their devices through it.
 */
class DeviceRegistryTest extends AnyFunSuite {

  test("the built-in types, by key") {
    assert(DeviceRegistry.builtin.keys ==
      Seq("uart", "ethernet", "sdnative", "sdspi", "vgadma", "vgatext", "cfgflash", "gpio", "xadc", "leds", "buttons"))
    assert(DeviceRegistry.builtin("ethernet") == DeviceType.Ethernet)
  }

  test("an unknown key is refused, naming the known ones") {
    val m = intercept[IllegalArgumentException](DeviceRegistry.builtin("ethernett")).getMessage
    assert(m.contains("ethernett") && m.contains("ethernet,"), m)
  }

  test("a key taken twice is refused") {
    val impostor = new DeviceType {
      val key = "uart"
      val addrBits = 1
      val interruptCount = 0
      def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: jop.io.DeviceContext) = ???
    }
    val m = intercept[IllegalArgumentException](DeviceRegistry.builtin + impostor).getMessage
    assert(m.contains("uart"), m)
  }

  test("every built-in type that JopTop wires requests its ports") {
    for (t <- DeviceRegistry.builtin.types; m <- Seq(Manufacturer.Altera, Manufacturer.Xilinx))
      assert(!t.topWiring.exists(_.hasPorts(Map.empty)) || t.ports(Map.empty, m).nonEmpty, s"${t.key} on $m")
  }

  test("each parameter a type declares is named once") {
    for (t <- DeviceRegistry.builtin.types) {
      val names = t.parameters.map(_.name)
      assert(names.distinct == names, s"${t.key}: $names")
      assert(names.forall(n => !t.retired.contains(n)), s"${t.key}: a parameter is both taken and retired")
    }
  }
}
