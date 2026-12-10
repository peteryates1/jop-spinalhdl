// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.core

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

import jop.JopPipeline
import jop.config.{JopCoreConfig, TestPresets}

/**
 * THE LONG COMPUTE UNIT'S BASE ALU HAS ITS OWN FLAGS, AND THE PIPELINE SETS
 * THEM FROM WHAT DISPATCHES TO IT -- status item 12.
 *
 * `LongComputeUnitConfig` had a flag for each of `lmul`, `ldiv`, `lrem` and the
 * shifts, but none for its base ALU: `ladd`/`lsub`/`lneg` (the 64-bit adder) and
 * `lcmp` (the signed compare). Those two states were unconditional, so anyone
 * who set every `with*` flag false expecting an empty unit got the ALU anyway.
 * `FloatComputeUnitConfig.withAdd` and the DCU's `withAdd`/`withDcmp` had no
 * such hole.
 *
 * The flags are `withAdd` (ladd, lsub, lneg) and `withLcmp` (lcmp). Both
 * default true, so a `LongComputeUnitConfig()` is the unit it always was.
 * `JopPipeline` sets them from `JopCoreConfig.needsLongAdd`/`needsLongCmp`, as
 * it sets the FCU's `withAdd` from `needsFloatCompute`.
 *
 * BOTH FOLLOW THEIR BYTECODES (item 17). Until 2026-12-10 the adder stayed on
 * every preset: `lneg_sw` fell through into `ladd_hw` (`sthw CU_LADD`), so
 * `lneg = mc` needed it, and `lneg` is IMP_ASM, always mc or hw. With the
 * adder gated on `isHw` alone, the JVM suite fell from 68/68 to 58/68, item
 * 17's failures. `lneg_sw` now sits directly above `ladd_sw`, and
 * `needsLongAdd` is `ladd/lsub/lneg = hw` alone.
 * MicrocodeCuReachabilityTest holds the predicates to the microcode.
 *
 * PROVED RED 2026-12-09 on ce37f84b: the default-config pipeline's
 * LongComputeUnit carried LCMP_EXEC although lcmp routes to lcmp_sw, and an
 * lneg-only pipeline carried the compare as well. The flag tests did not
 * compile there: the flags and predicates did not exist.
 */
class LongAluFlagTest extends AnyFunSuite {

  private val LADD = 0x61
  private val LSUB = 0x65
  private val LNEG = 0x75
  private val LCMP = 0x94
  private val addOps = Seq("ladd" -> LADD, "lsub" -> LSUB, "lneg" -> LNEG)

  /** The Verilog of the LongComputeUnit that `JopPipeline` builds for `cfg`. */
  private def pipelineLcu(cfg: JopCoreConfig): String = {
    val dir = Files.createTempDirectory("lcu-flag")
    try {
      SpinalConfig(targetDirectory = dir.toString).generateVerilog(JopPipeline(cfg))
      val text = Files.list(dir).iterator.asScala.toSeq
        .filter(_.toString.endsWith(".v"))
        .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")
      val start = text.indexOf("module LongComputeUnit")
      assert(start >= 0, "the pipeline has no LongComputeUnit module")
      text.substring(start, text.indexOf("endmodule", start))
    } finally deleteTree(dir)
  }

  private def deleteTree(p: Path): Unit = {
    if (Files.isDirectory(p)) Files.list(p).iterator.asScala.toSeq.foreach(deleteTree)
    Files.deleteIfExists(p)
  }

  /** A state the unit's FSM has a case arm for. An unused enum element is
    * still declared, and still named in the `state_string` decode SpinalHDL
    * emits for simulation, so those lines do not count. */
  private def hasState(lcu: String, state: String): Boolean =
    lcu.linesIterator.exists(l => !l.contains("_string") &&
      s"""State_\\w*_$state\\s*:""".r.findFirstIn(l).isDefined)

  private def hasAdd(lcu: String) = hasState(lcu, "LADD_EXEC")
  private def hasCmp(lcu: String) = hasState(lcu, "LCMP_EXEC")

  test("the flags default to the unit it always was") {
    val c = LongComputeUnitConfig()
    assert(c.withAdd && c.withLcmp && c.withMul && c.withDiv && c.withRem && c.withShift)
  }

