// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import org.tomlj.{Toml, TomlTable}

import jop.generate.{ConstGenerator, PlatformManifest}
import jop.memory.JopIoSpace

/**
 * platform.toml (status item 223): what it says of a design is what the design is,
 * on every preset.
 */
class PlatformManifestTest extends AnyFunSuite {
  private def manifest(name: String, c: JopConfig, switches: String*) = {
    val t = Toml.parse(PlatformManifest(name, switches, c, "abc123"))
    assert(!t.hasErrors, s"$name: ${t.errors}")
    t
  }
  private def tables(t: TomlTable, key: String) =
    Option(t.getArray(key)).toSeq.flatMap(a => (0 until a.size).map(a.getTable(_)))

  test("every preset's manifest reads, and names its board, systems and devices") {
    for ((name, c) <- AllConfigs.presets) {
      val t = manifest(name, c)
      assert(t.getString("preset") == name && t.getString("board") == c.assembly.name && t.getString("fpga") == c.fpga.name)
      val systems = tables(t, "systems")
      assert(systems.map(_.getString("name")) == c.resolvedSystems.map(_.name), name)
      for ((s, of) <- systems.zip(c.resolvedSystems)) {
        assert(s.getLong("cores").intValue == of.cpuCnt, name)
        assert(BigInt(s.getLong("clock-hz")) == of.clkFreq.toBigDecimal.toBigInt, name)
        val devices = tables(s, "devices")
        assert(devices.map(_.getString("name")).toSet == of.effectiveDevices.keySet, name)
        for (d <- devices) {
          val inst = of.effectiveDevices(d.getString("name"))
          assert(DeviceRegistry.builtin(d.getString("type")) == inst.deviceType, name)
          assert(d.getLong("address").intValue == JopIoSpace.wordAddress(c.ioAddressMap(d.getString("name"))), name)
          assert(Option(d.getArray("interrupts")).fold(0)(_.size) == inst.deviceType.interruptCount, name)
        }
      }
    }
  }

  test("a device's interrupts are the numbers Const.java has") {
    val c = Presets("ep4cgx150TwoGpio")
    val const = ConstGenerator.generate(c)
    val devices = tables(tables(manifest("ep4cgx150TwoGpio", c), "systems").head, "devices")
    for ((name, k) <- Seq("gpio" -> "INT_GPIO", "leds" -> "INT_LEDS", "uart" -> "INT_UART_RX")) {
      val n = devices.find(_.getString("name") == name).get.getArray("interrupts").getLong(0)
      assert(const.contains(s"int $k = $n;"), s"$name $n")
    }
  }

  test("switches and the tested core are in it") {
    val t = manifest("ep4cgx150Serial", Presets("ep4cgx150Serial", "bc=fmul:hw"), "bc=fmul:hw")
    assert(t.getString("preset") == "ep4cgx150Serial bc=fmul:hw")
    assert(tables(t, "systems").head.getString("core").contains("NOT among the tested ones"))
  }

  test("the simulator gets the design's clock, cores and memory, up to 16 MB") {
    assert(PlatformManifest.simulatorFlags(Presets("ep4cgx150Smp", "cores=4", "mhz=60")) ==
      Seq("-Dclkfreq=60000000", "-Dcpucnt=4", "-Dmemwords=4194304"))
    assert(PlatformManifest.simulatorFlags(Presets("colorlightI5Sdram")).last == "-Dmemwords=2097152")
    assert(PlatformManifest.simulatorFlags(Presets("wukongBram")).last == "-Dmemwords=16384")
  }

  test("of a design with two systems, what is made for one has that one's constants, and the design's addresses") {
    val two = AllConfigs.presets.filter(_._2.systems.size > 1)
    assert(two.size >= 2)
    for ((name, c) <- two; s <- c.resolvedSystems) {
      val mine = c.forSystem(s.name)
      assert(mine.ioAddressMap == c.ioAddressMap && mine.systems.toSet == c.systems.toSet, name)
      val t = Toml.parse(PlatformManifest(name, Nil, mine, "abc123", Some(s.name)))
      assert(t.getString("system") == s.name && tables(t, "systems").map(_.getString("name")).head == s.name, name)
      // Its stack is its own: with a stack cache or without, which the collector has to know.
      val const = ConstGenerator.generate(mine, design = Seq(name), ofFirst = true)
      assert(const.contains(s"int STACK_CACHE = ${if (c.effectiveUseStackCache(s)) 1 else 0};"), s"$name ${s.name}")
      assert(const.contains(s", ${s.name} with ${s.cpuCnt} core"), s"$name ${s.name}")
      assert(const.contains("2 systems") == false && ConstGenerator.generate(c, design = Seq(name)).contains("2 systems"))
    }
    assert(two.exists { case (_, c) => c.systems.map(c.effectiveUseStackCache).distinct.size == 2 }, "no design tells the two apart")
    assert(intercept[IllegalArgumentException](two.head._2.forSystem("dram")).getMessage.contains("has no system dram; it has ddr3, sdr"))
  }
}
