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
 * A CORE'S SNOOP OUTPUT IS A REGISTER -- status item 41.
 *
 * A store's snoop event was combinational on its write response: the
 * response's arrival (`io.bmb.rsp.fire` in HANDLE_DATA_WAIT) drove the
 * core's `snoopOut.valid`, which JopCluster ORs over every other core into
 * each listener's object- and array-cache valid bits, in the same cycle. At
 * eight cores that path -- response decode, a 7-way OR, the tag compares and
 * every valid bit's enable -- was one of the two families keeping
 * `wukongDdr3Smp 8` from 100 MHz (-0.491 ns).
 *
 * The event now leaves the controller from a register, so the invalidation
 * lands a cycle after the write completes. That is safe: a hit in the
 * response's own cycle already read the old value (the valid bits are
 * registers), every snoop is delayed alike so their order holds, and a fill
 * that read the old data is complete by the write's response, so the later
 * snoop still finds it.
 *
 * Structural: the combinational fan-in of each core's snoop input crosses
 * none of any OTHER core's input ports -- its write response above all.
 */
class SnoopRegisterTest extends AnyFunSuite {

  /** The INPUT ports the combinational fan-in of `root` crosses, stopping at
    * registers and the top's inputs, through both the assigned values and the
    * when/switch conditions they are assigned under. A snoop that comes out of a register in
    * the writing core crosses none of that core's inputs; one that is
    * combinational on its write response crosses its `bmb.rsp`. */
  private def inputsCrossed(top: Component, root: BaseType): Set[BaseType] = {
    val seen = mutable.HashSet[Any]()
    val inputs = mutable.HashSet[BaseType]()
    def walk(e: Expression): Unit = if (seen.add(e)) e match {
      case bt: BaseType =>
        if (bt.isInput) inputs += bt
        val stop = bt.isReg || (bt.component == top && bt.isInput)
        if (!stop) bt.foreachStatements { s =>
          s.foreachDrivingExpression(walk)
          // and every condition the assignment sits under: `when(rsp.fire)`
          // is a fan-in too, and the one this test exists for
          var scope = s.parentScope
          while (scope != null && scope.parentStatement != null) {
            scope.parentStatement.foreachDrivingExpression(walk)
            scope = scope.parentStatement.parentScope
          }
        }
      case other => other.foreachDrivingExpression(walk)
    }
    walk(root)
    inputs.toSet
  }

  private def within(c: Component, root: Component): Boolean =
    c == root || (c.parent != null && within(c.parent, root))

  test("a 2-core cluster's snoop input reaches no other core combinationally") {
    var dut: JopCluster = null
    val cfg = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 64 * 1024))
    assert(cfg.memConfig.hasSnoopOut && cfg.memConfig.hasCaches, "the default core has no snoop bus")
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("snoopreg").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 2, baseConfig = cfg); dut }
    for (i <- dut.cores.indices) {
      val si = dut.cores(i).io.snoopIn.getOrElse(fail(s"core $i has no snoop input"))
      val others = dut.cores.indices.filter(_ != i).map(dut.cores(_))
      for ((name, sig) <- Seq("valid" -> si.valid, "handle" -> si.handle, "index" -> si.index, "isArray" -> si.isArray)) {
        val crossed = inputsCrossed(dut, sig).filter(in => others.exists(o => within(in.component, o)))
        assert(crossed.isEmpty,
          s"core $i's snoopIn.$name is combinational on another core's inputs: " +
            crossed.map(_.getName()).toSeq.distinct.sorted.take(8).mkString(", ") +
            " -- its snoop event is not registered")
      }
    }
  }
}
