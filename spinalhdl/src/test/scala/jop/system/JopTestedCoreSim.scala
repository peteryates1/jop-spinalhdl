// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import java.io.PrintWriter

import jop.config._
import jop.memory.JopMemoryConfig
import jop.pipeline.JumpTableInitData
import jop.sim.{SimLoop, SimVerdict}
import jop.utils.{JopFileLoader, JopSimDefaults, SimApp}
import spinal.core.sim._

/**
 * DoAll, the JVM test suite, on one of the tested cores (tested.toml; status item
 * 220, step 3.9), on the RTL, with the image linked for that core's preset:
 *
 *   .github/scripts/run-tested-core.sh div
 *
 * The core is the preset's as built, but for what tested.toml leaves to a board:
 * its memory is 1 MB of block RAM, it is alone, its one device is the UART, and it
 * boots the simulation's microcode. Exits 0 only if DoAll says every test passed.
 */
object JopTestedCoreSim extends App {
  private val core = TestedCores.named(args.headOption.getOrElse(sys.error("usage: JopTestedCoreSim <core of tested.toml>")))
  private val memSize = 1024 * 1024
  private val built = core.config
  private val plain = JopMemoryConfig()
  val config: JopCoreConfig = built.copy(
    memConfig = built.memConfig.copy(
      mainMemSize = memSize, addressWidth = plain.addressWidth, burstLen = 0, hasBackendFill = false,
      registerCmdReady = false, cardTableBudgetBytes = if (built.memConfig.hasCardTable) 16 * 1024 else 0),
    memoryStyle = Some(MemoryStyle.Generic), supersetJumpTable = JumpTableInitData.simulation,
    cpuId = 0, cpuCnt = 1, useCmpSync = false,
    devices = built.effectiveDevices.filter(_._2.deviceType == DeviceType.Uart),
    ioBases = built.ioBases.filter { case (n, _) => built.effectiveDevices(n).deviceType == DeviceType.Uart })
  require(TestedCores.optionsOf(config) == core.options, s"${core.name}: the simulation would run another core")

  println(s"Core ${core.name}: ${core.what} (${core.preset})")
  private val rom = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  private val ram = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  private val image = JopFileLoader.jopFileToMemoryInit(SimApp.jop("JvmTests", "DoAll", core.preset), memSize / 4)

  JopSimDefaults.config
    .compile(JopCoreTestHarness(rom, ram, image, memSize, Some(config)))
    .doSim(seed = JopSimDefaults.seed()) { dut =>
      val logFile = new java.io.File(s"build/sim-logs/tested-core-${core.name}.log")
      logFile.getParentFile.mkdirs()
      val log = new PrintWriter(logFile)
      val all, line = new StringBuilder
      var cycle = 0L
      var done = false
      dut.clockDomain.forkStimulus(10)
      SimLoop.whileSampling(dut.clockDomain)(cycle < 100000000L && !done) {
        if (dut.io.uartTxValid.toBoolean) {
          val c = dut.io.uartTxData.toInt
          if (c == 10) {
            println(line); log.println(f"[$cycle%9d] $line"); log.flush()
            done = line.toString.contains("JVM exit!")
            line.clear()
          } else if (c >= 32 && c < 127) line.append(c.toChar)
          all.append(if (c >= 32 && c < 127) c.toChar else '\n')
        }
        cycle += 1
      }
      log.close()
      println(s"$cycle cycles")
      SimVerdict.doAll(all.toString) match {
        case Right(what) => println(s"PASS: core ${core.name}: $what")
        case Left(why) => println(s"FAIL: core ${core.name}: $why"); System.exit(1)
      }
    }
}
