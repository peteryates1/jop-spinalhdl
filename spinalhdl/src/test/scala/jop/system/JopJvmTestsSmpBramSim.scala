// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.utils.{JopFileLoader, TestHistory, JopSimDefaults}
import jop.memory.JopMemoryConfig
import jop.sim.SimVerdict
import java.io.PrintWriter
import jop.config.MicrocodePaths

/**
 * SMP BRAM simulation running JVM test suite (jvm.DoAll) on 2 cores.
 *
 * Both cores invoke main() via the SMP boot protocol in Startup.java.
 * Core 0 runs the test suite and prints results via UART.
 * Core 1 also runs the test suite (creating bus arbitration pressure,
 * method cache contention, and object/array cache stress) but its UART
 * output is silently dropped (only core 0 has a UART).
 *
 * This tests correctness under multi-core arbitration and exercises:
 * - Method cache under contention (both cores loading same methods)
 * - Object cache snoop invalidation (both cores accessing objects)
 * - Array cache under contention
 * - Memory controller arbitration
 * - Exception handling under SMP
 *
 * Usage: sbt "Test / runMain jop.system.JopJvmTestsSmpBramSim"
 */
object JopJvmTestsSmpBramSim extends App {
  val cpuCnt = 2

  val jopFilePath = jop.utils.SimApp.jop("JvmTests", "DoAll")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam
  val logFilePath = "build/sim-logs/jvmtests_smp_bram_simulation.log"

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  // 512 KB, as JopJvmTestsBramSim: DoAll.jop outgrew 256 KB (74,938 words,
  // 293 KB, on 2026-10-12), and a truncated image boots to no output at all --
  // this sim reported "No tests completed" for that reason, not a core fault.
  val bramSize = 512 * 1024
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, bramSize / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (${mainMemData.count(_ != BigInt(0))} non-zero)")
  println(s"CPU count: $cpuCnt")
  println(s"Log file: $logFilePath")

  val run = TestHistory.startRun("JopJvmTestsSmpBramSim", "sim-verilator", jopFilePath, romFilePath, ramFilePath)

  JopSimDefaults.config
    .compile(JopSmpTestHarness(cpuCnt, romData, ramData, mainMemData, memSize = bramSize))
    .doSim { dut =>
      val log = { new java.io.File(logFilePath).getParentFile.mkdirs(); new PrintWriter(logFilePath) }
      var uartOutput = new StringBuilder
      var lineBuffer = new StringBuilder

      def logLine(msg: String): Unit = {
        log.println(msg)
        log.flush()
      }

      logLine(s"=== JOP JVM Tests SMP BRAM Simulation ($cpuCnt cores) ===")

      dut.clockDomain.forkStimulus(10)  // 10ns = 100MHz
      dut.clockDomain.waitSampling(5)

      val maxCycles = 40000000  // 40M cycles -- SMP is slower due to arbitration
      val reportInterval = 1000000
      var done = false
      var cycle = 0
      var testsPassed = 0
      var testsFailed = 0

      while (cycle < maxCycles && !done) {
        cycle += 1
        dut.clockDomain.waitSampling()

        // Check for exception firing (core 0)
        if (dut.io.excFired.toBoolean) {
          val pc0 = dut.io.pc(0).toInt
          val jpc0 = dut.io.jpc(0).toInt
          logLine(f"[$cycle%8d] EXCEPTION PC=$pc0%04x JPC=$jpc0%04x")
        }

        // Check for UART output (core 0 only)
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          if (char == 10) {  // newline
            val line = lineBuffer.toString
            println(line)
            logLine(f"[$cycle%8d] $line")
            if (line.endsWith(" ok")) testsPassed += 1
            if (line.endsWith(" failed!")) testsFailed += 1
            if (line.contains("JVM exit!")) {
              // Run a bit more to flush output
              for (_ <- 0 until 5000) {
                dut.clockDomain.waitSampling()
                if (dut.io.uartTxValid.toBoolean) {
                  val c = dut.io.uartTxData.toInt
                  uartOutput.append(if (c >= 32 && c < 127) c.toChar else '\n')
                }
              }
              done = true
            }
            lineBuffer.clear()
          } else if (char >= 32 && char < 127) {
            lineBuffer.append(char.toChar)
          }
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '\n')
        }

        // Progress report
        if (cycle > 0 && cycle % reportInterval == 0) {
          val pcStr = (0 until cpuCnt).map(i => f"C${i}:PC=${dut.io.pc(i).toInt}%04x").mkString(" ")
          val haltedStr = (0 until cpuCnt).map(i => if (dut.io.halted(i).toBoolean) "H" else ".").mkString
          println(f"  [$cycle%8d] $pcStr halted=$haltedStr passed=$testsPassed failed=$testsFailed")
        }
      }

      if (lineBuffer.nonEmpty) {
        val line = lineBuffer.toString
        println(line)
        logLine(f"[$cycle%8d] $line")
      }

      logLine("")
      logLine("=== Simulation Complete ===")
      logLine(s"UART Output:\n${uartOutput.toString}")
      log.close()

      println(s"\n=== SMP JVM Tests Simulation Complete ($cpuCnt cores, $cycle cycles) ===")
      println(s"Tests passed: $testsPassed, Tests failed: $testsFailed")
      println(s"Log: $logFilePath")

      // DoAll's verdict, by its own count (item 177). This passed on any `ok`
      // with no `failed!`, so a suite that stopped part-way passed.
      SimVerdict.doAll(uartOutput.toString) match {
        case Right(what) =>
          run.finish("PASS", s"$what on $cpuCnt-core SMP in $cycle cycles")
          println(s"PASS: $what on $cpuCnt-core SMP")
        case Left(why) =>
          run.finish("FAIL", s"$why on $cpuCnt-core SMP in $cycle cycles")
          println(s"FAIL: $why")
          System.exit(1)
      }
    }
}
