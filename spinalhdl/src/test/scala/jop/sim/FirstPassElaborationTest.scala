// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.sim

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.internals.SpinalVerilogBoot
import spinal.lib.io.InOutWrapper
import jop.config.{JopConfig, JopCoreConfig}
import jop.memory.JopMemoryConfig
import jop.system._

/**
 * Every simulation's top level elaborates on the FIRST pass (status item 115).
 *
 * SpinalHDL's `generateVerilog` -- which SpinalSim's `compile` and the board
 * build's `JopTopVerilog` both call -- runs the elaboration once, and on ANY
 * error prints
 *
 *   [Warning] Elaboration failed (2 errors).
 *             Spinal will restart with scala trace to help you to find the problem.
 *
 * and runs it again with scala traces on the failing components. Some checks
 * are errors only on the untraced pass: an UNASSIGNED REGISTER with an init
 * value is a `PendingError` when the register has no trace and a
 * `SpinalWarning` when it has one (`PhaseCheck` in `Phase.scala`, 1.12.2). So
 * the restart succeeds, the sim runs, and every log in the project carried a
 * "failed" banner nobody read -- the first pass's messages are counted, never
 * printed. A banner that is always there hides the one that matters.
 *
 * `SpinalVerilogBoot.singleShot` is the first pass alone: it throws where
 * `generateVerilog` would restart, and the exception lists the errors. Each
 * case below is a top level a sim (or the board build) elaborates; elaboration
 * only, no Verilator, so the suite runs in seconds.
 *
 * PROVED RED 2026-12-09 on the unfixed RTL: 10 of the 13 cases failed with
 * `UNASSIGNED REGISTER (.../pipeline/cu/icu/resultReg : UInt[64 bits])` (once
 * per core), the register `IntegerComputeUnit` declares with an init and never
 * assigns when the core has no hardware multiply or divide -- the default.
 */
class FirstPassElaborationTest extends AnyFunSuite {

  // Zeros are enough: elaboration depends on the sizes, not the contents, and
  // the sizes are the default core's.
  private val core = JopCoreConfig()
  private val rom  = Seq.fill(1 << core.pcWidth)(BigInt(0))
  private val ram  = Seq.fill(1 << core.ramWidth)(BigInt(0))
  private def mem(bytes: Int) = Seq.fill(bytes / 4)(BigInt(0))

  /** The first pass's errors, one per element; empty if it elaborated. */
  private def firstPassErrors(config: SpinalConfig)(top: => Component): Seq[String] = {
    val dir = java.nio.file.Files.createTempDirectory("firstpass").toString
    try { SpinalVerilogBoot.singleShot(config.copy(targetDirectory = dir))(top); Seq.empty }
    catch {
      case e: Throwable =>
        val msg = Option(e.getMessage).getOrElse(e.toString)
        val parts = msg.split(java.util.regex.Pattern.quote(SpinalExit.errorsMessagesSeparator)).toSeq
          .map(_.trim).filter(_.nonEmpty)
          .filterNot(p => p.startsWith("Design's errors are listed above") || p.startsWith("Error detected in phase"))
        if (parts.isEmpty) Seq(msg) else parts
    }
  }

  private def firstPass(name: String, config: SpinalConfig = SpinalConfig())(top: => Component): Unit = {
    val errors = firstPassErrors(config)(top)
    assert(errors.isEmpty,
      s"$name: SpinalHDL's first elaboration pass failed -- a sim would print " +
      s"'Elaboration failed' and restart. Its ${errors.size} error(s):\n${errors.mkString("\n---\n")}")
  }

