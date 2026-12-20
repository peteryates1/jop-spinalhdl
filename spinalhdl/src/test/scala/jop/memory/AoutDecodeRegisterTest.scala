// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.internals._
import jop.config.JopCoreConfig
import jop.system.JopCluster

import scala.collection.mutable

/**
 * A READ'S COMMAND VALID DOES NOT WAIT FOR A DECODE OF THE STACK'S A
 * REGISTER -- status item 41.
 *
 * `stmra` reads at TOS, so in IDLE the controller drives the BMB command
 * straight from `io.aout`. Whether it issues one at all depended on two
 * decodes of that value made in the same cycle: is it an I/O address
 * (answered locally instead), and is it word 1 under `stmraf` (a null
 * `arraylength`, item 129). At eight cores those compares -- 2.7 ns from
 * `a_reg` -- sat in front of the arbiter's round-robin and the L2's request
 * register: 146 of the 196 failing endpoints of `wukongDdr3Smp 8` at 100
 * MHz, all from `stackStg/a_reg[24]`.
 *
 * `JopCore` now registers both decodes beside A, from A's next value under
 * A's own load enable, so they change exactly when A does; the controller
 * reads them. Cycle-identical by construction.
 *
 * Structural: the combinational fan-in of each core's `bmb.cmd.valid`,
 * through values and the when/switch conditions they sit under, does not
 * reach the stack's A register.
 */
class AoutDecodeRegisterTest extends AnyFunSuite {

  /** The registers the combinational fan-in of `root` stops at. */
  private def registersReached(root: BaseType): Set[BaseType] = {
    val seen = mutable.HashSet[Any]()
    val regs = mutable.HashSet[BaseType]()
    def walk(e: Expression): Unit = if (seen.add(e)) e match {
      case bt: BaseType =>
        if (bt.isReg) regs += bt
        else bt.foreachStatements { s =>
          s.foreachDrivingExpression(walk)
          var scope = s.parentScope
          while (scope != null && scope.parentStatement != null) {
            scope.parentStatement.foreachDrivingExpression(walk)
            scope = scope.parentStatement.parentScope
          }
        }
      case other => other.foreachDrivingExpression(walk)
    }
    walk(root)
    regs.toSet
  }

  test("no core's BMB command valid is combinational on its stack's A register") {
    var dut: JopCluster = null
    val cfg = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 64 * 1024))
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("aoutdec").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 2, baseConfig = cfg); dut }
    for ((core, i) <- dut.cores.zipWithIndex) {
      val a = core.pipeline.stack.a
      assert(a.isReg, "the stack's A is not a register -- the test cannot assert anything")
      val regs = registersReached(core.memCtrl.io.bmb.cmd.valid)
      assert(regs.nonEmpty, s"core $i: cmd.valid reaches no register -- the walk is broken")
      assert(!regs.contains(a),
        s"core $i's memCtrl.io.bmb.cmd.valid is combinational on the stack's A register " +
          "(a decode of io.aout in front of the arbiter)")
    }
  }
}
