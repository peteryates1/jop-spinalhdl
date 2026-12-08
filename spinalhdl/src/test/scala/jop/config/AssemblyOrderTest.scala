// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import hw._
import jop.generate._

/**
 * An assembly is a SET of boards; the order they are listed in is not a fact
 * about the hardware (status item 105).
 *
 * `SystemAssembly` requires that SOME board carries an FPGA, not the first one.
 * Every composite happens to list its FPGA board first, which is what let
 * `HwVerifyDescriptor` and `LpfGenerator` read `assembly.boards.head` as "the
 * FPGA board" until 2026-10-10: a daughter-board-first assembly would have
 * given the descriptor `FAMILY=unknown` and handed the LPF the daughter board's
 * I/O standard. Nothing failed, because no such assembly existed.
 *
 * So the check is the general one: every multi-board preset, with its FPGA
 * board moved to the END of the list, must generate exactly the files it
 * generates as declared. That is red for any generator that takes the first
 * board, the first match or a first-wins merge as the FPGA's -- each of which
 * gives the same answer on today's assemblies only because of their order.
 */
class AssemblyOrderTest extends AnyFunSuite {

  private lazy val presets: Seq[(String, JopConfig)] =
    JopConfig.getClass.getMethods.toSeq
      .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig])
      .map(m => m.getName -> m.invoke(JopConfig).asInstanceOf[JopConfig])
      .sortBy(_._1)

  /** The same design with every board that carries no FPGA listed first. */
  private def fpgaLast(c: JopConfig): JopConfig = {
    val a = c.assembly
    c.copy(assembly = a.copy(boards = a.boards.filterNot(_.hasFpga) ++ a.boards.filter(_.hasFpga)))
  }

  /** A generator's output, or why it refused: a refusal must not depend on
    * board order either. */
  private def attempt(body: => String): String =
    try body catch { case e: Exception => s"REFUSED ${e.getClass.getSimpleName}: ${e.getMessage}" }

  /** Every file the generators write for a design, by name. */
  private def generated(name: String, c: JopConfig): Map[String, String] = {
    val tc = attempt {
      val t = TimingConstraints.forConfig(c)
      t.toSdc + t.toXdc + t.toLpf
    }
    val vendor: Map[String, String] = c.fpgaFamily.manufacturer match {
      case Manufacturer.Altera => Map(
        "qsf" -> attempt(QsfGenerator.generate(c)),
        "project" -> attempt(QuartusProject.generate(c, "jop", name, Seq(name))))
      case Manufacturer.Xilinx => Map("xdc" -> attempt(XdcGenerator.generate(c)))
      case _                   => Map("lpf" -> attempt(LpfGenerator.generate(c)))
    }
    Map("timing" -> tc, "descriptor" -> attempt(HwVerifyDescriptor.generate(c, name, Seq(name)))) ++ vendor
  }

  private def firstDifference(a: String, b: String): String = {
    val (la, lb) = (a.linesIterator.toVector, b.linesIterator.toVector)
    val i = la.indices.find(i => i >= lb.size || la(i) != lb(i)).getOrElse(la.size)
    s"line ${i + 1}:\n  as declared: ${la.lift(i).getOrElse("<end>")}\n  FPGA last:   ${lb.lift(i).getOrElse("<end>")}"
  }

  test("every multi-board preset generates the same files with its FPGA board listed last") {
    val multi = presets.filter(_._2.assembly.boards.size > 1)
    assert(multi.size >= 10, s"only ${multi.size} multi-board presets: ${multi.map(_._1).mkString(", ")}")
    val failures = for {
      (name, c) <- multi
      reordered = fpgaLast(c)
      if reordered.assembly.boards != c.assembly.boards
      (a, b) = (generated(name, c), generated(name, reordered))
      file <- a.keys.toSeq.sorted
      if a(file) != b(file)
    } yield s"$name $file: ${firstDifference(a(file), b(file))}"
    assert(failures.isEmpty, failures.mkString("\n"))
  }

  test("a base-board-first assembly's descriptor names the FPGA board and its family") {
    // The i5 module on Colorlight's ext board: the ext board carries no FPGA.
    val c = fpgaLast(JopConfig.colorlightI5Sdram)
    assert(!c.assembly.boards.head.hasFpga, "the test needs the FPGA board second")
    val d = HwVerifyDescriptor.generate(c, "colorlightI5Sdram", Seq("colorlightI5Sdram"))
    assert(d.linesIterator.contains(s"BOARD=${Board.ColorlightI5.name}"), d)
    assert(d.linesIterator.contains("FAMILY=ECP5"), d)
  }

  test("a base-board-first assembly's LPF takes the FPGA's I/O standard, not the base board's") {
    // A DISTINGUISHING case: give the board listed first a standard the FPGA
    // board does not have. With both at the default, reading the wrong board
    // gives the right answer.
    val base = JopConfig.colorlightI5Sdram
    val a = base.assembly
    val other = a.boards.filterNot(_.hasFpga).map(_.copy(ioStandard = IoStandard.Lvcmos25))
    val c = base.copy(assembly = a.copy(boards = other ++ a.boards.filter(_.hasFpga)))
    val lpf = LpfGenerator.generate(c)
    assert(lpf.contains("IO_TYPE=LVCMOS33"), lpf)
    assert(!lpf.contains("LVCMOS25"), lpf)
    assert(lpf.contains("# FPGA:     " + Board.ColorlightI5.fpga.get.name), lpf)
  }
}
