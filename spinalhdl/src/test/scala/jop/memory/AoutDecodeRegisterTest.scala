// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import jop.config.JopCoreConfig
import jop.system.JopCluster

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
 * THE SAME FOR `addrReg === 0`. HANDLE_READ's null check is a full-width
 * compare on addrReg that decides whether the handle read issues: with the
 * A decodes registered it was the next family, all 44 failing endpoints of
 * the Explore placement (-0.103 ns), addrReg[27] through five LUT levels to
 * the L2's request register. It is registered too.
 *
 * AND THE REGISTER DOES NOT WAIT FOR A CACHE'S HIT (item 250). Made from
 * addrReg's next value it did: the hit decides whether addrReg is loaded, so
 * the compare came after the array cache's tags, the state's selection and
 * the address -- ten levels, and the one path by which `cyc5000Serial` missed
 * 80 MHz (-0.570 ns) from 2026-12-20 on. It tests the handle as it comes off
 * the stack, hit or not; BmbMemoryControllerFormal holds it to addrReg.
 *
 * Structural: the combinational fan-in of each core's `bmb.cmd.valid`,
 * through values and the when/switch conditions they sit under, does not
 * reach the stack's A register, and holds no full-width compare on addrReg.
 */
class AoutDecodeRegisterTest extends AnyFunSuite {

  /** The registers the combinational fan-in of `root` stops at (jop.FanIn:
    * values and the when/switch conditions they sit under). */
  private def registersReached(root: BaseType): Set[BaseType] =
    jop.FanIn.signals(root).filter(_.isReg)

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
      // a compare whose operand is the whole of addrReg (the 2-bit I/O type
      // check reads a slice, which is fine)
      val addrReg = core.memCtrl.addrReg
      def readsAddrReg(op: spinal.core.internals.Expression): Boolean = {
        var hit = false
        op.foreachDrivingExpression(e => if (e == addrReg) hit = true)
        hit
      }
      val wideCompares = jop.FanIn.expressions(core.memCtrl.io.bmb.cmd.valid).filter(op =>
        !op.isInstanceOf[BaseType] && op.getClass.getName.contains("Equal") && readsAddrReg(op))
      assert(wideCompares.isEmpty,
        s"core $i's memCtrl.io.bmb.cmd.valid is combinational on a full-width compare of addrReg " +
          s"(${wideCompares.size}: the null check in front of the arbiter)")
    }
  }

  test("the handle's null check is not made behind a cache's hit") {
    var dut: JopCluster = null
    val cfg = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 64 * 1024))
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("nullcheck").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 1, baseConfig = cfg); dut }
    val mem = dut.cores(0).memCtrl
    val hits = Set[BaseType](mem.arrayCache.get.io.hit, mem.objectCache.get.io.hit)
    assert(jop.FanIn.loading(mem.addrReg).exists(hits), "addrReg waits for no hit -- the walk is broken")
    val found = jop.FanIn.loading(mem.handleIsNull)
    assert(found(dut.cores(0).pipeline.stack.a) && found(dut.cores(0).pipeline.stack.b), "it tests no handle off the stack")
    assert(!found.exists(hits), s"handleIsNull waits for ${found.filter(hits).mkString(", ")}")
  }
}
