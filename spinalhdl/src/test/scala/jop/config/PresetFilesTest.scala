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

  /** Each preset with a data file, and its Scala definition. */
  private val converted: Seq[(String, () => JopConfig)] = Seq(
    "max1000Sdram" -> (() => JopConfig.max1000Sdram),
    "cyc5000Serial" -> (() => JopConfig.cyc5000Serial),
    "cyc5000Smp" -> (() => JopConfig.cyc5000Smp(2)),
    "auSerial" -> (() => JopConfig.auSerial),
    "colorlightI5Bram" -> (() => JopConfig.colorlightI5Bram),
    "colorlightI5Sdram" -> (() => JopConfig.colorlightI5Sdram),
    "colorlightDbI9PlusSdram" -> (() => JopConfig.colorlightDbI9PlusSdram(50)),
    "colorlightDbI9PlusEth" -> (() => JopConfig.colorlightDbI9PlusEth),
    "colorlightDbI9PlusEth1000" -> (() => JopConfig.colorlightDbI9PlusEth1000),
    "colorlightDbI5Sdram" -> (() => JopConfig.colorlightDbI5Sdram),
    "colorlightDbI5Eth" -> (() => JopConfig.colorlightDbI5Eth),
    "wukongSdram" -> (() => JopConfig.wukongSdram))

  // AS BUILT (the owner's choice, 2026-12-25): a file leaves out what
  // resolution derives -- sync RAM, the memory style, the method cache's step
  // -- which a Scala preset built from another's resolved `base.system`
  // carries. So the two are held equal with their systems resolved.
  test("each preset's data file gives the configuration its Scala definition gives, as built") {
    for ((name, definition) <- converted) {
      val file = PresetConversion.built(PresetFiles.default.read(name).getOrElse(fail(s"no presets/$name.toml")))
      val scala = PresetConversion.built(definition())
      assert(file == scala, s"$name: the file and JopConfig differ")
      assert(file.toString == scala.toString, s"$name: equal, but printed differently")
    }
  }

  test("every preset file is in the list above, held to its Scala definition") {
    assert(PresetFiles.default.names.toSet == converted.map(_._1).toSet)
  }

  test("the resolver reads a preset's data file, as it is written") {
    val dir = Files.createTempDirectory("presets")
    try {
      // The file, with a field changed, in a presets directory of its own.
      val text = ConfigToml.write(JopConfig.wukongSdram).replace("bootMode = \"Serial\"\n", "bootMode = \"Serial\"\ncpuCnt = 3\n")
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

  test("a preset is a data file or a Scala definition, not both") {
    val both = PresetFiles.default.names.toSet.intersect(ConstraintSnapshots.scalaPresetNames.toSet)
    assert(both.isEmpty, s"defined twice: ${both.toSeq.sorted.mkString(", ")}")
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