  private val at100MHz = SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz))

  test("JopCoreTestHarness, default core (JopCoreBramSim, DoAll's JopJvmTestsBramSim)") {
    firstPass("JopCoreTestHarness") {
      JopCoreTestHarness(rom, ram, mem(512 * 1024), memSize = 512 * 1024,
        coreConfig = Some(JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 512 * 1024))))
    }
  }

  test("JopCoreTestHarness with a card table (JopGenGcAppSim, the JopSim differentials)") {
    firstPass("JopCoreTestHarness+card") {
      val size = 1024 * 1024
      JopCoreTestHarness(rom, ram, mem(size), size, Some(JopCoreConfig(memConfig = JopMemoryConfig(
        mainMemSize = size, hasCardTable = true, cardTableBudgetBytes = 16 * 1024))))
    }
  }

  test("JopIhluTestHarness, 2 cores (JopIhluGcBramSim, JopIhluAppSim)") {
    firstPass("JopIhluTestHarness") { JopIhluTestHarness(2, rom, ram, mem(128 * 1024)) }
  }

  test("JopSmpTestHarness, 2 cores (JopSmpBramSim)") {
    firstPass("JopSmpTestHarness") { JopSmpTestHarness(2, rom, ram, mem(128 * 1024)) }
  }

  test("JopCoreWithSdramTestHarness (JopCoreWithSdramSim)") {
    firstPass("JopCoreWithSdramTestHarness", at100MHz) {
      JopCoreWithSdramTestHarness(rom, ram, mem(256 * 1024))
    }
  }

  test("JopCoreLargeBramHarness (DoApp, JBE and the benchmark sims)") {
    firstPass("JopCoreLargeBramHarness") { JopCoreLargeBramHarness(rom, ram, mem(2 * 1024 * 1024)) }
  }

  test("JopStackCacheTestHarness (JopStackCacheSim)") {
    firstPass("JopStackCacheTestHarness") { JopStackCacheTestHarness(rom, ram, mem(512 * 1024)) }
  }

  test("JopSmpSdramTestHarness, 2 cores (JopSmpSdramSim)") {
    firstPass("JopSmpSdramTestHarness", at100MHz) { JopSmpSdramTestHarness(2, rom, ram, mem(256 * 1024)) }
  }

  test("JopTop, wukongBram (JopTopBramSim)") {
    firstPass("JopTop wukongBram", at100MHz) {
      JopTop(config = JopConfig.wukongBram, romInit = rom, ramInit = ram,
        mainMemInit = Some(mem(256 * 1024)), mainMemSize = 256 * 1024, simulation = true)
    }
  }

  test("JopTop, ep4cgx150Serial, as the board build elaborates it (JopTopVerilog)") {
    val cfg = JopConfig.ep4cgx150Serial
    val cc = cfg.resolvedSystems.head.coreConfig
    firstPass("JopTop ep4cgx150Serial", JopSpinalConfig(cfg, "unused")) {
      InOutWrapper(JopTop(config = cfg,
        romInit = Seq.fill(1 << cc.pcWidth)(BigInt(0)), ramInit = Seq.fill(1 << cc.ramWidth)(BigInt(0))))
    }
  }

  // A KNOWN GAP, pinned rather than skipped. LruCacheCore built WITHOUT fill
  // (`hasFill = false`, what JopCardMarkSim, JopSmallGcMigSim and the other
  // cache-harness sims build) declares its four fill registers with an init
  // value and assigns them only when `io.fill` exists, so the first pass
  // refuses them. Another stream was changing LruCacheCore (status item 200)
  // when item 115 was fixed, so its fix -- `allowUnsetRegToAvoidLatch` on the
  // four, as `IntegerComputeUnit.resultReg` now has -- is left to that work.
  // Each case fails if ANY other first-pass error appears, and fails when the
  // gap closes, so it is turned into a plain `firstPass` and not forgotten.
  private def onlyKnownFillGap(name: String, config: SpinalConfig)(top: => Component): Unit = {
    val errors = firstPassErrors(config)(top)
    val known = Seq("fillWord", "fillEndWord", "fillIssued", "fillRsp")
    def isKnown(e: String) = known.exists(r => e.startsWith(s"UNASSIGNED REGISTER (toplevel/cache/$r :"))
    val other = errors.filterNot(isKnown)
    assert(other.isEmpty, s"$name: first-pass errors beyond the four known ones:\n${other.mkString("\n---\n")}")
    assert(errors.size == known.size,
      s"$name: a known gap is GONE -- the first pass now reports ${errors.size} of the four LruCacheCore " +
      "fill registers. Make this case a plain firstPass(...) like the others.")
  }

  test("JopCoreWithCacheTestHarness, no fill (JopCardMarkSim): only the four known LruCacheCore fill registers") {
    onlyKnownFillGap("JopCoreWithCacheTestHarness", SpinalConfig()) {
      JopCoreWithCacheTestHarness(rom, ram, mem(128 * 1024), hasCard = true)
    }
  }

  test("JopCoreWithMigTestHarness, no fill (JopSmallGcMigSim): only the four known LruCacheCore fill registers") {
    onlyKnownFillGap("JopCoreWithMigTestHarness", at100MHz) { JopCoreWithMigTestHarness(rom, ram, mem(128 * 1024)) }
  }

  // Did not elaborate AT ALL before item 115's guard: `io.jpc` was 12 bits
  // against the cluster's 14, a WIDTH MISMATCH the restart does not forgive.
  // No CI job runs JopSmpDdr3Sim, so nothing had noticed.
  test("JopSmpDdr3TestHarness, 2 cores (JopSmpDdr3Sim): only the four known LruCacheCore fill registers") {
    onlyKnownFillGap("JopSmpDdr3TestHarness", at100MHz) { JopSmpDdr3TestHarness(2, rom, ram, mem(128 * 1024)) }
  }
}
