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
 * DOES A MAJOR COLLECTION WAIT FOR THE WORLD TO STOP? -- status item 181.
 *
 * `IO_GC_HALT` is a request; `IO_GC_HALTED` (`othersHalted`) is the answer.
 * Until item 181 only `minorGc` waited for the answer. The major collector
 * (`gcLocked`, which `GC.gc()` reaches) and the incremental one asserted
 * the halt and went straight on to mark and move objects, while a lock owner
 * -- exempt from the halt so it can reach its monitorexit -- kept running.
 *
 * `SmpMajorStop` makes core 1 a lock owner nearly all the time, incrementing a
 * heap field, and core 0 runs `GC.gc()`. Two verdicts:
 *
 *   - THE PROTOCOL, in the RTL: between core 0's halt request rising and the
 *     acknowledgement, core 0 issues no memory WRITE. Waiting is reads only (a
 *     spin on an I/O register); every collector writes the heap or its own
 *     statics as soon as it starts.
 *   - THE CONSEQUENCE, in the app: no increment is lost.
 *
 * Usage: sbt "Test / runMain jop.system.JopSmpMajorStopSim [maxCycles]"
 */
object JopSmpMajorStopSim extends App {
  val memSize = 64 * 1024
  val jopFilePath = SimApp.jop("Small", "SmpMajorStop")
  require(new java.io.File(jopFilePath).exists,
    s"$jopFilePath is missing -- build it with: make -C java/apps/Small APP_NAME=SmpMajorStop")
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  val ramData = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, memSize / 4)
  val maxCycles = if (args.nonEmpty) args(0).toInt else 40000000

  JopSimDefaults.config
    .compile {
      val dut = JopSmpTestHarness(2, romData, ramData, mainMemData, memSize = memSize)
      val c0 = dut.cluster.cores(0)
      c0.sys.gcHaltReg.simPublic()
      c0.sys.io.syncIn.othersHalted.simPublic()
      c0.memCtrl.io.bmb.cmd.valid.simPublic()
      c0.memCtrl.io.bmb.cmd.ready.simPublic()
      c0.memCtrl.io.bmb.cmd.opcode.simPublic()
      dut.cluster.cores(1).sys.io.halted.simPublic()
      dut
    }
    .doSim { dut =>
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)
      val c0 = dut.cluster.cores(0)
      val c1 = dut.cluster.cores(1)
      val uart = new StringBuilder
      var windows, earlyWindows = 0
      var earlyWrites, exemptBeforeAck = 0L
      var inStw, acked = false
      var start, cycle = 0
      var wEarly = 0L
      var done = false
      // A clock callback, not a waitSampling() loop (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        cycle += 1
        if (dut.io.uartTxValid.toBoolean) {
          val ch = dut.io.uartTxData.toInt
          val c = if (ch >= 32 && ch < 127) ch.toChar else if (ch == 10) '\n' else '.'
          uart.append(c); print(c)
          if (c == '\n' && uart.indexOf("SMPMAJORSTOP ") >= 0) done = true
        }
        val gh = c0.sys.gcHaltReg.toBoolean
        if (gh && !inStw) { inStw = true; acked = false; windows += 1; start = cycle; wEarly = 0 }
        if (inStw) {
          if (c0.sys.io.syncIn.othersHalted.toBoolean) acked = true
          if (!acked) {
            if (!c1.sys.io.halted.toBoolean) exemptBeforeAck += 1
            val cmd = c0.memCtrl.io.bmb.cmd
            // Bmb.Cmd.Opcode.WRITE = 1
            if (cmd.valid.toBoolean && cmd.ready.toBoolean && cmd.opcode.toInt == 1) { earlyWrites += 1; wEarly += 1 }
          }
          if (!gh) {
            inStw = false
            if (wEarly > 0) earlyWindows += 1
            if (windows <= 40)
              println(f"\n[STW $windows%2d] at $start%,d: ${cycle - start}%,d cycles, " +
                      f"${if (acked) "acknowledged" else "NEVER acknowledged"}, $wEarly%,d collector writes before the ack")
          }
        }
      }
      val out = uart.toString
      println(f"\n=== $cycle%,d cycles, $windows stop-the-worlds ===")
      println(f"PROBE: collector memory writes before the acknowledgement: $earlyWrites%,d, in $earlyWindows of $windows windows")
      println(f"PROBE: core 1 exempt (lock owner) before the acknowledgement: $exemptBeforeAck%,d cycles")
      def fail(why: String): Unit = { println(s"FAIL: $why"); System.exit(1) }
      if (!out.contains("SMPMAJORSTOP ")) fail(s"no verdict line in $cycle cycles")
      if (windows == 0) fail("no stop-the-world happened, so nothing was tested")
      if (exemptBeforeAck == 0) fail("core 1 was never a lock owner during a halt, so the exemption was not exercised")
      if (earlyWrites > 0)
        fail(f"the collector wrote memory $earlyWrites%,d times before the world stopped, in $earlyWindows of $windows collections")
      if (!out.contains("SMPMAJORSTOP OK")) fail("the app did not print SMPMAJORSTOP OK")
      println(s"PASS: $windows stop-the-worlds, the collector wrote nothing before each acknowledgement")
    }
}
