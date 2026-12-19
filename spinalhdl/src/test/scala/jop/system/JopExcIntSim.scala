// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import jop.utils.{JopFileLoader, TestHistory, JopSimDefaults}
import jop.sim.SimLoop
import jop.config.MicrocodePaths

/**
 * Does a caught exception leave interrupts enabled? (status item 186.)
 *
 * Runs java/apps/Small ExcIntTest.jop: with interrupts on, it catches a
 * hardware NullPointerException, a hardware ArrayIndexOutOfBoundsException and
 * a software ArithmeticException, and after each requires a software interrupt
 * to be delivered; inside a monitor, the interrupt must be held until the
 * monitor is left. See ExcIntTest.java for why the catch re-enables them.
 *
 * Verdict from CONTENT: the app's "EXCINT PASS" line, and every case line.
 *
 * Build: make -C java/apps/Small APP_NAME=ExcIntTest APP_PKG=test
 * Usage: sbt "Test / runMain jop.system.JopExcIntSim"
 */
object JopExcIntSim extends App {

  val jopFilePath = jop.utils.SimApp.jop("Small", "ExcIntTest")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 2 * 1024 * 1024 / 4)

  val bramSize = 2 * 1024 * 1024

  val run = TestHistory.startRun("JopExcIntSim", "sim-verilator", jopFilePath, romFilePath, ramFilePath)

  /** Every case the app prints; each must appear and end in " ok". */
  val judged = Seq(
    "baseline int",
    "on  NPE ", "on  AIOOBE ", "on  DIV0 ",
    "mon NPE ", "mon AIOOBE ", "mon DIV0 ",
    "on  NPE+AIOOBE int")

  JopSimDefaults.config
    .compile(JopCoreLargeBramHarness(romData, ramData, mainMemData, bramSize))
    .doSim { dut =>
      val out = new StringBuilder
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)

      val maxCycles = 20000000
      var cycle = 0
      var done = false
      // A clock callback, not a waitSampling() loop (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(!done && cycle < maxCycles) {
        cycle += 1
        if (dut.io.uartTxValid.toBoolean) {
          val c = dut.io.uartTxData.toInt
          out.append(if (c == 10 || (c >= 32 && c < 127)) c.toChar else '.')
          print(if (c == 10 || (c >= 32 && c < 127)) c.toChar else '.')
        }
        if (out.toString.contains("ExcIntTest done\n")) done = true
      }

      println(s"\n=== Simulation Complete ($cycle cycles) ===")
      val text = out.toString
      val lines = text.split("\n").toSeq

      def fail(msg: String): Unit = {
        run.finish("FAIL", msg)
        println(s"FAIL: $msg")
        System.exit(1)
      }

      if (!done) fail(s"did not finish in $maxCycles cycles; output: '$text'")
      for (j <- judged) {
        val l = lines.find(_.startsWith(j))
        if (l.isEmpty) fail(s"case '$j' missing from the output")
        if (!l.get.endsWith(" ok")) fail(s"case '${l.get}'")
      }
      if (!text.contains("EXCINT PASS")) fail("app reported EXCINT FAIL")

      run.finish("PASS", s"$cycle cycles")
      println("PASS: a caught exception leaves interrupts enabled (item 186)")
    }
}
