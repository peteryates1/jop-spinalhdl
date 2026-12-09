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
 * THE LONG COMPUTE UNIT'S BASE ALU IS BUILT ONLY WHEN SOMETHING DISPATCHES TO
 * IT -- status item 12.
 *
 * `LongComputeUnitConfig` had a flag for each of `lmul`, `ldiv`, `lrem` and the
 * shifts, but none for its base ALU: `ladd`/`lsub`/`lneg` (the 64-bit adder) and
 * `lcmp` (the signed compare). Those two states were unconditional. So a
 * pipeline whose long bytecodes all ran in microcode still built them, and
 * anyone who set every `with*` flag false expecting an empty unit got the ALU
 * anyway. `FloatComputeUnitConfig.withAdd` and the DCU's `withAdd`/`withDcmp`
 * had no such hole.
 *
 * The flags are `withAdd` (ladd, lsub, lneg -- `lneg_hw` is `0 - x` through
 * the LCU's subtract) and `withLcmp` (lcmp). Both default true, so a
 * `LongComputeUnitConfig()` is the unit it always was. `JopPipeline` sets them
 * FCU's `withAdd` from `needsFloatCompute`. The jump table reads the same
 * `bytecodes` map, so the hardware and the routing cannot disagree. A bytecode
 * routed to its `_hw` handler has its unit state built. One routed to `_sw`
 * runs pure microcode that never issues `sthw`, and its state is not built.
 *
 * PROVED RED 2026-12-09 on ce37f84b: the default-config pipeline's
 * LongComputeUnit carried both LADD_EXEC and LCMP_EXEC, so "a pipeline whose
 * long ops are microcode builds no base ALU" failed. The `lneg`-only and
 * `lcmp`-only pipelines carried the state they should not have. The other
 * tests did not compile there: the flags and predicates did not exist.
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


  test("a pipeline whose long ops are microcode builds no base ALU, and routes them to _sw") {
    val cfg = JopCoreConfig()   // ladd/lsub/lneg/lcmp default to Microcode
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
    val cmpOnly = pipelineLcu(JopCoreConfig(bytecodes = Map("lcmp" -> "hw")))
    assert(!hasAdd(cmpOnly) && hasCmp(cmpOnly), "lcmp = hw needs the compare and nothing else")
  }

}
