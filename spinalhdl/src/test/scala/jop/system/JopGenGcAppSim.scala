// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import jop.config.{JopCoreConfig, MicrocodePaths, Presets}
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
  require(args.length >= 3, "usage: JopGenGcAppSim <appDir> <app> <verdict line> [maxCycles] [clk=<Hz>] [preset=<name>] [afterreset]")
  // `clk=<Hz>` sets the clock Sys counts microseconds from (default 100 MHz,
  // JopCoreConfig's); JopSim takes the same as -Dclkfreq. Status item 187: a
  // clock that is not a whole number of MHz is where the counter was wrong.
  val clkArg = args.find(_.startsWith("clk="))
  // `stackdump=FILE`: mirror the stack RAM from its write port and, at every
  // IO_GC_MUTATOR read (the collector, just before it scans its roots), append
  // the RAM from STACK_OFF up to the SP register -- what JopSim writes under
  // -Djopsim.stackdump, so the two can be diffed (status item 205).
  val dumpArg = args.find(_.startsWith("stackdump=")).map(_.substring(10))
  // `preset=<name>`: the image linked for that preset, and its first core's
  // devices, at its addresses and interrupt numbers (status item 220): an app
  // that uses a device. The memory stays JopSim's, as above.
  val presetArg = args.find(_.startsWith("preset=")).map(_.substring(7))
  // `afterreset`: the microcode's variables hold something, as they do when a running
  // board is reset -- that clears registers and no memory (status item 232).
  val afterReset = args.contains("afterreset")
  val pos = args.filterNot(a => a == "afterreset" || a.startsWith("clk=") || a.startsWith("stackdump=") || a.startsWith("preset="))
  val appDir = pos(0)
  val app = pos(1)
  val want = pos(2)
  val maxCycles = if (pos.length > 3) pos(3).toLong else 100000000L

  val jopFilePath = jop.utils.SimApp.jop(appDir, app, presetArg.getOrElse(jop.utils.SimApp.defaultPreset))
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  private val loadedRam = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  // Words 0 to 31 are the variables, the constants follow.
  val ramData = if (afterReset) loadedRam.zipWithIndex.map { case (w, i) => if (i < 32) BigInt(3) else w } else loadedRam

  val memSize = 1024 * 1024
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, memSize / 4)
  private val bareCfg = JopCoreConfig(memConfig = JopMemoryConfig(
    mainMemSize = memSize, hasCardTable = true, cardTableBudgetBytes = 16 * 1024))
  private val baseCfg = presetArg.map(Presets(_)).fold(bareCfg)(p =>
    bareCfg.copy(devices = p.system.coreConfigs.head.effectiveDevices, ioBases = p.ioAddressMap))
  val cfg = clkArg.fold(baseCfg)(a => baseCfg.copy(clkFreq = HertzNumber(BigDecimal(a.substring(4)))))
  println(s"clock ${cfg.clkFreq.toBigDecimal} Hz")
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
      val shadow = ramData.map(_.toLong & 0xffffffffL).toArray.padTo(1 << 16, 0L)
      val stk = dut.jopCore.pipeline.stack
      val mc = dut.jopCore.memCtrl.io
      var dumpN = 0
      // The stack RAM's write at an edge uses the values sampled before it:
      // the edge's own callback applies what the previous one latched.
      var wEn = false
      var wAddr = 0
      var wData = 0L
      def latchWrite(): Unit = {
        wEn = dumpArg.isDefined && stk.wrEnaDly.toBoolean
        wAddr = if (wEn) stk.wrAddrDly.toInt else 0
        wData = if (wEn) stk.mmux.toLong else 0L
      }
      latchWrite()
      // A callback per sampling edge, not a thread that waits for each one:
      // a SpinalSim thread switch per cycle was two thirds of the run time
      // (GenBarrierTest's 67.1M cycles: 626 s as a waitSampling loop, 199 s
      // as this, every output line and stackdump word the same).
      dut.clockDomain.onSamplings {
        if (cycle < maxCycles && !done) {
          cycle += 1
          if (wEn) shadow(wAddr) = wData
          dumpArg.foreach { f =>
            if (mc.ioRd.toBoolean && mc.ioAddr.toInt == 0xF3) {   // IO_GC_MUTATOR (-13)
              val top = dut.io.debugSp.toInt
              val sb = new StringBuilder(s"$dumpN sp=$top")
              for (k <- 64 to top) sb.append(' ').append(shadow(k).toInt)
              val w = new java.io.FileWriter(f, true); w.write(sb.append('\n').toString); w.close()
              dumpN += 1
            }
          }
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
          if (dumpArg.isDefined) latchWrite()
        }
      }
      waitUntil(cycle >= maxCycles || done)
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
