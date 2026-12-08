// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.core

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite

/**
 * THE MICROCODE AND THE COMPUTE UNITS TAKE THE `sthw` OPERATIONS FROM ONE
 * DEFINITION, `CuOp` -- status item 192.
 *
 * Before it, jvm.asm wrote `sthw 34` with "LCU lmul" in a comment, and each
 * unit matched `io.op === 2`. They agreed because nobody had renumbered one.
 */
class ComputeUnitOpTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  private val microcode = Seq("asm/src/jvm.asm", "asm/src/jvm_call.inc", "asm/src/jvm_long.inc", "asm/src/jvm_double.inc")
  private val units = Seq("IntegerComputeUnit", "FloatComputeUnit", "LongComputeUnit", "DoubleComputeUnit")
    .map(u => s"spinalhdl/src/main/scala/jop/core/$u.scala")

  test("asm/src/cu.inc is exactly CuOp.asmInclude") {
    assert(Files.exists(Paths.get("asm/src/cu.inc")), "asm/src/cu.inc is missing")
    assert(src("asm/src/cu.inc") == CuOp.asmInclude,
      "asm/src/cu.inc differs from CuOp.asmInclude -- rewrite it from CuOp")
  }

  test("the microcode starts every compute-unit operation by name") {
    assert(src("asm/src/jvm.asm").contains("#include \"cu.inc\""), "jvm.asm does not include cu.inc")
    val defined = CuOp.all.map("CU_" + _._1).toSet
    val bad = for (f <- microcode; (l, n) <- src(f).split("\n").zipWithIndex;
                   m <- """^\s*sthw\s+(\S+)""".r.findFirstMatchIn(l) if !defined.contains(m.group(1)))
      yield s"$f:${n + 1}: ${l.trim}"
    assert(bad.isEmpty, s"sthw with an operand that is no CuOp name:\n${bad.mkString("\n")}")
  }

  test("each compute unit decodes its operations by name") {
    val bad = for (f <- units; (l, n) <- src(f).split("\n").zipWithIndex
                   if l.matches(""".*\b(io\.op|opcodeReg)\s*(===|=/=)\s*[0-9].*""")) yield s"$f:${n + 1}: ${l.trim}"
    assert(bad.isEmpty, s"a compute unit compares its operation with a number:\n${bad.mkString("\n")}")
    val top = src("spinalhdl/src/main/scala/jop/core/ComputeUnitTop.scala")
    assert(!top.matches("""(?s).*unitSel\s*===\s*[0-9].*"""), "ComputeUnitTop selects a unit by number")
  }
}
