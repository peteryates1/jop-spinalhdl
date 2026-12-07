// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import jop.config.{JopCoreConfig, MicrocodePaths}
import jop.memory.JopMemoryConfig
import jop.utils.{JopFileLoader, JopSimDefaults}

/**
 * Any app, on one core WITH a card table, so GC.init picks the generational
 * collector -- and the RTL half of the JopSim differential (status item 189).
 *
 *   Test/runMain jop.system.JopGenGcAppSim Small GenBarrierTest "GENBARRIER OK"
 *
 * The geometry matches JopSim's defaults ON PURPOSE: 1 MB of main memory is
 * JopSim's MAX_MEM (256K words, which IO_MEM_SIZE answers on both), and a
 * 16 KB budget gives both 4-word cards. With those equal, every line the app
 * prints -- free memory included -- should be the same in both, and
 * `make -C java jopsim-differential` compares them.
 *
 * Ends at the verdict line, a line containing "FAIL", or "JVM exit!". PASS
 * needs "GC: generational" at boot and the verdict line. The UART lines are
 * written to build/sim-logs/<app>.rtl.txt for the comparison.
 */
object JopGenGcAppSim extends App {
  require(args.length >= 3, "usage: JopGenGcAppSim <appDir> <app> <verdict line> [maxCycles]")
  val appDir = args(0)
  val app = args(1)
  val want = args(2)
  val maxCycles = if (args.length > 3) args(3).toLong else 100000000L

  val jopFilePath = jop.utils.SimApp.jop(appDir, app)
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  val ramData = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)

  val memSize = 1024 * 1024
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, memSize / 4)
  val cfg = JopCoreConfig(memConfig = JopMemoryConfig(
    mainMemSize = memSize, hasCardTable = true, cardTableBudgetBytes = 16 * 1024))
  println(s"cardShift ${cfg.memConfig.cardShift}, ${cfg.memConfig.cardWords32} table words, " +
    s"IO_MEM_SIZE ${cfg.memConfig.usableMemWords(1)} words")

  val outPath = s"build/sim-logs/$app.rtl.txt"

  JopSimDefaults.config
    .compile(JopCoreTestHarness(romData, ramData, mainMemData, memSize, Some(cfg)))
    .doSim(seed = JopSimDefaults.seed()) { dut =>
      dut.clockDomain.forkStimulus(10)
      val lines = scala.collection.mutable.ArrayBuffer[String]()
      val cur = new StringBuilder
      var cycle = 0L
      var done = false
      while (cycle < maxCycles && !done) {
        dut.clockDomain.waitSampling()
        cycle += 1
        if (dut.io.uartTxValid.toBoolean) {
          val c = dut.io.uartTxData.toInt
          if (c == 10) {
            val line = cur.toString
            cur.clear()
            println(line)
            lines += line
            if (line == want || line.contains("FAIL") || line.contains("JVM exit!")) done = true
          } else if (c >= 32 && c < 127) {
            cur.append(c.toChar)
          }
        }
      }
      if (cur.nonEmpty) lines += cur.toString

      new java.io.File(outPath).getParentFile.mkdirs()
      val w = new java.io.PrintWriter(outPath)
      lines.foreach(w.println)
      w.close()

      println(s"\n=== Simulation Complete ($cycle cycles) ===  lines: $outPath")
      val gen = lines.exists(_.startsWith("GC: generational"))
      val got = lines.contains(want)
      if (gen && got) println(s"PASS: $app printed \"$want\" under the generational collector")
      else {
        println(s"FAIL: $app: generational=$gen, \"$want\"=$got after $cycle cycles")
        System.exit(1)
      }
    }
}
