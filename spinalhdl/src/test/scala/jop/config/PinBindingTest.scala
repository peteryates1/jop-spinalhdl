// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import jop.generate.PinResolver
import org.scalatest.funsuite.AnyFunSuite

/**
 * `PinResolver.bindings` is every pin the generators write, and nothing else
 * (status item 216, the binding, step 1). For each preset with constraints and
 * each standalone design, the port -> ball pairs in its rendered constraint
 * files equal its bindings exactly. The records can then become the single
 * source the generators render from (step 2) without changing one byte.
 *
 * A ball is compared without Quartus's `PIN_` prefix: the board data writes it
 * both ways, and QsfGenerator normalises it.
 *
 * PROVED RED 2026-12-25, both ways:
 *  - `bindings` as an empty stub: 61 of 62 tests failed, "pinned but not
 *    bound"; only the each-port-once test passed, vacuously.
 *  - one LED bound beyond the design's `ledCount`: 19 presets failed, "bound
 *    but not pinned: led[2]".
 * The first full version missed the parked pins (`Board.parkedPins`), which
 * XdcGenerator and LpfGenerator add: the six Colorlight presets failed on
 * sdram_CKE, sdram_CSn and sdram_DQM[0-3] until `bindings` took them too.
 */
class PinBindingTest extends AnyFunSuite {

  private val xdcPin = """set_property PACKAGE_PIN (\S+) \[get_ports \{([^}]+)\}\]""".r
  private val qsfPin = """set_location_assignment (\S+) -to (\S+)""".r
  private val lpfPin = """LOCATE COMP "([^"]+)" SITE "([^"]+)"""".r

  private def bare(ball: String) = ball.stripPrefix("PIN_")

  /** port -> ball, from every pin line of the rendered files. */
  def generatedPins(files: Seq[(String, String)]): Map[String, String] =
    files.flatMap { case (_, body) =>
      xdcPin.findAllMatchIn(body).map(m => m.group(2) -> bare(m.group(1))).toSeq ++
        qsfPin.findAllMatchIn(body).map(m => m.group(2) -> bare(m.group(1))).toSeq ++
        lpfPin.findAllMatchIn(body).map(m => m.group(1) -> bare(m.group(2))).toSeq
    }.toMap

  def boundPins(design: BoardDesign): Map[String, String] =
    PinResolver.bindings(design).map(b => b.port -> bare(b.ball)).toMap

  private def compare(name: String, generated: Map[String, String], bound: Map[String, String]): Unit = {
    val missing = (generated.keySet -- bound.keySet).toSeq.sorted
    val extra = (bound.keySet -- generated.keySet).toSeq.sorted
    val moved = (generated.keySet & bound.keySet).filter(p => generated(p) != bound(p)).toSeq.sorted
    assert(missing.isEmpty && extra.isEmpty && moved.isEmpty,
      s"\n  $name: pinned but not bound: ${missing.mkString(" ")}" +
        s"\n  bound but not pinned: ${extra.mkString(" ")}" +
        s"\n  on another ball: ${moved.map(p => s"$p ${generated(p)}/${bound(p)}").mkString(" ")}")
  }

  for (name <- ConstraintSnapshots.snapshotted) {
    test(s"$name: the bindings are the generated pins") {
      compare(name, generatedPins(ConstraintSnapshots.render(name)), boundPins(ConstraintSnapshots.resolve(name)))
    }
  }

  for (b <- StandaloneConstraintSnapshots.builds) {
    test(s"standalone ${b.cfgName}: the bindings are the generated pins") {
      compare(b.cfgName, generatedPins(StandaloneConstraintSnapshots.render(b)),
        boundPins(StandaloneConstraintSnapshots.design(b)))
    }
  }

  test("the records name each port once") {
    for (name <- ConstraintSnapshots.snapshotted) {
      val ports = PinResolver.bindings(ConstraintSnapshots.resolve(name)).map(_.port)
      assert(ports.distinct.size == ports.size, s"$name binds ${ports.diff(ports.distinct).mkString(" ")} twice")
    }
  }
}
