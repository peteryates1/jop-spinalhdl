// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import hw.MigProfile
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
    "ep4cgx150Serial" -> (() => JopConfig.ep4cgx150Serial),
    "ep4cgx150Bram" -> (() => JopConfig.ep4cgx150Bram),
    "ep4cgx150BramGc" -> (() => JopConfig.ep4cgx150BramGc),
    "ep4cgx150BramSerial" -> (() => JopConfig.ep4cgx150BramSerial),
    "ep4cgx150HwMath" -> (() => JopConfig.ep4cgx150HwMath),
    "ep4cgx150McFallback" -> (() => JopConfig.ep4cgx150McFallback),
    "ep4cgx150DbFull" -> (() => JopConfig.ep4cgx150DbFull),
    "ep4cgx150DbV5Eth" -> (() => JopConfig.ep4cgx150DbV5Eth),
    "ep4cgx150DbV5Mii" -> (() => JopConfig.ep4cgx150DbV5Mii),
    "ep4cgx150DbVgaDma" -> (() => JopConfig.ep4cgx150DbVgaDma),
    "ep4cgx150HwFloat" -> (() => JopConfig.ep4cgx150HwFloat),
    "ep4cgx150BramSmp" -> (() => JopConfig.ep4cgx150BramSmp(4, 60)),
    "ep4cgx150NoCache" -> (() => JopConfig.ep4cgx150NoCache),
    "ep4cgx150Smp" -> (() => JopConfig.ep4cgx150Smp(2, 80)),
    "minimum" -> (() => JopConfig.minimum),
    "ae115fbDdr2" -> (() => JopConfig.ae115fbDdr2),
    "ae115fbDdr2Eth" -> (() => JopConfig.ae115fbDdr2Eth),
    "ae115fbDdr2Smp" -> (() => JopConfig.ae115fbDdr2Smp(2)),
    "ae115fbDdr2SmpMshr" -> (() => JopConfig.ae115fbDdr2SmpMshr(2, 4)),
    "xc7a100tDbSerial" -> (() => JopConfig.xc7a100tDbSerial),
    "xc7a100tDbFull" -> (() => JopConfig.xc7a100tDbFull),
    "xc7a100tDbEth" -> (() => JopConfig.xc7a100tDbEth),
    "xc7a100tDbMii" -> (() => JopConfig.xc7a100tDbMii),
    "xc7a100tDbSmp" -> (() => JopConfig.xc7a100tDbSmp(2)),
    "wukongAuMatch" -> (() => JopConfig.wukongAuMatch),
    "wukongSdrAllCu" -> (() => JopConfig.wukongSdrAllCu),
    "wukongDdr3" -> (() => JopConfig.wukongDdr3),
    "wukongDdr3AllCu" -> (() => JopConfig.wukongDdr3AllCu),
    "wukongBram" -> (() => JopConfig.wukongBram),
    "wukongFull" -> (() => JopConfig.wukongFull),
    "wukongSdrFull" -> (() => JopConfig.wukongSdrFull),
    "wukongFullSmp" -> (() => JopConfig.wukongFullSmp(2)),
    "wukongSmp" -> (() => JopConfig.wukongSmp(2)),
    "wukongSdrSmp" -> (() => JopConfig.wukongSdrSmp(4, 100)),
    "wukongSdrSmpSim" -> (() => JopConfig.wukongSdrSmpSim(2, 256 * 1024)),
    "wukongDdr3Smp" -> (() => JopConfig.wukongDdr3Smp(4, MigProfile.Ddr3_400)),
    "wukongDdr3SmpMshr" -> (() => JopConfig.wukongDdr3SmpMshr(4, 4, MigProfile.Ddr3_400)),
    "wukongSmpMinimal" -> (() => JopConfig.wukongSmpMinimal(2)),
    "wukongNoDcu" -> (() => JopConfig.wukongNoDcu),
    "wukongDdr3DspMul" -> (() => JopConfig.wukongDdr3DspMul),
    "wukongDdr3Fcu" -> (() => JopConfig.wukongDdr3Fcu),
    "wukongDdr3Lcu" -> (() => JopConfig.wukongDdr3Lcu),
    "wukongDualIndependent" -> (() => JopConfig.wukongDualIndependentSmp(sdrClkMhz = 100, mig = MigProfile.Ddr3_400)),
    "wukongDualSmp" -> (() => JopConfig.wukongDualIndependentSmp(2, sdrClkMhz = 100)),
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
