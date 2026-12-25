// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.utils.{JopFileLoader, JopSimDefaults, TestHistory}
import jop.memory.JopMemoryConfig
import jop.sim.{SimLoop, SimVerdict}
import java.io.PrintWriter
import jop.config.{JopCoreConfig, MicrocodePaths}

/**
 * BRAM simulation running JVM test suite (jvm.DoAll)
 */
object JopJvmTestsBramSim extends App {

  // App selectable, so the non-cache path can be pointed at jvm.DeepAll (192
  // usable stack words against ~250 needed). It HUNG until spOv was wired to
  // EXC_SPOV (item 133); now the overflow is reported uncaught and the program
  // ends, as every overflow does without a stack cache (item 185).
  val appName = if (args.length > 1) args(1) else "DoAll"
  // Optional preset switches for the core AND the image, e.g. `stack=512`
  // (a 512-word stack RAM, item 197): the image is the one built with
  // JOP_PRESET="ep4cgx150Serial stack=512", whose Const matches.
  val presetArgs: Seq[String] = args.drop(2).toSeq
  val jopFilePath = s"${jop.generate.BuildLayout.default.javaDir(jop.utils.SimApp.defaultPreset, presetArgs)}" +
    s"/apps/${if (args.length > 0) args(0) else "JvmTests"}/$appName.jop"
  private val baseCore = JopCoreConfig(memConfig = JopMemoryConfig(mainMemSize = 512 * 1024))
  val coreConfig: JopCoreConfig = presetArgs.find(_.startsWith("stack=")).fold(baseCore) { a =>
    val probe = jop.config.Presets("ep4cgx150Serial")
    val sc = jop.config.StackOverride(probe, a.substring(6)).system.coreConfig
    baseCore.copy(ramWidth = sc.ramWidth, stackOverflowMarginOverride = sc.stackOverflowMarginOverride)
  }
  println(s"Stack RAM ${1 << coreConfig.ramWidth} words, overflow at SP >= ${coreConfig.stackConfig.stackOverflowThreshold}")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam
  val logFilePath = "build/sim-logs/jvmtests_bram_simulation.log"

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val bramSize = 512 * 1024  // 512KB — DoAll.jop code is ~280KB, leaving ~230KB heap
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, bramSize / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries")

  // Seed handling and the --x-initial 0 X-state defence both live in
  // JopSimDefaults; see the long note there for why this suite was flaky.
  private val simSeed: Int = JopSimDefaults.seed()

  JopSimDefaults.config
    .compile(JopCoreTestHarness(romData, ramData, mainMemData, memSize = bramSize, coreConfig = Some(coreConfig)))
    .doSim(seed = simSeed) { dut =>
      val log = { new java.io.File(logFilePath).getParentFile.mkdirs(); new PrintWriter(logFilePath) }
      var uartOutput = new StringBuilder
      var lineBuffer = new StringBuilder

      def logLine(msg: String): Unit = {
        log.println(msg)
        log.flush()
      }

      logLine("=== JOP JVM Tests BRAM Simulation ===")

      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)

      val maxCycles = 60000000
      val reportInterval = 100000

      // Ends at DoAll's "JVM exit!", not at maxCycles: the suite is over by
      // then, and running out the rest -- 22M cycles here after DoAll's 38M on
      // the baseline, 40M after 20M on the fallbacks -- made these CI's two
      // longest jobs, ~17.5 minutes of simulation each. maxCycles still bounds
      // a hang.
      var cycle = 0
      var done = false
      // A clock callback, not a waitSampling() loop: a thread switch per
      // cycle was two thirds of the run time (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          if (char == 10) {  // newline
            val line = lineBuffer.toString
            println(line)
            logLine(f"[$cycle%7d] $line")
            lineBuffer.clear()
            if (line.contains("JVM exit!")) done = true
          } else if (char >= 32 && char < 127) {
            lineBuffer.append(char.toChar)
          }
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '\n')
        }

        if (cycle > 0 && cycle % reportInterval == 0) {
          println(f"  [$cycle%7d cycles]")
        }
        cycle += 1
      }

      if (lineBuffer.nonEmpty) {
        println(lineBuffer.toString)
        logLine(f"[$cycle%7d] ${lineBuffer.toString}")
      }

      logLine("")
      logLine("=== Simulation Complete ===")
      logLine(s"UART Output:\n${uartOutput.toString}")
      log.close()

      println(s"\n=== Simulation Complete ($cycle cycles) ===")
      println(s"Full output:\n${uartOutput.toString}")
      println(s"Log: $logFilePath")

      // DoAll's verdict, by its own count (items 176, 177). This printed the
      // suite and exited 0 whatever it said.
      // SpOvWrap's overflow ends the program by design (items 185, 197).
      val verdict = if (appName == "SpOvWrap") SimVerdict.fatalStackOverflow _ else SimVerdict.doAll _
      verdict(uartOutput.toString) match {
        case Right(what) => println(s"PASS: $what")
        case Left(why) =>
          println(s"FAIL: $why")
          System.exit(1)
      }
    }
}
