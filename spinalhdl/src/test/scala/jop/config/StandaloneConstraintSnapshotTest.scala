// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import jop.generate.{QuartusProject, TimingConstraints}
import org.scalatest.funsuite.AnyFunSuite

/**
 * The constraint files every STANDALONE design's build generates, frozen like
 * the presets' (`ConstraintSnapshotTest`): the exercisers, the flash
 * programmer and the UART test (status item 216, step 2's first guard). Step 2
 * moves the generators out of `jop.*`, and these designs use them too, through
 * `BoardDesign` rather than a preset.
 *
 * THE DESIGNS ARE FOUND AS THEIR BUILDS NAME THEM: each build object in
 * `jop.system` that calls `QuartusProject.generate(design, revision, cfgName,
 * ...)` states `val design = <object>`, `val cfgName = "..."` and
 * `val revision = "..."`, and writes the project Tcl and `<revision>.sdc`. A
 * new one has no snapshot until one is taken deliberately, and this test says
 * so. Standalone designs with a hand-written constraint file (the Vivado
 * ones: `Ddr3ExerciserTop`, `UartEchoTop`) use no generator, so there is
 * nothing here to freeze.
 *
 * PROVED RED 2026-12-24: the DB_FPGA V4's CP2102N TXD moved from J2:15 to
 * J2:17 in hw.Board -- the six designs on that assembly drift (`ser_txd`
 * PIN_AD20 -> PIN_AF20), the A-E115FB's DDR2 exerciser does not. First taken
 * the same day; two older build outputs (sdSpiExerciser, sdNativeExerciser,
 * 2026-11-01) differ from them only by item 173's later PLL change.
 *
 * TO REGENERATE (only on purpose, after reviewing why the output changed):
 *   JOP_UPDATE_CONSTRAINT_SNAPSHOTS=1 sbt -Dsbt.log.noformat=true \
 *     "testOnly jop.config.StandaloneConstraintSnapshotTest"
 * The run rewrites every fixture and then FAILS; `git diff` is the review.
 */
object StandaloneConstraintSnapshots {
  val fixtureDir: Path = Paths.get("spinalhdl/src/test/resources/constraint-snapshots-standalone")
  val regenerateCommand: String =
    s"""${ConstraintSnapshots.updateEnv}=1 sbt -Dsbt.log.noformat=true "testOnly jop.config.StandaloneConstraintSnapshotTest""""

  private val systemDir = Paths.get("spinalhdl/src/main/scala/jop/system")

  /** One standalone build: where it is, its design object, its configuration
    * name (the build directory) and its Quartus revision. */
  case class Build(source: String, design: String, cfgName: String, revision: String)

  private def read(p: Path): String = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  /** Every build that generates a Quartus project from a BoardDesign. */
  lazy val builds: Seq[Build] = {
    require(Files.isDirectory(systemDir), s"$systemDir not found (the test expects to run from the repo root)")
    val s = Files.list(systemDir)
    val files = try { val it = s.iterator(); var acc = Vector.empty[Path]; while (it.hasNext) acc :+= it.next(); acc }
                finally s.close()
    files.filter(_.toString.endsWith(".scala")).sortBy(_.toString).flatMap { p =>
      val src = read(p)
      if (!src.contains("QuartusProject.generate(design, revision, cfgName")) None
      else {
        def v(name: String, rx: String): String = (s"""val $name\\s*=\\s*$rx""".r.findFirstMatchIn(src)
          .getOrElse(throw new IllegalStateException(s"$p calls QuartusProject.generate but states no `val $name`"))
          .group(1))
        Some(Build(p.getFileName.toString, v("design", """(\w+)"""), v("cfgName", "\"(\\w+)\""),
          v("revision", "\"(\\w+)\"")))
      }
    }
  }

  /** The design object a build names, as the build sees it: jop.system.<name>. */
  def design(b: Build): BoardDesign =
    Class.forName(s"jop.system.${b.design}$$").getField("MODULE$").get(null).asInstanceOf[BoardDesign]

  /** The files the build generates: (file name, content), newline-terminated. */
  def render(b: Build): Seq[(String, String)] = {
    val d = design(b)
    Seq("setup_proj.tcl" -> QuartusProject.generate(d, b.revision, b.cfgName, Seq.empty),
        s"${b.revision}.sdc" -> TimingConstraints.forConfig(d).toSdc)
      .map { case (f, body) => f -> (if (body.endsWith("\n")) body else body + "\n") }
  }

