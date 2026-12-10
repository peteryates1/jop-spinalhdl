// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite

/**
 * A MICROCODE HANDLER REACHES ONLY COMPUTE-UNIT OPERATIONS THE BUILD HAS --
 * status items 12 and 17.
 *
 * `JopPipeline` builds each compute-unit operation from a `needs*` predicate,
 * and every predicate asks one question: is some bytecode set to Hardware? A
 * bytecode set to Microcode can still reach a compute unit. It does when its
 * `_sw` handler issues `sthw`, or when it falls through into a `_hw` handler.
 * Then the predicate says the unit is unused, the unit is not built, and the
 * handler gets a stale result register. This test walks the microcode from
 * every `_sw` handler a bytecode can be routed to. It follows fall-through,
 * branches and their two delay slots, up to the `nxt` that ends the
 * bytecode. Every `sthw` it reaches must be an operation the configuration
 * builds.
 *
 * WHAT IT FOUND (2026-12-09). `lneg_sw` ends "fall through to ladd_sw", but the
 * next instructions are `ladd:`/`ladd_hw:`, which is `sthw CU_LADD`. So `lneg`
 * in microcode, the default on every board, runs on the LCU's adder. When
 * item 12's first version gated the adder on `ladd/lsub/lneg = hw` alone,
 * JopJvmTestsBramSim fell from 68/68 to 58/68. The failures were FloatTest,
 * LongTest, LongArithmetic, TypeConversion, DoubleField, DoubleArith,
 * WrapperTest, MathTest, BigMathTest and TextFormatTest. That is the exact
 * list `621aac7` (item 17) produced by skipping whole units on the same
 * predicates, with the dispatch path "unexplained". `needsLongAdd` therefore
 * counted `lneg = mc` for a while.
 *
 * PROVED RED 2026-12-09 with `needsLongAdd` = isHw("ladd", "lsub", "lneg"):
 * every preset whose lneg is microcode was named, "lneg (Microcode) reaches
 * sthw CU_LADD via lneg_sw, which this configuration does not build".
 *
 * FIXED 2026-12-10 (item 17): the lneg block now sits between `ladd_hw` and
 * `ladd_sw`, so `lneg_sw` really falls through into `ladd_sw` and reaches no
 * compute unit, and `needsLongAdd` is `ladd/lsub/lneg = hw` alone. Red on the
 * old layout with that predicate: the three tests below, 43 preset cores named.
 */
class MicrocodeCuReachabilityTest extends AnyFunSuite {
  import Implementation._

  private val asmDir = Paths.get("asm/src")

  /** One microcode instruction: its labels, its tokens (comment stripped). */
  private case class Ins(labels: Seq[String], tokens: Seq[String])

