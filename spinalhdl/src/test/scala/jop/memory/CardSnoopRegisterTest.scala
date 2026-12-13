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
 * BEHIND AN ARBITER THE CARD TABLE'S SNOOP IS REGISTERED BEFORE THE MUX --
 * status item 41.
 *
 * Snooping the arbiter's output put its round-robin choice and 4:1 mux in
 * front of the table's input register, which the fitter keeps by the table:
 * the worst endpoint of `ae115fbDdr2SmpMshr 4 4` at three of five seeds. A
 * second register inside the table (b4bfee9b) did not help -- the mux was
 * still in front of it. JopCluster now registers each arbiter input's fired
 * write and address and muxes after.
 *
 * Structural: the combinational fan-in of the table's markValid and markAddr
 * reaches neither the arbiter nor any core; and the table counts that
 * registered snoop as a mark in flight (CardTableTest checks the drain).
 */
class CardSnoopRegisterTest extends AnyFunSuite {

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

  test("a 2-core cluster's card table snoop is registered before the arbiter's choice reaches it") {
    var dut: JopCluster = null
    val cfg = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 64 * 1024,
      hasCardTable = true, cardTableBudgetBytes = 1024))
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("cardsnoop").toString)
      .generateVerilog { dut = JopCluster(cpuCnt = 2, baseConfig = cfg); dut }
    val ct = dut.cardTable.get
    val arbiter = dut.children.filter(_.getClass.getSimpleName.contains("BmbArbiter")).toSet
    assert(arbiter.nonEmpty, "no BmbArbiter in a 2-core cluster -- the test cannot assert anything")
    val cores = dut.cores.toSet[Component]
    for ((name, sig) <- Seq("markValid" -> ct.io.markValid, "markAddr" -> ct.io.markAddr)) {
      val reached = fanInComponents(dut, sig)
      assert(!reached.exists(c => arbiter.contains(c) || cores.contains(c) || cores.exists(_.children.contains(c))),
        s"the card table's $name is combinational through the arbiter or a core: the snoop is not registered")
    }
  }
}
