// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import jop.utils.{JopFileLoader, JopSimDefaults}
import jop.config.MicrocodePaths
import spinal.lib.memory.sdram.sdr.sim.SdramModel

/**
 * What a method call and its return cost, cycle-accurately, on the RTL
 * (status item 179). Runs java/apps/Small's CallCost, which measures each
 * kind of call against a loop without it and splits the difference with the
 * hardware stall counters, and prints its `CC` lines.
 *
 *   sbt "Test/runMain jop.system.CallCostSim bram"
 *   sbt "Test/runMain jop.system.CallCostSim sdr"
 *
 * `bram`: main memory in block RAM, a read answered the next cycle -- the
 * microcode's floor. `sdr`: a W9825G6JH6 SDR SDRAM model behind the real
 * controller at 100 MHz (the Wukong SDR's clock), where a read is a row
 * activate and a CAS. Both with the default core (8 KB / 64-block method
 * cache) and IO_PERFCNT on. The image is the ep4cgx150Serial build:
 *
 *   make -C java/apps/Small APP_NAME=CallCost APP_PKG=test JOP_PRESET=ep4cgx150Serial
 */
object CallCostSim extends App {
  val backend = args.headOption.getOrElse("bram")
  require(Seq("bram", "sdr").contains(backend), s"backend must be bram or sdr, got $backend")

  val jopFilePath = jop.utils.SimApp.jop("Small", "CallCost")
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  val ramData = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  val MAX_CYCLES = 30000000L

  /** Drive the UART until CALLCOST DONE; print the CC lines. */
  def run(clockDomain: ClockDomain, txValid: => Boolean, txData: => Int): Unit = {
    var line = new StringBuilder
    var cycle = 0L
    var done = false
    val out = scala.collection.mutable.ArrayBuffer[String]()
    while (cycle < MAX_CYCLES && !done) {
      clockDomain.waitSampling()
      cycle += 1
      if (txValid) {
        val c = txData
        if (c == 10) {
          val l = line.toString
          if (l.startsWith("CC") || l.startsWith("CallCost")) { println(l); out += l }
          if (l.contains("CALLCOST DONE")) done = true
          if (l.contains("FAIL") || l.contains("xception")) { println(l); done = true }
          line = new StringBuilder
        } else if (c >= 32 && c < 127) line.append(c.toChar)
      }
    }
    if (out.exists(_.contains("CALLCOST DONE")) || done && out.nonEmpty)
      println(s"PASS: CallCost ($backend) in $cycle cycles")
    else { println(s"FAIL: CallCost ($backend) did not finish in $cycle cycles"); sys.exit(1) }
  }

  backend match {
    case "bram" =>
      val bramSize = 2 * 1024 * 1024
      val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, bramSize / 4)
      JopSimDefaults.config
        .workspaceName("callcost_bram")
        .compile(JopCoreLargeBramHarness(romData, ramData, mainMemData, bramSize,
          perfCounters = true, clkMhz = 100, jpcWidth = 13, blockBits = 6))
        .doSim("callcost_bram", 42) { dut =>
          dut.clockDomain.forkStimulus(10)
          dut.clockDomain.waitSampling(5)
          run(dut.clockDomain, dut.io.uartTxValid.toBoolean, dut.io.uartTxData.toInt)
        }
    case "sdr" =>
      val CLK_HZ = 100000000L
      val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 1024 * 1024 / 4)
      JopSimDefaults.config
        .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz)))
        .workspaceName("callcost_sdr")
        .compile(DoAppSdrHarness(romData, ramData, CLK_HZ, perfCounters = true))
        .doSim("callcost_sdr", 42) { dut =>
          dut.clockDomain.forkStimulus(period = 10000)
          val sdramModel = SdramModel(io = dut.io.sdram, layout = dut.layout, clockDomain = dut.clockDomain)
          for (wordIdx <- mainMemData.indices) {
            val word = mainMemData(wordIdx).toLong & 0xFFFFFFFFL
            for (b <- 0 until 4) sdramModel.write(wordIdx * 4 + b, ((word >> (8 * b)) & 0xFF).toByte)
          }
          dut.clockDomain.waitSampling(5)
          run(dut.clockDomain, dut.io.uartTxValid.toBoolean, dut.io.uartTxData.toInt)
        }
  }
}
