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
 * A CORE'S BMB COMMAND READY IS A REGISTER ON THE A-E115FB'S SMP BUILDS --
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

  test("the A-E115FB's multi-core builds set it, and its single-core build and the other DRAM boards do not") {
    def flag(c: JopConfig) = c.builtCoreConfig(c.system, c.system.coreConfig).memConfig.registerCmdReady
    assert(flag(JopConfig.ae115fbDdr2SmpMshr(4)))
    assert(flag(JopConfig.ae115fbDdr2Smp(2)))
    assert(!flag(JopConfig.ae115fbDdr2))
    assert(!flag(JopConfig.wukongDdr3))
  }
}