  def fixturePath(b: Build): Path = fixtureDir.resolve(s"${b.cfgName}.snapshot")

  def format(b: Build, files: Seq[(String, String)]): String = {
    val sb = new StringBuilder
    sb.append("# SPDX-License-Identifier: GPL-3.0-or-later\n")
    sb.append("# Copyright (C) 2026 Peter Yates\n")
    sb.append(s"# FROZEN generator output for standalone design '${b.cfgName}' (${b.source}) -- a drift guard, not an oracle.\n")
    sb.append("# Written by StandaloneConstraintSnapshotTest; never hand-edit. To regenerate:\n")
    sb.append(s"#   $regenerateCommand\n")
    files.foreach { case (f, body) => sb.append(s"==== $f ====\n").append(body) }
    sb.toString
  }

  private val sectionRx = """(?m)^==== (\S+) ====$""".r

  def readFixture(b: Build): Option[Seq[(String, String)]] = {
    val p = fixturePath(b)
    if (!Files.exists(p)) None
    else {
      val text = read(p)
      val heads = sectionRx.findAllMatchIn(text).toSeq
      Some(heads.zipWithIndex.map { case (m, i) =>
        val end = if (i + 1 < heads.size) heads(i + 1).start else text.length
        m.group(1) -> text.substring(m.end + 1, end)
      })
    }
  }

  def fixtureNames: Set[String] =
    if (!Files.isDirectory(fixtureDir)) Set.empty
    else {
      val s = Files.list(fixtureDir)
      try { val it = s.iterator(); var acc = Set.empty[String]
        while (it.hasNext) { val f = it.next().getFileName.toString
          if (f.endsWith(".snapshot")) acc += f.stripSuffix(".snapshot") }
        acc } finally s.close()
    }
}

class StandaloneConstraintSnapshotTest extends AnyFunSuite {
  import StandaloneConstraintSnapshots._
  private def updating = ConstraintSnapshots.updating

  test("the standalone builds are found in jop.system") {
    val names = builds.map(_.cfgName)
    assert(names.contains("uartTest") && names.contains("ddr2Exerciser") && names.contains("flashProgrammer"),
      s"found ${builds.mkString(", ")}")
    assert(names.distinct.size == names.size, s"two builds share a configuration name: ${names.mkString(", ")}")
  }

  test("every standalone snapshot names a build that still generates one") {
    val stale = fixtureNames -- builds.map(_.cfgName)
    assert(stale.isEmpty || updating, s"snapshot(s) for no current build: ${stale.toSeq.sorted.mkString(", ")} -- delete them")
  }

  for (b <- builds) {
    test(s"${b.cfgName} (${b.source}): generated constraints match the snapshot") {
      val rendered = render(b)
      if (updating) {
        Files.createDirectories(fixtureDir)
        Files.write(fixturePath(b), format(b, rendered).getBytes(StandardCharsets.UTF_8))
        fail(s"${b.cfgName}: snapshot REWRITTEN (${ConstraintSnapshots.updateEnv} is set). Review `git diff " +
          s"$fixtureDir`, commit it with the reason, and re-run without the variable.")
      }
      val frozen = readFixture(b).getOrElse(fail(
        s"${b.cfgName} has no constraint snapshot. If it is a new standalone build, take one deliberately:\n  $regenerateCommand"))
      assert(frozen.map(_._1) == rendered.map(_._1),
        s"${b.cfgName}: the snapshot holds ${frozen.map(_._1).mkString(", ")}; the build generates ${rendered.map(_._1).mkString(", ")}")
      for (((file, want), (_, got)) <- frozen.zip(rendered) if want != got) {
        val removed = want.linesIterator.toVector.diff(got.linesIterator.toVector)
        val added = got.linesIterator.toVector.diff(want.linesIterator.toVector)
        fail(s"${b.cfgName}: generated $file DRIFTED from its snapshot (${fixturePath(b)}).\n" +
          (removed.take(20).map("  - " + _) ++ added.take(20).map("  + " + _)).mkString("\n") +
          "\nIf the change is intended, regenerate and say why in the commit:\n  " + regenerateCommand)
      }
    }
  }
}
