// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/**
 * EVERY PRESET'S TOP-LEVEL PORTS, HELD TO A FROZEN COPY (status item 216, the
 * binding, step 3's guard).
 *
 * Step 3 moves the making of JopTop's ports from its own `io` Bundle to the
 * binding's `request()`. Whatever makes them, the top each preset builds must
 * keep its module name and every port's direction, name and width, in the
 * generated module's order. This holds them to a snapshot, one file per
 * preset, for every preset `JopTopVerilog.resolveBase` accepts, the two-system
 * designs included. The top is elaborated as the build does it
 * (`TopElaboration`).
 *
 * The standalone designs -- the exercisers and the UART test, whose tops are
 * not JopTop -- are frozen too, as `standalone-<config>.ports`: each top is
 * the one its build makes (`StandaloneDesign.elaborate`).
 *
 * It catches CHANGE, not error: that every port has a pin is TopPortPinTest's.
 *
 * Taken 2026-12-25 at 8acfa3e1: 56 presets. Every fixture equals its generated
 * module header (direction, name, width and order), and a retake was
 * byte-identical. PROVED RED, both on all 56 presets:
 *  - JopTop's `ser_txd` and `ser_rxd` declarations swapped: "the same ports,
 *    in another order";
 *  - `ser_txd` renamed (`setName("ser_txd_x")`): "- out ser_txd 1",
 *    "+ out ser_txd_x 1".
 *
 * TO REGENERATE (only on purpose, after reviewing why the ports changed):
 *
 *   JOP_UPDATE_TOP_PORT_SNAPSHOTS=1 sbt -Dsbt.log.noformat=true \
 *     "testOnly jop.config.TopPortSnapshotTest"
 *
 * The run rewrites every fixture and then FAILS, so an update never passes
 * silently; `git diff spinalhdl/src/test/resources/top-port-snapshots` is the
 * review, and the commit says why the ports changed.
 */
class TopPortSnapshotTest extends AnyFunSuite {
  import TopPortSnapshotTest._

  test("every snapshot names a preset resolveBase still accepts, or a standalone build") {
    val stale = fixtureNames -- ConstraintSnapshots.presetNames -- standaloneNames
    assert(stale.isEmpty || updating,
      s"snapshot(s) for preset(s) resolveBase no longer accepts: ${stale.toSeq.sorted.mkString(", ")} -- delete them")
  }

  for (name <- ConstraintSnapshots.presetNames) {
    test(s"$name: the top's ports match the snapshot") {
      check(name, describe(TopElaboration.elaborate(name, ConstraintSnapshots.resolve(name), "TopPortSnapshotTest")))
    }
  }

  for (b <- StandaloneConstraintSnapshots.builds) {
    test(s"standalone ${b.cfgName}: the top's ports match the snapshot") {
      val design = StandaloneConstraintSnapshots.design(b) match {
        case d: jop.system.StandaloneDesign => d
        case other => fail(s"${b.design} builds a Quartus project but is no StandaloneDesign, so its top is unreachable")
      }
      val name = s"standalone-${b.cfgName}"
      val dir = jop.generate.BuildLayout.default.standaloneDir(s"TopPortSnapshotTest-$name")
      check(name, describe(design.elaborate(dir.toString).toplevel))
    }
  }

  private def check(name: String, got: Seq[String]): Unit = {
    if (updating) {
      write(name, got)
      fail(s"$name: snapshot REWRITTEN ($updateEnv is set). Review `git diff $fixtureDir`, then run again without it.")
    }
    val want = read(name).getOrElse(
      fail(s"$name has no port snapshot ($fixtureDir/$name.ports). Take one on purpose:\n  $regenerateCommand"))
    if (got != want) {
      val removed = want.diff(got)
      val added = got.diff(want)
      fail(s"$name: the top's ports DRIFTED from $fixtureDir/$name.ports\n" +
        (if (removed.isEmpty && added.isEmpty) "  the same ports, in another order\n"
         else (removed.map("  - " + _) ++ added.map("  + " + _)).mkString("", "\n", "\n")) +
        "If the change is intended, regenerate the snapshots and say why in the commit:\n  " + regenerateCommand)
    }
  }
}

object TopPortSnapshotTest {
  val fixtureDir: Path = Paths.get("spinalhdl/src/test/resources/top-port-snapshots")
  val updateEnv = "JOP_UPDATE_TOP_PORT_SNAPSHOTS"
  def updating: Boolean = sys.env.get(updateEnv).exists(v => v.nonEmpty && v != "0")
  val regenerateCommand: String =
    s"""$updateEnv=1 sbt -Dsbt.log.noformat=true "testOnly jop.config.TopPortSnapshotTest""""

  /** The top as lines: its module name, then each port -- direction, name,
    * width -- in the generated module's order (creation order, as SpinalHDL
    * writes the module header). */
  def describe(top: Component): Seq[String] =
    s"module ${top.definitionName}" +: top.getOrdredNodeIo.map { io =>
      val dir = if (io.isInOut) "inout" else if (io.isInput) "in" else "out"
      s"$dir ${io.getName()} ${io.getBitsWidth}"
    }

  def path(name: String): Path = fixtureDir.resolve(s"$name.ports")

  /** The standalone builds' fixture names. */
  def standaloneNames: Set[String] = StandaloneConstraintSnapshots.builds.map(b => s"standalone-${b.cfgName}").toSet

  def write(name: String, lines: Seq[String]): Unit = {
    Files.createDirectories(fixtureDir)
    val header = Seq(
      "# SPDX-License-Identifier: GPL-3.0-or-later",
      "# Copyright (C) 2026 Peter Yates",
      s"# FROZEN top-level ports of preset '$name' -- a drift guard, not an oracle.",
      "# Written by TopPortSnapshotTest; never hand-edit. To regenerate:",
      s"#   $regenerateCommand")
    Files.write(path(name), (header ++ lines).mkString("", "\n", "\n").getBytes(StandardCharsets.UTF_8))
  }

  /** A fixture's lines, its header comments dropped; None if there is none. */
  def read(name: String): Option[Seq[String]] =
    if (!Files.exists(path(name))) None
    else Some(new String(Files.readAllBytes(path(name)), StandardCharsets.UTF_8)
      .split("\n").toSeq.filterNot(l => l.startsWith("#") || l.isEmpty))

  def fixtureNames: Set[String] =
    if (!Files.isDirectory(fixtureDir)) Set.empty
    else {
      val s = Files.list(fixtureDir)
      try {
        val it = s.iterator()
        var out = Set.empty[String]
        while (it.hasNext) {
          val f = it.next().getFileName.toString
          if (f.endsWith(".ports")) out += f.stripSuffix(".ports")
        }
        out
      } finally s.close()
    }
}