  /** jvm.asm with its includes expanded in place. Preprocessor conditionals
    * are ignored: both arms are kept. That is conservative here, since a walk
    * can only reach MORE. */
  private lazy val program: IndexedSeq[Ins] = {
    def lines(p: Path): Seq[String] =
      new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\n").toSeq.flatMap { l =>
        """^#include\s+"([^"]+)"""".r.findFirstMatchIn(l.trim) match {
          case Some(m) => lines(asmDir.resolve(m.group(1)))
          case None    => Seq(l)
        }
      }
    val out = IndexedSeq.newBuilder[Ins]
    var pending = Seq.empty[String]
    for (raw <- lines(asmDir.resolve("jvm.asm"))) {
      var l = raw.indexOf("//") match { case -1 => raw; case i => raw.substring(0, i) }
      l = l.trim
      if (l.nonEmpty && !l.startsWith("#")) {
        val lab = """^([A-Za-z_][A-Za-z0-9_]*):\s*(.*)$""".r
        l match {
          case lab(name, rest) =>
            pending :+= name
            if (rest.trim.nonEmpty) { out += Ins(pending, rest.trim.split("\\s+").toSeq); pending = Seq.empty }
          case _ =>
            out += Ins(pending, l.split("\\s+").toSeq); pending = Seq.empty
        }
      }
    }
    out.result()
  }

  private lazy val labelAt: Map[String, Int] =
    program.zipWithIndex.flatMap { case (i, n) => i.labels.map(_ -> n) }.toMap

  /** The `sthw` operands reachable from `label` before the bytecode ends. */
  private def reach(label: String): Set[String] = {
    val seen = scala.collection.mutable.Set[Int]()
    val ops = scala.collection.mutable.Set[String]()
    def walk(start: Int, limit: Int): Unit = {
      var pc = start; var left = limit
      while (pc < program.size && left != 0 && seen.add(pc)) {
        val t = program(pc).tokens
        if (t.head == "sthw") ops += t(1)
        if (t.contains("nxt")) return
        t.head match {
          case "jmp" => walk(labelAt(t(1)), -1); walk(pc + 1, 2); return
          case "bz" | "bnz" => walk(labelAt(t(1)), -1)
          case _ =>
        }
        pc += 1; left -= 1
      }
    }
    walk(labelAt(label), -1)
    ops.toSet
  }

  /** Whether `cc`'s pipeline builds operation `op` -- JopPipeline's own wiring. */
  private def built(cc: JopCoreConfig, op: String): Boolean = {
    def hw(n: String*) = n.exists(cc.impl(_) == Hardware)
    op.stripPrefix("CU_") match {
      case "IMUL" | "IMUL_WIDE"          => cc.needsIntMul
      case "IDIV" | "IREM"               => cc.needsIntDiv
      case "FADD" | "FSUB" | "FMUL" | "FDIV" => cc.needsFloatCompute
      case "FCMPL" | "FCMPG"             => hw("fcmpl", "fcmpg")
      case "I2F"                         => hw("i2f")
      case "F2I"                         => hw("f2i")
      case "LADD" | "LSUB"               => cc.needsLongAdd
      case "LCMP"                        => cc.needsLongCmp
      case "LMUL"                        => cc.needsLongMul
      case "LSHL" | "LSHR" | "LUSHR"     => cc.needsLongShift
      case "LDIV" | "LREM"               => false
      case "DADD" | "DSUB"               => cc.needsDoubleAdd
      case "DMUL"                        => cc.needsDoubleMul
      case "DDIV"                        => cc.needsDoubleDiv
      case "DCMPL" | "DCMPG"             => cc.needsDoubleCmp
      case c @ ("I2D" | "D2I" | "L2D" | "D2L" | "F2D" | "D2F") => hw(c.toLowerCase)
      case other => fail(s"sthw $op: no rule for whether it is built -- add one mirroring JopPipeline")
    }
  }

  /** Every configurable bytecode that has a `_sw` handler, and what it reaches. */
  private lazy val swReach: Map[String, Set[String]] =
    BytecodeConfig.all.map(_.name).filter(n => labelAt.contains(s"${n}_sw"))
      .map(n => n -> reach(s"${n}_sw")).toMap

  test("the microcode is read and walked") {
    assert(labelAt.contains("ladd_sw") && labelAt.contains("lmul_sw") && labelAt.contains("imul_sw"))
    assert(swReach("lmul") == Set("CU_IMUL_WIDE", "CU_IMUL"), s"lmul_sw reaches ${swReach("lmul")}")
    assert(swReach("ladd").isEmpty, s"ladd_sw reaches ${swReach("ladd")}")
    // Item 17: lneg_sw falls through into ladd_sw, not ladd_hw's sthw CU_LADD.
    assert(swReach("lneg").isEmpty, s"lneg_sw reaches ${swReach("lneg")}")
  }

  test("every bytecode routed to microcode reaches only operations its preset builds") {
    val wrong = for {
      (name, preset) <- TestPresets.all
      sys <- preset.resolvedSystems
      cc <- sys.coreConfigs.distinct
      (bc, ops) <- swReach.toSeq.sortBy(_._1)
      if cc.impl(bc) == Microcode
      op <- ops.toSeq.sorted if !built(cc, op)
    } yield s"$name [${sys.name}]: $bc (Microcode) reaches sthw $op via ${bc}_sw, which this configuration does not build"
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }

  test("the same holds for every single-bytecode microcode choice on a default core") {
    // Not only the presets: any one bytecode switched to mc that validates.
    val wrong = for {
      bc <- swReach.keys.toSeq.sorted
      cc <- scala.util.Try { val c = JopCoreConfig(bytecodes = Map(bc -> "mc")); c.resolveJumpTable; c }.toOption.toSeq
      op <- swReach(bc).toSeq.sorted if !built(cc, op)
    } yield s"$bc = mc reaches sthw $op, which is not built"
    // lmul = mc on a default core is refused by JopCoreConfig's require
    // (it needs imul = hw), so it never gets here.
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }
}
