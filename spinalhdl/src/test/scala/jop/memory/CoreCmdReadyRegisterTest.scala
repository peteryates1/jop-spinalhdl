// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.internals._
import jop.config.{JopConfig, JopCoreConfig}
import jop.system.JopCluster

import scala.collection.mutable

/**
 * A CORE'S BMB COMMAND READY IS A REGISTER ON EVERY MULTI-CORE DRAM BUILD --
 * status item 41.
 *
 * The arbiter's round-robin choice depends on every core's command valid, and
 * each core's ready is that choice. Unbuffered, core X's valid ran through the
 * arbiter and the L2 bridge's ready into core Y's controller state in one
 * cycle: the second failing path family of `ae115fbDdr2SmpMshr 4 4`, -1.05 to
 * -1.94 ns over five fitter seeds, behind the arbiter-mux family the
 * BmbCommandNoAdderTest fix removed. `registerCmdReady` puts a skid buffer
 * (`s2mPipe`) in front of each arbiter input, whose ready is its own register.
 *
 * The Wukong's `wukongSdrSmp 4 75` and `wukongDdr3SmpMshr 8 4` missed on the same
 * family, so the flag went from the DDR2 builds to every multi-core DRAM one.
 *
 * Structural: the combinational fan-in of a core's `io.bmb.cmd.ready` must not
 * reach the arbiter or another core.
 */
class CoreCmdReadyRegisterTest extends AnyFunSuite {

  /** Components the combinational fan-in of `root` reaches, stopping at
    * registers and at the top component's own inputs. */
  private def fanInComponents(top: Component, root: BaseType): Set[Component] = {
    val seen = mutable.HashSet[Any]()
    val comps = mutable.HashSet[Component]()
    def walk(e: Expression): Unit = if (seen.add(e)) e match {
      case bt: BaseType =>
        comps += bt.component
        val stop = bt.isReg || (bt.component == top && bt.isInput)
        if (!stop) bt.foreachStatements(s => s.foreachDrivingExpression(walk))
      case other => other.foreachDrivingExpression(walk)
    }
    walk(root)
    comps.toSet
  }

  private def cluster(registerCmdReady: Boolean): JopCluster = {
    var dut: JopCluster = null
    val cfg = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 64 * 1024,
      registerCmdReady = registerCmdReady))
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("cmdready").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 2, baseConfig = cfg); dut }
    dut
  }

  /** Does core 0's command ready depend, the same cycle, on the arbiter or core 1? */
  private def readyCrossesCores(c: JopCluster): Boolean = {
    val reached = fanInComponents(c, c.cores(0).io.bmb.cmd.ready)
    val arbiter = c.children.filter(_.getClass.getSimpleName.contains("BmbArbiter"))
    assert(arbiter.nonEmpty, "no BmbArbiter in a 2-core cluster -- the test cannot assert anything")
    reached.exists(r => arbiter.contains(r) || r == c.cores(1) || c.cores(1).children.contains(r))
  }

  test("with registerCmdReady, a core's command ready reaches neither the arbiter nor another core") {
    assert(!readyCrossesCores(cluster(registerCmdReady = true)),
      "core 0's io.bmb.cmd.ready is combinational through the arbiter: the skid buffer is missing")
  }

  test("the control: without it, the ready does come through the arbiter") {
    assert(readyCrossesCores(cluster(registerCmdReady = false)))
  }

  // THE STACK-CACHE DMA IS A SECOND ARBITER INPUT PER CORE. With only the
  // controller buffered, `wukongSdrSmp 4 75` met at +0.003 ns on the next
  // family: core 3's stackStg A -> arbiter -> SDRAM controller ready -> core
  // 1's stackCacheDma state enable, 27 levels.
  private def stackCacheCluster(registerCmdReady: Boolean): JopCluster = {
    var dut: JopCluster = null
    val built = { val c = jop.config.Presets("wukongSdrSmpSim", "cores=2"); c.builtCoreConfig(c.system, c.system.coreConfig) }
    require(built.useStackCache, "wukongSdrSmpSim no longer builds a stack cache -- pick another preset")
    val cfg = built.copy(memConfig = built.memConfig.copy(registerCmdReady = registerCmdReady))
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("cmdready").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 2, baseConfig = cfg); dut }
    dut
  }

  private def dmaReadyCrossesCores(c: JopCluster): Boolean = {
    val dma = c.cores(0).io.stackDmaBmb.getOrElse(fail("core 0 has no stack-cache DMA port"))
    val reached = fanInComponents(c, dma.cmd.ready)
    val arbiter = c.children.filter(_.getClass.getSimpleName.contains("BmbArbiter"))
    assert(arbiter.nonEmpty, "no BmbArbiter in a 2-core cluster -- the test cannot assert anything")
    reached.exists(r => arbiter.contains(r) || r == c.cores(1) || c.cores(1).children.contains(r))
  }

  test("with registerCmdReady, a core's stack-cache DMA ready is a register too") {
    assert(!dmaReadyCrossesCores(stackCacheCluster(registerCmdReady = true)),
      "core 0's stackDmaBmb.cmd.ready is combinational through the arbiter: its skid buffer is missing")
  }

  test("the control: without it, the stack-cache DMA ready comes through the arbiter") {
    assert(dmaReadyCrossesCores(stackCacheCluster(registerCmdReady = false)))
  }

  private def flag(c: JopConfig) = c.builtCoreConfig(c.system, c.system.coreConfig).memConfig.registerCmdReady

  test("set where it is measured and board-verified: DDR2 SMP, and the Wukong's DRAM SMP") {
    assert(flag(jop.config.Presets("ae115fbDdr2SmpMshr", "cores=4")))
    assert(flag(jop.config.Presets("ae115fbDdr2Smp", "cores=2")))
    // The Wukong's two that missed on the same family (item 41).
    assert(flag(jop.config.Presets("wukongSdrSmp", "cores=4", "mhz=75")), "wukongSdrSmp 4 75")
    assert(flag(jop.config.Presets("wukongDdr3SmpMshr", "cores=8", "mshrs=4", "mig=Ddr3_366")), "wukongDdr3SmpMshr 8 4 Ddr3_366")
    assert(flag(jop.config.Presets("wukongDdr3Smp", "cores=8")), "wukongDdr3Smp 8")
  }

  // ONLY THERE, by the owner's decision (2026-12-13). On the EP4CGX150,
  // `ep4cgx150Smp 4` with the skid missed at one fitter seed of four (-0.306 ns
  // against +0.079 without; seeds 2-4 alike within ~0.05 ns), and that board
  // cannot be run now; the CYC5000 2-core was neutral. Neither gains, so neither
  // changes until it is measured to help and verified on its board.
  test("not set on the SMP builds it was not measured to help: EP4CGX150 and CYC5000") {
    assert(!flag(jop.config.Presets("ep4cgx150Smp", "cores=4", "mhz=60")), "ep4cgx150Smp 4 60")
    assert(!flag(jop.config.Presets("ep4cgx150Smp", "cores=4")), "ep4cgx150Smp 4")
    assert(!flag(jop.config.Presets("cyc5000Smp", "cores=2")), "cyc5000Smp 2")
  }

  test("single-core builds and BRAM clusters do not") {
    assert(!flag(jop.config.Presets("ae115fbDdr2")))
    assert(!flag(jop.config.Presets("wukongDdr3")))
    assert(!flag(jop.config.Presets("wukongSdram")))
    assert(!flag(jop.config.Presets("ep4cgx150BramSmp", "cores=2", "mhz=50")), "ep4cgx150BramSmp 2")
  }
}
