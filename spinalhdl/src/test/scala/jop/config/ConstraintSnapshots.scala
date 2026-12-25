// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import hw.Manufacturer
import jop.generate.{LpfGenerator, QuartusProject, TimingConstraints, XdcGenerator}
import jop.system.JopTopVerilog

/**
 * The constraint files every preset's build reads, rendered as that build
 * renders them, and their FROZEN copies under `fixtureDir` (status item 112).
 *
 * WHAT IS RENDERED is what each toolchain's flow actually generates and reads:
 *
 *   - Altera: `QuartusProjectMain`'s project Tcl (device, sources, every pin
 *     and per-port I/O standard) and `TimingConstraintsMain`'s SDC (quartus.mk).
 *   - Xilinx: `XdcGeneratorMain`'s XDC (vivado.mk and the board Makefiles).
 *     `TimingConstraints`' own XDC rendering is not here: no flow reads it.
 *   - Lattice: `LpfGeneratorMain`'s LPF, which carries the timing too.
 *
 * Each preset is resolved exactly as `make` resolves it: by name through
 * `JopTopVerilog.resolvePreset`, with the arguments' defaults. The names are
 * read from `resolveBase` itself, so a preset added there has no snapshot
 * until one is made deliberately, and the snapshot test says so.
 *
 * A snapshot is NOT an independent oracle. It records what the generators
 * emitted on the day it was taken, so it catches CHANGE, not error; whether
 * that output was right is what `ConstraintDriftTest` checks, against
 * hand-verified files, for the presets that have one.
 *
 * TO REGENERATE (only on purpose, after reviewing why the output changed):
 *
 *   JOP_UPDATE_CONSTRAINT_SNAPSHOTS=1 sbt -Dsbt.log.noformat=true \
 *     "testOnly jop.config.ConstraintSnapshotTest"
 *
 * The run rewrites every fixture and then FAILS, so an update can never pass
 * silently; `git diff spinalhdl/src/test/resources/constraint-snapshots` is the
 * review, and the commit says why the constraints changed.
 */
object ConstraintSnapshots {

  val fixtureDir: Path = Paths.get("spinalhdl/src/test/resources/constraint-snapshots")
  val updateEnv = "JOP_UPDATE_CONSTRAINT_SNAPSHOTS"
  def updating: Boolean = sys.env.get(updateEnv).exists(v => v.nonEmpty && v != "0")

  val regenerateCommand: String =
    s"""$updateEnv=1 sbt -Dsbt.log.noformat=true "testOnly jop.config.ConstraintSnapshotTest""""

  private val resolverSource = Paths.get("spinalhdl/src/main/scala/jop/system/JopTopVerilog.scala")

  /** Every preset: those still defined in Scala, in source order, then the
    * data files (presets/<name>.toml; status item 220, step 3.2.3). */
  lazy val presetNames: Seq[String] =
    scalaPresetNames ++ PresetFiles.default.names.filterNot(scalaPresetNames.contains)

  /** Every preset name `JopTopVerilog.resolveBase` accepts, in source order. */
  lazy val scalaPresetNames: Seq[String] = {
    require(Files.exists(resolverSource),
      s"$resolverSource not found (the test expects to run from the repo root)")
    val src = new String(Files.readAllBytes(resolverSource), StandardCharsets.UTF_8)
    val start = src.indexOf("private def resolveBase")
    val end = src.indexOf("case other =>", start)
    require(start >= 0 && end > start, "resolveBase's match was not found in JopTopVerilog.scala")
    """case\s+"(\w+)"\s*=>""".r.findAllMatchIn(src.substring(start, end)).map(_.group(1)).toSeq
  }

  /** Presets whose build generates NO constraints, and so have nothing to
    * snapshot: preset -> why. The snapshot test holds each to it -- if a
    * generator learns to render one, the entry must go and a snapshot be taken. */
  val noGeneratedConstraints: Map[String, String] = {
    val dual = "a two-system design: XdcGenerator renders one system only, and " +
      "`make dual-build` reads the hand-written wukong_dual.xdc instead"
    Map("wukongDualIndependent" -> dual, "wukongDualSmp" -> dual)
  }

  /** The presets that have a snapshot. */
  lazy val snapshotted: Seq[String] = presetNames.filterNot(noGeneratedConstraints.contains)

  def resolve(name: String): JopConfig = JopTopVerilog.resolvePreset(name, Array(name))

  /** The files one preset's build generates: (file name, content). */
  def render(name: String): Seq[(String, String)] = {
    val config = resolve(name)
    config.fpgaFamily.manufacturer match {
      case Manufacturer.Altera => Seq(
        "setup_proj.tcl" -> QuartusProject.generate(config, "jop", name, Seq.empty),
        "jop.sdc"        -> TimingConstraints.forConfig(config).toSdc)
      case Manufacturer.Xilinx => Seq("constraints.xdc" -> XdcGenerator.generate(config))
      case _                   => Seq("constraints.lpf" -> LpfGenerator.generate(config))
    }
  }

  // ------------------------------------------------------------- fixture form
  //
  // One file per preset, `<preset>.snapshot`: a licence header, then each
  // rendered file after a `==== <name> ====` line. The header is not compared.

  private val sectionRx = """(?m)^==== (\S+) ====$""".r

  def fixturePath(name: String): Path = fixtureDir.resolve(s"$name.snapshot")

  def format(name: String, files: Seq[(String, String)]): String = {
    val sb = new StringBuilder
    sb.append("# SPDX-License-Identifier: GPL-3.0-or-later\n")
    sb.append("# Copyright (C) 2026 Peter Yates\n")
    sb.append(s"# FROZEN generator output for preset '$name' -- a drift guard, not an oracle.\n")
    sb.append("# Written by ConstraintSnapshotTest; never hand-edit. To regenerate:\n")
    sb.append(s"#   $regenerateCommand\n")
    files.foreach { case (f, body) =>
      sb.append(s"==== $f ====\n").append(body)
      if (!body.endsWith("\n")) sb.append("\n")
    }
    sb.toString
  }

  /** The sections of a fixture, or None if it does not exist. */
  def readFixture(name: String): Option[Seq[(String, String)]] = {
    val p = fixturePath(name)
    if (!Files.exists(p)) None
    else {
      val text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)
      val heads = sectionRx.findAllMatchIn(text).toSeq
      Some(heads.zipWithIndex.map { case (m, i) =>
        val bodyEnd = if (i + 1 < heads.size) heads(i + 1).start else text.length
        m.group(1) -> text.substring(m.end + 1, bodyEnd)
      })
    }
  }

  /** The rendered files normalised as `format` writes them. */
  def normalised(files: Seq[(String, String)]): Seq[(String, String)] =
    files.map { case (f, body) => f -> (if (body.endsWith("\n")) body else body + "\n") }

  def writeFixture(name: String, files: Seq[(String, String)]): Unit = {
    Files.createDirectories(fixtureDir)
    Files.write(fixturePath(name), format(name, files).getBytes(StandardCharsets.UTF_8))
  }

  def fixtureNames: Set[String] =
    if (!Files.isDirectory(fixtureDir)) Set.empty
    else {
      val s = Files.list(fixtureDir)
      try {
        val it = s.iterator()
        var out = Set.empty[String]
        while (it.hasNext) {
          val f = it.next().getFileName.toString
          if (f.endsWith(".snapshot")) out += f.stripSuffix(".snapshot")
        }
        out
      } finally s.close()
    }
}
