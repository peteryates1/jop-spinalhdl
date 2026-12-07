// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.formal

import java.io.File

import org.scalatest.funsuite.AnyFunSuite

/**
 * NO FORMAL SPEC MAY RUN BMC BELOW DEPTH 4 -- status item 180.
 *
 * In this flow (SpinalHDL 1.12.2, SymbiYosys, Z3, `assumeInitial(reset)`) an
 * assertion under `pastValidAfterReset()` is first checked at depth 4: a
 * guarded `assert(False)` passes at depths 2 and 3 and fails at 4, with or
 * without `past(x)` / `past(x, 2)` in its condition (calibrated against
 * `Crc8Maxim` 2026-12-03, and against the jump table 2026-11-12). An
 * unguarded `assert(False)` also passes at depth 2. A spec below depth 4 is
 * therefore a pass that checked nothing -- eleven of them were, and the formal
 * job counted them.
 *
 * Reads the sources, so it needs no solver. The depth must be a literal, so a
 * value computed elsewhere cannot hide a shallow one.
 */
class FormalDepthGuardTest extends AnyFunSuite {

  val MinDepth = 4

  val specDir = new File("spinalhdl/src/test/scala/jop/formal")

  def specs: Seq[File] =
    Option(specDir.listFiles).getOrElse(Array.empty[File]).toSeq
      .filter(f => f.getName.endsWith(".scala") && f.getName != "FormalDepthGuardTest.scala")
      .sortBy(_.getName)

  def withBmcCalls(f: File): Seq[(Int, String)] = {
    val src = scala.io.Source.fromFile(f)
    try src.getLines().zipWithIndex.flatMap { case (line, i) =>
      "withBMC\\(([^)]*)\\)".r.findAllMatchIn(line).map(m => (i + 1, m.group(1).trim))
    }.toList
    finally src.close()
  }

  test("the formal specs are found") {
    assert(specs.exists(_.getName == "JumpTableFormal.scala"),
      s"no formal specs under ${specDir.getAbsolutePath} -- run from the repo root")
  }

  test(s"every formal spec runs BMC at a literal depth of at least $MinDepth") {
    val bad = for {
      f <- specs
      (line, arg) <- withBmcCalls(f)
      if !arg.matches("\\d+") || arg.toInt < MinDepth
    } yield s"${f.getName}:$line withBMC($arg)"
    assert(bad.isEmpty,
      s"${bad.size} BMC run(s) below depth $MinDepth or not a literal -- below 4, an " +
      s"assertion under pastValidAfterReset() is never checked (item 180):\n  " + bad.mkString("\n  "))
  }
}
