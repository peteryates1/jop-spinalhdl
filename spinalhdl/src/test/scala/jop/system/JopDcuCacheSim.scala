// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system
import jop.config._

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import jop.utils.{JopFileLoader, JopSimDefaults, TestHistory}
import jop.sim.{SimLoop, SimVerdict}
import java.io.PrintWriter

/**
 * DoAll.jop test through LruCacheCore to verify the pipelined cache is
 * functionally correct. This exercises the same memory path as DDR3 FPGA
 * but in simulation where timing doesn't matter.
 */
object JopDcuCacheSim extends App {

  // Optional MSHR count, e.g. `Test/runMain jop.system.JopDcuCacheSim 4`.
  // Running the whole JVM suite through a non-blocking cache is the broadest
  // correctness check there is for the MSHR file: the whole suite's worth of real
  // access patterns, with hits served under outstanding misses and refills
  // completing out of order. Default 1 keeps the CI job on the blocking path.
  val mshrCount = args.headOption.map(_.toInt).getOrElse(1)

  val jopFilePath = jop.utils.SimApp.jop("JvmTests", "DoAll")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam
  val logFilePath = "build/sim-logs/dcu_cache_simulation.log"

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 512 * 1024 / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (${mainMemData.count(_ != BigInt(0))} non-zero)")
  println(s"Log file: $logFilePath")

  // Match wukongFull core config (all CUs enabled)
  val fullCuConfig = JopCoreConfig(
    useDspMul = true,
    bytecodes = Map("*" -> "hw"))

  // Zero latency: tests pure cache logic (hit/miss/evict/writeback) without DDR3 timing overhead
  // This sim ran with NO seed until 2026-08-18 -- `doSim` drew a fresh one
  // every run and never printed it, so a CI failure here could not be replayed
  // at all. It is one of the three jvm-suite jobs, and it failed CI five times.
  private val simSeed: Int = JopSimDefaults.seed()

  JopSimDefaults.config
    .compile(JopCoreWithCacheTestHarness(romData, ramData, mainMemData,
      readLatency = 0, writeLatency = 0, coreConfigOverride = Some(fullCuConfig),
      mshrCount = mshrCount))
    .doSim(seed = simSeed) { dut =>
      val log = { new java.io.File(logFilePath).getParentFile.mkdirs(); new PrintWriter(logFilePath) }
      var uartOutput = new StringBuilder
      val text = new StringBuilder  // the UART's lines, as the verdict reads them
      var announced: Option[Int] = None  // DoAll's own test count, once printed
      val lineBuffer = new StringBuilder  // the UART line being received

      def logLine(msg: String): Unit = {
        log.println(msg)
        log.flush()
      }

      logLine("=== JOP DoAll Cache Simulation Log ===")

      dut.clockDomain.forkStimulus(10)  // 10ns = 100MHz
      dut.clockDomain.waitSampling(5)

      val maxCycles = 60000000  // 60M cycles
      val reportInterval = 500000
      var done = false
      var cycle = 0
      var testCount = 0

      // A clock callback, not a waitSampling() loop: a thread switch per
      // cycle was two thirds of the run time (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        cycle += 1

        // Check for UART output
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          val ch = if (char >= 32 && char < 127) char.toChar else '.'
          uartOutput.append(ch)
          text.append(if (char == 0x0A) '\n' else if (char >= 32 && char < 127) char.toChar else ' ')
          if (announced.isEmpty) announced = SimVerdict.announced(text.toString)
          // The UART's lines, each printed WHOLE when it ends, as the other
          // JVM-suite sims do. Two ways of printing it lost CI's count of
          // DoAll's `<name> ok` lines (item 177): a newline went out as '.',
          // so every line ended "ok."; and char by char, the progress report
          // below landed between a test's name and its " ok" -- DoAll prints
          // the name, runs the test, then prints the result -- and split
          // seven of 68 tests over two lines.
          if (char == 0x0A) {
            println(lineBuffer.toString)
            lineBuffer.clear()
          } else if (char >= 32 && char < 127) lineBuffer.append(char.toChar)
          logLine(f"[$cycle%8d] UART: '$ch' (0x$char%02x)")

          // Count " ok" occurrences
          val output = uartOutput.toString
          if (output.endsWith(" ok")) {
            testCount += 1
          }
        }

        // Progress report
        if (cycle > 0 && cycle % reportInterval == 0) {
          val pc = dut.io.pc.toInt
          val jpc = dut.io.jpc.toInt
          val memState = dut.io.debugMemState.toInt
          println(f"\n[$cycle%8d] PC=$pc%04x JPC=$jpc%04x memState=$memState tests=$testCount")
        }

        // Done when every test DoAll announced has printed ok. This was
        // `testCount >= 59`, written in when DoAll ran 59 tests: DoAll grew to
        // 68 and this kept stopping at 59, so CI's all-compute-units job never
        // ran the last nine -- MathTest and BigMathTest among them (item 177).
        if (announced.exists(testCount >= _)) done = true
      }

      log.close()
      if (lineBuffer.nonEmpty) println(lineBuffer.toString)

      println(s"\n\n=== Simulation Complete (${cycle} cycles) ===")
      println(s"UART Output: '${uartOutput.toString}'")
      SimVerdict.doAll(text.toString) match {
        case Right(what) => println(s"PASS: $what through the cache path")
        case Left(why) =>
          println(s"FAIL: $why (possible hang)")
          System.exit(1)
      }
    }
}
