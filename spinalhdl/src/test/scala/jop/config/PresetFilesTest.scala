// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import jop.system.JopTopVerilog

/**
 * A preset as a data file (status items 220, steps 3.2.3-3.2.4): `presets/<name>.toml`
 * at the repository's root, which the resolver reads as it is written.
 *
 * Until a preset's Scala definition goes (step 3.2.4), the two must give the
 * same configuration -- equal and printing the same, so map order and number
 * forms agree as well (ConfigTomlTest says why both matter).
 */
class PresetFilesTest extends AnyFunSuite {

  // Until 2026-12-25 (status item 220, step 3.2.4) this held each file to
  // its Scala definition in JopConfig, as built: all 56 were equal, and
  // printed the same, before the definitions went.

  test("a preset is a data file, and JopConfig defines none of them") {
    val members = JopConfig.getClass.getDeclaredMethods.map(_.getName).toSet
    val both = PresetFiles.default.names.filter(members.contains)
    assert(both.isEmpty, s"JopConfig still defines preset(s): ${both.mkString(", ")}")
  }

  test("the resolver reads a preset's data file, as it is written") {
    val dir = Files.createTempDirectory("presets")
    try {
      // The file, with a field changed, in a presets directory of its own.
      val text = ConfigToml.write(Presets("wukongSdram")).replace("bootMode = \"Serial\"\n", "bootMode = \"Serial\"\ncpuCnt = 3\n")
      Files.write(dir.resolve("wukongSdram.toml"), text.getBytes("UTF-8"))
      val c = JopTopVerilog.resolvePreset("wukongSdram", Array("wukongSdram"), PresetFiles(dir))
      assert(c.system.cpuCnt == 3)
      // and the switches vary it, as they vary any preset
      assert(JopTopVerilog.resolvePreset("wukongSdram", Array("wukongSdram", "cores=2"), PresetFiles(dir)).system.cpuCnt == 2)
    } finally {
      Files.list(dir).forEach(f => Files.delete(f))
      Files.delete(dir)
    }
  }

  test("every preset with a data file is one the snapshot suites cover") {
    assert(PresetFiles.default.names.nonEmpty)
    for (n <- PresetFiles.default.names) assert(ConstraintSnapshots.presetNames.contains(n), n)
  }

  test("a broken preset file is refused, naming the file") {
    val dir = Files.createTempDirectory("presets")
    try {
      Files.write(dir.resolve("broken.toml"), "assembly = \"nowhere\"\n".getBytes("UTF-8"))
      val m = intercept[IllegalArgumentException](PresetFiles(dir).read("broken")).getMessage
      assert(m.contains("broken.toml") && m.contains("nowhere"), m)
    } finally {
      Files.list(dir).forEach(f => Files.delete(f))
      Files.delete(dir)
    }
  }
}