  test("the flags alone empty the unit: with every flag false, ladd and lcmp do nothing") {
    import spinal.core.sim._
    def run(c: LongComputeUnitConfig, op: Int): (BigInt, Int) = {
      var out = (BigInt(0), 0)
      jop.utils.JopSimDefaults.config.compile(LongComputeUnit(c)).doSim(seed = 42) { dut =>
        val cd = dut.clockDomain
        cd.forkStimulus(10); SimTimeout(10000)
        // 5L op 3L: opa = operands(3):(2), opb = operands(1):(0)
        dut.io.operands(3) #= 0; dut.io.operands(2) #= 5
        dut.io.operands(1) #= 0; dut.io.operands(0) #= 3
        dut.io.op #= op; dut.io.start #= false
        cd.waitSampling(3)
        dut.io.start #= true; cd.waitSampling(); dut.io.start #= false
        var busy = 0
        cd.waitSampling()
        while (dut.io.busy.toBoolean && busy < 100) { cd.waitSampling(); busy += 1 }
        out = ((dut.io.resultHi.toBigInt << 32) | dut.io.resultLo.toBigInt, busy)
      }
      out
    }
    val full = LongComputeUnitConfig()
    val empty = LongComputeUnitConfig(withAdd = false, withLcmp = false,
      withMul = false, withDiv = false, withRem = false, withShift = false)
    assert(run(full, CuOp.Lcu.LADD)._1 == 8, "control: the full unit adds")
    assert(run(full, CuOp.Lcu.LCMP)._1 == 1, "control: the full unit compares")
    assert(run(empty, CuOp.Lcu.LADD) == ((BigInt(0), 0)), "the empty unit still adds")
    assert(run(empty, CuOp.Lcu.LCMP) == ((BigInt(0), 0)), "the empty unit still compares")
  }

  test("a pipeline whose long ops are microcode builds neither the adder nor the compare, and routes to _sw") {
    val cfg = JopCoreConfig()   // ladd/lsub/lneg/lcmp default to Microcode
    assert(!cfg.needsLongAdd, "lneg_sw falls through into ladd_sw: no bytecode dispatches to the adder")
    assert(!cfg.needsLongCmp)
    val lcu = pipelineLcu(cfg)
    assert(!hasAdd(lcu), "LADD_EXEC is built, though no bytecode dispatches to it")
    assert(!hasCmp(lcu), "LCMP_EXEC is built, though no bytecode dispatches to it")
    val jt = cfg.resolveJumpTable
    for ((name, op) <- addOps :+ ("lcmp" -> LCMP))
      assert(jt.entries(op) == BigInt(jt.altEntries(op)),
        f"$name (0x$op%02X) is not routed to its _sw handler")
  }

  test("a pipeline with long in hardware builds both, and routes to _hw") {
    val cfg = JopCoreConfig(bytecodes = Map("long" -> "hw"))
    assert(cfg.needsLongAdd && cfg.needsLongCmp)
    val lcu = pipelineLcu(cfg)
    assert(hasAdd(lcu) && hasCmp(lcu), "the base ALU is missing though long is hardware")
    val jt = cfg.resolveJumpTable
    for ((name, op) <- addOps :+ ("lcmp" -> LCMP))
      assert(jt.entries(op) == cfg.supersetJumpTable.entries(op) && jt.entries(op) != BigInt(jt.altEntries(op)),
        f"$name (0x$op%02X) is not routed to its _hw handler")
  }

  test("each flag follows its own bytecodes") {
    val negOnly = pipelineLcu(JopCoreConfig(bytecodes = Map("lneg" -> "hw")))
    assert(hasAdd(negOnly) && !hasCmp(negOnly), "lneg = hw needs the subtractor and nothing else")
    val addOnly = pipelineLcu(JopCoreConfig(bytecodes = Map("ladd" -> "hw")))
    assert(hasAdd(addOnly) && !hasCmp(addOnly), "ladd = hw needs the adder and nothing else")
    val cmpOnly = pipelineLcu(JopCoreConfig(bytecodes = Map("lcmp" -> "hw")))
    assert(hasCmp(cmpOnly), "lcmp = hw needs the compare")
  }

  test("every preset builds the base ALU for each long op it routes to _hw") {
    // The invariant, for every core of every preset: a bytecode whose jump-table
    // entry is still the superset's (_hw) handler has its unit state built.
    val wrong = for {
      (name, preset) <- TestPresets.all
      sys <- preset.resolvedSystems
      cc <- sys.coreConfigs.distinct
      jt = cc.resolveJumpTable
      (bc, op, built) <- addOps.map { case (n, o) => (n, o, cc.needsLongAdd) } :+ (("lcmp", LCMP, cc.needsLongCmp))
      if jt.entries(op) == cc.supersetJumpTable.entries(op) && !built
    } yield s"$name [${sys.name}]: $bc dispatches to the LCU, which is built without it"
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }
}
