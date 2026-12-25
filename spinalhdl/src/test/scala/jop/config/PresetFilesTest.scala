// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.Files

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite

import jop.system.JopTopVerilog

/**
 * A preset as a data file (status items 220, steps 3.2.3-3.2.4): `presets/<assembly>/<name>.toml`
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

  // GROUPED BY ASSEMBLY (the owner's choice, 2026-12-25): a preset is
  // presets/<assembly>/<name>.toml, the folder named by the file's own
  // `assembly`; a preset's name stays flat -- JOP_PRESET=wukongSdram finds it
  // in whichever folder holds it.
  test("each preset file sits in the folder its own assembly names") {
    for (name <- PresetFiles.default.names) {
      val file = PresetFiles.default.file(name)
      val folder = file.getParent.getFileName.toString
      val assembly = PresetFiles.default.read(name).get.assembly.name
      assert(folder == assembly, s"$file is in $folder, and its assembly is $assembly")
    }
  }

  test("a preset's name is in one folder only, and nothing lies loose in presets/") {
    val dir = PresetFiles.default.dir
    val loose = Files.list(dir).iterator.asScala.filter(p => Files.isRegularFile(p) && p.toString.endsWith(".toml")).toSeq
    assert(loose.isEmpty, s"preset files outside an assembly's folder: ${loose.mkString(", ")}")
    val tmp = Files.createTempDirectory("presets")
    try {
      for (a <- Seq("one", "two")) {
        Files.createDirectories(tmp.resolve(a))
        Files.write(tmp.resolve(a).resolve("twice.toml"), "assembly = \"x\"\n".getBytes("UTF-8"))
      }
      val m = intercept[IllegalArgumentException](PresetFiles(tmp).read("twice")).getMessage
      assert(m.contains("twice") && m.contains("one") && m.contains("two"), m)
    } finally {
      Files.walk(tmp).sorted(java.util.Comparator.reverseOrder()).forEach(f => Files.delete(f))
    }
  }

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
      Files.createDirectories(dir.resolve("wukong-xc7a100t"))
      Files.write(dir.resolve("wukong-xc7a100t").resolve("wukongSdram.toml"), text.getBytes("UTF-8"))
      val c = JopTopVerilog.resolvePreset("wukongSdram", Array("wukongSdram"), PresetFiles(dir))
      assert(c.system.cpuCnt == 3)
      // and the switches vary it, as they vary any preset
      assert(JopTopVerilog.resolvePreset("wukongSdram", Array("wukongSdram", "cores=2"), PresetFiles(dir)).system.cpuCnt == 2)
    } finally {
      Files.walk(dir).sorted(java.util.Comparator.reverseOrder()).forEach(f => Files.delete(f))
    }
  }

  test("every preset with a data file is one the snapshot suites cover") {
    assert(PresetFiles.default.names.nonEmpty)
    for (n <- PresetFiles.default.names) assert(ConstraintSnapshots.presetNames.contains(n), n)
  }

  test("a broken preset file is refused, naming the file") {
    val dir = Files.createTempDirectory("presets")
    try {
      Files.createDirectories(dir.resolve("nowhere"))
      Files.write(dir.resolve("nowhere").resolve("broken.toml"), "assembly = \"nowhere\"\n".getBytes("UTF-8"))
      val m = intercept[IllegalArgumentException](PresetFiles(dir).read("broken")).getMessage
      assert(m.contains("broken.toml") && m.contains("nowhere"), m)
    } finally {
      Files.walk(dir).sorted(java.util.Comparator.reverseOrder()).forEach(f => Files.delete(f))
    }
  }
}
