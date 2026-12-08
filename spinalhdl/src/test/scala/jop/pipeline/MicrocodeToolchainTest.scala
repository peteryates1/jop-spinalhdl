// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.pipeline

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import jop.MicrocodeNames

/**
 * THE MICROCODE'S NAMES AND SPECIAL ADDRESSES AGREE WITH ITS ASSEMBLER -- status
 * item 191.
 *
 * Jopa's instruction table (`java/tools/.../Instruction.java`) is the definition
 * of the microcode encoding. Before item 191 the disassembler had drifted from
 * it (`sthw` at 0x040, `ldop` called `ldmul`, four instructions missing), the
 * decode stage still decoded an `sthw` at 0x040 that Jopa never emits, and the
 * jump table refused only one of the four special addresses Jopa writes as 0
 * when the microcode lacks the handler. The assembler's own refusals are
 * checked by `.github/scripts/check-microcode-toolchain.sh`.
 */
class MicrocodeToolchainTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")

  /** Jopa's table: (name, opcode, operand bits), from the live (uncommented) entries. */
  private lazy val jopa: Seq[(String, Int, Int)] = {
    val re = """^\s*new Instruction\("(\w+)",\s*([^,]+),\s*(\d+),""".r
    val t = src("java/tools/src/com/jopdesign/tools/Instruction.java").split("\n").toSeq.flatMap { l =>
      re.findFirstMatchIn(l).map { m =>
        val code = m.group(2).split("\\+").map(s => Integer.decode(s.trim).intValue).sum
        (m.group(1), code, m.group(3).toInt)
      }
    }
    assert(t.size > 50, s"parsed only ${t.size} instructions from Instruction.java")
    t
  }

  /** Every 10-bit word Jopa can emit -> the instruction's name. */
  private lazy val jopaWord: Map[Int, String] =
    jopa.flatMap { case (n, c, bits) => (0 until (1 << bits)).map(j => (c | j) -> n) }.toMap

  test("the disassembler names every instruction word as Jopa does") {
    val wrong = jopaWord.toSeq.sortBy(_._1).flatMap { case (w, n) =>
      val got = MicrocodeNames.nameOf(w).takeWhile(_ != ' ')
      if (got == n) None else Some(f"0x$w%03X: Jopa $n, MicrocodeNames $got")
    }
    assert(wrong.isEmpty, s"${wrong.size} words named differently:\n${wrong.take(20).mkString("\n")}")
  }

  test("the disassembler names no word Jopa cannot emit") {
    val extra = MicrocodeNames.microcodeNames.keys.toSeq.sorted.filterNot(jopaWord.contains)
      .map(w => f"0x$w%03X ${MicrocodeNames.microcodeNames(w)}")
    assert(extra.isEmpty, s"MicrocodeNames names words that are no instruction:\n${extra.mkString("\n")}")
  }

  test("the decode stage's named opcode rows are Jopa's instructions") {
    val ds = src("spinalhdl/src/main/scala/jop/pipeline/DecodeStage.scala")
    // `is(B"10'b0001000000") { /* sthw */ }` or `is(B"10'b0000000100") {  // add`
    val row = """is\(B"10'b([01]{10})"\)\s*\{\s*(?:/\*|//)\s*([a-z_0-9]+)""".r
    val rows = row.findAllMatchIn(ds).map(m => (Integer.parseInt(m.group(1), 2), m.group(2))).toSeq
    assert(rows.size > 40, s"found only ${rows.size} named decode rows")
    val wrong = rows.flatMap { case (w, n) =>
      jopaWord.get(w) match {
        case Some(j) if j == n => None
        case Some(j)           => Some(f"0x$w%03X: decoded as $n, Jopa emits $j")
        case None              => Some(f"0x$w%03X: decoded as $n, Jopa emits nothing there")
      }
    }
    assert(wrong.isEmpty, s"decode rows that are not Jopa's instructions:\n${wrong.mkString("\n")}")
    assert(!ds.contains("MmuInstructions.STHW"),
      "DecodeStage still decodes the MMU-group sthw (0x040); sthw is 0x140-0x17F")
  }

  test("a jump table refuses each special address the microcode lacks") {
    val t = JumpTableInitData.simulation
    for ((name, bad) <- Seq(
      "sys_noim"   -> (() => t.copy(sysNoimAddr = 0)),
      "sys_int"    -> (() => t.copy(sysIntAddr = 0)),
      "sys_exc"    -> (() => t.copy(sysExcAddr = 0)),
      "sys_gcstop" -> (() => t.copy(sysGcStopAddr = 0)))) {
      val ex = intercept[IllegalArgumentException](bad())
      assert(ex.getMessage.contains(name), s"the refusal should name $name: ${ex.getMessage}")
    }
  }

  test("each boot mode's jump table has all four special handlers, distinct") {
    for ((mode, t) <- Seq("simulation" -> JumpTableInitData.simulation,
                          "serial" -> JumpTableInitData.serial,
                          "flash" -> JumpTableInitData.flash)) {
      val s = Seq(t.sysNoimAddr, t.sysIntAddr, t.sysExcAddr, t.sysGcStopAddr)
      assert(s.forall(_ != 0) && s.distinct.size == 4, s"$mode: special addresses $s")
    }
  }
}
