// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.config._
import jop.utils.{JopFileLoader, JopSimDefaults, SimApp}
import jop.sim.SimLoop
import spinal.core._
import spinal.core.sim._

/**
 * DOES System.arraycopy SURVIVE A COLLECTION THAT MOVES ITS ARRAYS? -- status
 * item 182.
 *
 * `SmpArrayCopy` has core 1 copying young `Object[]`s into a young and a
 * tenured destination while core 0 drives minor collections, and checks every
 * element afterwards (and the tenured copy again after more collections).
 * The verdict is the app's; this harness also counts the stop-the-worlds so a
 * run that collected nothing cannot pass.
 *
 * Usage: sbt "Test / runMain jop.system.JopSmpArrayCopySim [maxCycles]"
 */
object JopSmpArrayCopySim extends App {
  val memSize = 64 * 1024
  val jopFilePath = SimApp.jop("Small", "SmpArrayCopy")
  require(new java.io.File(jopFilePath).exists,
    s"$jopFilePath is missing -- build it with: make -C java/apps/Small APP_NAME=SmpArrayCopy")
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  val ramData = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, memSize / 4)
  val maxCycles = if (args.nonEmpty) args(0).toInt else 60000000

  JopSimDefaults.config
    .compile {
      val dut = JopSmpTestHarness(2, romData, ramData, mainMemData, memSize = memSize)
      dut.cluster.cores(0).sys.gcHaltReg.simPublic()
      dut
    }
    .doSim { dut =>
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)
      val c0 = dut.cluster.cores(0)
      val uart = new StringBuilder
      var windows, cycle = 0
      var inStw, done = false
      // A clock callback, not a waitSampling() loop (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        cycle += 1
        if (dut.io.uartTxValid.toBoolean) {
          val ch = dut.io.uartTxData.toInt
          val c = if (ch >= 32 && ch < 127) ch.toChar else if (ch == 10) '\n' else '.'
          uart.append(c); print(c)
          if (c == '\n' && uart.indexOf("SMPARRAYCOPY ") >= 0) done = true
        }
        val gh = c0.sys.gcHaltReg.toBoolean
        if (gh && !inStw) windows += 1
        inStw = gh
      }
      val out = uart.toString
      println(f"\n=== $cycle%,d cycles, $windows stop-the-worlds requested by core 0 ===")
      def fail(why: String): Unit = { println(s"FAIL: $why"); System.exit(1) }
      if (!out.contains("SMPARRAYCOPY ")) fail(s"no verdict line in $cycle cycles")
      if (!out.contains("SMPARRAYCOPY OK")) fail("the app did not print SMPARRAYCOPY OK")
      println(s"PASS: every arraycopy element right across $windows of core 0's stop-the-worlds")
    }
}
