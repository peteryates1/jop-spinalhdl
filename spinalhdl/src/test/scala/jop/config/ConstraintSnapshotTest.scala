// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

/**
 * EVERY PRESET'S GENERATED CONSTRAINTS, HELD TO A FROZEN COPY -- status item 112.
 *
 * `ConstraintDriftTest` diffs the generators against hand-verified files, which
 * is the strong check, but only some presets have such a file. This is the
 * weak check for all of them: the project Tcl and SDC (Altera), XDC (Xilinx)
 * or LPF (Lattice) that each preset's build generates must be byte-identical
 * to the snapshot under `ConstraintSnapshots.fixtureDir`.
 *
 * It says the output did not CHANGE, not that it is right. A change to a
 * generator or a board definition that moves any preset's pins, I/O standards,
 * clocks or project settings turns that preset red here, and the fixture is
 * regenerated deliberately (`ConstraintSnapshots.regenerateCommand`) with the
 * reason in the commit -- the way item 104 established "byte-identical for 27
 * presets" by hand, made permanent.
 *
 * Which presets ALSO have an independent oracle is listed in
 * `ConstraintDriftTest`.
 *
 * PROVED RED 2026-12-08 by the same scratch edits as ConstraintDriftTest: one
 * EP4CGX150 SDRAM pin moved (11 presets), the A-E115FB's clk_in standard (4),
 * the board clock doubled (51: all but the A-E115FB's, whose clocks the DDR2
 * PHY owns), LVCMOS25 on Xilinx LEDs (28), the console crossed (all 55).
 * Regenerating with nothing changed rewrote all 55 byte-identically.
 */
class ConstraintSnapshotTest extends AnyFunSuite {
  import ConstraintSnapshots._

  test("the preset list is read from resolveBase") {
    assert(presetNames.size >= 40 && presetNames.contains("ep4cgx150Serial") &&
      presetNames.contains("colorlightI5Sdram") && presetNames.contains("ae115fbDdr2"),
      s"found ${presetNames.size}: ${presetNames.mkString(", ")}")
    assert(presetNames.distinct.size == presetNames.size, "a preset name appears twice in resolveBase")
  }

  test("every snapshot names a preset resolveBase still accepts") {
    // A preset removed from resolveBase leaves its snapshot guarding nothing.
    val stale = fixtureNames -- snapshotted
    assert(stale.isEmpty || updating,
      s"snapshot(s) for preset(s) resolveBase no longer accepts: ${stale.toSeq.sorted.mkString(", ")} -- delete them")
  }

  test("the presets without a snapshot still generate no constraints") {
    val unknown = noGeneratedConstraints.keySet -- presetNames
    assert(unknown.isEmpty, s"listed as generating nothing, but not presets: ${unknown.mkString(", ")}")
    for ((name, why) <- noGeneratedConstraints) {
      val rendered = scala.util.Try(render(name))
      assert(rendered.isFailure,
        s"$name renders constraints now, so it needs a snapshot and to leave noGeneratedConstraints " +
          s"(listed because: $why)")
    }
  }

  for (name <- snapshotted) {
    test(s"$name: generated constraints match the snapshot") {
      val rendered = normalised(render(name))
      if (updating) {
        writeFixture(name, rendered)
        fail(s"$name: snapshot REWRITTEN ($updateEnv is set). Review `git diff ${fixtureDir}`, " +
          "commit it with the reason, and re-run without the variable.")
      }
      val frozen = readFixture(name).getOrElse(fail(
        s"$name has no constraint snapshot. If it is a new preset, take one deliberately:\n  $regenerateCommand"))

      assert(frozen.map(_._1) == rendered.map(_._1),
        s"$name: the snapshot holds ${frozen.map(_._1).mkString(", ")}; the build generates ${rendered.map(_._1).mkString(", ")}")

      for (((file, want), (_, got)) <- frozen.zip(rendered) if want != got) {
        val w = want.linesIterator.toVector
        val g = got.linesIterator.toVector
        val removed = w.diff(g)
        val added = g.diff(w)
        fail(s"$name: generated $file DRIFTED from its snapshot ($fixtureDir/$name.snapshot).\n" +
          (removed.take(20).map("  - " + _) ++ added.take(20).map("  + " + _)).mkString("\n") +
          (if (removed.size + added.size > 40) s"\n  ... ${removed.size} line(s) gone, ${added.size} new" else "") +
          "\nIf the change is intended, regenerate the snapshots and say why in the commit:\n  " +
          regenerateCommand)
      }
    }
  }
}
