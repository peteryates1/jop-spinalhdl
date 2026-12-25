// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.system.JopTopVerilog

/**
 * A preset's arguments are named switches (status item 220, step 3.2.1): a
 * preset becomes one configuration, as a data file can hold it, and a switch
 * changes it the same way on any preset. Until then 17 presets took
 * positional arguments, each read by its own Scala function.
 */
class PresetSwitchesTest extends AnyFunSuite {

  private def resolve(preset: String, args: String*): JopConfig =
    JopTopVerilog.resolvePreset(preset, (preset +: args).toArray)

  /** Each preset that took a core count, with two argument lists. */
  private val coreCounted: Seq[(String, Seq[String], Seq[String])] = Seq(
    ("ep4cgx150Smp", Seq("2"), Seq("4")),
    ("ep4cgx150BramSmp", Seq("4"), Seq("2")),
    ("wukongFullSmp", Seq("2"), Seq("3")),
    ("wukongSdrSmp", Seq("4"), Seq("2")),
    ("wukongSdrSmpSim", Seq("2"), Seq("3")),
    ("wukongSmp", Seq("2"), Seq("4")),
    ("wukongDdr3Smp", Seq("4"), Seq("2")),
    ("wukongDdr3SmpMshr", Seq("4", "4"), Seq("2", "8")),
    ("wukongSmpMinimal", Seq("2"), Seq("4")),
    ("ae115fbDdr2Smp", Seq("2"), Seq("4")),
    ("ae115fbDdr2SmpMshr", Seq("2", "4"), Seq("4", "2")),
    ("xc7a100tDbSmp", Seq("2"), Seq("4")))

  // A switch changes a field; it does not rename the system. So a name that
  // carried an argument (`smp$n`, printed in constraint headers as
  // `System: smp2`) would go stale under `cores=4`.
  test("a system's name does not carry its arguments") {
    for ((p, a, b) <- coreCounted) {
      val (na, nb) = (resolve(p, a: _*).systems.map(_.name), resolve(p, b: _*).systems.map(_.name))
      assert(na == nb, s"$p: ${a.mkString(" ")} names $na, ${b.mkString(" ")} names $nb")
    }
  }
}
