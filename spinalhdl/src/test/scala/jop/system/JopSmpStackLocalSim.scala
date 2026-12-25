// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.config._
import jop.generate.BuildLayout
import jop.memory.SdramDeviceInfo
import jop.utils.{JopFileLoader, JopSimDefaults}
import spinal.core._
import spinal.core.sim._
import spinal.lib.memory.sdram.sdr.sim.SdramModel

/**
 * WHERE DOES CORE 1'S LOCAL GO WRONG? -- status item 193.
 *
 * `SmpStackLoop`'s inner loop on core 1 is `s += i; i++`, in locals s and i at
 * adjacent stack addresses. Every write core 1 makes to its stack is snooped
 * (`scDebugPipeWr*`) into a shadow, and the probe learns which address is `s`:
 * the one whose writes keep equalling shadow(X) + shadow(X+1). From then on
 * every write to s must be 0 or shadow(s) + shadow(i), and every write to i
 * must be 0 or shadow(i) + 1. The first that is not is reported with the cycle,
 * and the stop-the-world and stack-cache events around it.
 *
 * It also checks that s and i are written alternately (an iteration half
 * done), logs core 1's memory writes, and with a third argument traces core
 * 1's pipeline cycle by cycle in the given windows.
 *
 * HOW ITEM 193 WAS FOUND WITH IT. Two failing images, one fault each, both a
 * register that kept updating while a GC flush froze the instruction that
 * needed it: `jmp_addr` (a goto released 11,549 bytes away; core 1 re-entered
 * main) and `vpadd` (an `iload 4` read local 184 in place of 92). The locals
 * themselves were never corrupted -- the first run's 0 violations said so.
 *
 * Usage: sbt "Test / runMain jop.system.JopSmpStackLocalSim [maxCycles] [app.jop] [start:len,start:len]"
 *   -Dprobe.core0=true also logs core 0 touching the words core 1 wrote.
 */
object JopSmpStackLocalSim extends App {
  val cpuCnt = 2
  val presetName = "wukongSdrSmpSim"
  val config = jop.config.Presets("wukongSdrSmpSim", s"cores=${cpuCnt}")
  val jsys = config.system
  val builtCfg = config.builtCoreConfig(jsys, jsys.coreConfig)
  val appDir = BuildLayout.default.javaDir(presetName, Seq(cpuCnt.toString))
  val maxCycles = if (args.nonEmpty) args(0).toInt else 100000000
  val jopFilePath = if (args.length > 1) args(1) else s"$appDir/apps/Small/SmpStackLoop.jop"
  val romData = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)
  val ramData = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)
  val imageWords = JopFileLoader.loadJopFile(jopFilePath).words.length
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, imageWords)
  /** Trace windows "start:len,start:len" (cycles). */
  /** Log core 0 touching the words core 1 wrote (noisy): -Dprobe.core0=true. */
  val logCore0 = sys.props.get("probe.core0").contains("true")
  val traceWins: Seq[(Int, Int)] = if (args.length > 2) args(2).split(",").toSeq.map { w =>
    val Array(a, b) = w.split(":"); (a.toInt, b.toInt) } else Seq()

  JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(jsys.clkFreq)))
    .compile {
      val dut = JopSmpSdramTestHarness(cpuCnt, romData, ramData, mainMemData, coreCfg = Some(builtCfg))
      StackLoopProbe.expose(dut.cluster)
      val c1 = dut.cluster.cores(1)
      c1.io.scDebugPipeWrAddr.get.simPublic()
      c1.io.scDebugPipeWrData.get.simPublic()
      c1.io.scDebugPipeWrEn.get.simPublic()
      c1.io.scDebugRotState.get.simPublic()
      c1.io.scDebugBankDirty.get.simPublic()
      c1.io.scDebugBankResident.get.simPublic()
      c1.io.scDebugBankBase.get.simPublic()
      c1.io.scDebugActiveBankIdx.get.simPublic()
      c1.io.debugVp.simPublic()
      c1.io.debugSp.simPublic()
      c1.io.pc.simPublic()
      c1.io.jpc.simPublic()
      c1.io.debugInstr.simPublic()
      c1.io.debugBcopd.simPublic()
      c1.pipeline.stack.rotBusy.simPublic()
      c1.memCtrl.io.bmb.rsp.valid.simPublic()
      c1.memCtrl.io.bmb.rsp.data.simPublic()
      for (c <- Seq(dut.cluster.cores(0), c1)) {
        val cmd = c.memCtrl.io.bmb.cmd
        cmd.valid.simPublic(); cmd.ready.simPublic(); cmd.opcode.simPublic()
        cmd.address.simPublic(); cmd.data.simPublic()
      }
      dut
    }
    .doSim { dut =>
      dut.clockDomain.forkStimulus(10)
      val sdram = SdramModel(io = dut.io.sdram,
        layout = SdramDeviceInfo.layoutFor(dut.md), clockDomain = dut.clockDomain)
      for (i <- mainMemData.indices) {
        val w = mainMemData(i).toLong & 0xFFFFFFFFL
        for (b <- 0 until 4) sdram.write(i * 4 + b, ((w >> (8 * b)) & 0xFF).toByte)
      }
      dut.clockDomain.waitSampling(5)

      val c0 = dut.cluster.cores(0)
      val c1 = dut.cluster.cores(1)
      val shadow = scala.collection.mutable.HashMap[Int, Long]()
      val hits = scala.collection.mutable.HashMap[Int, Int]()
      var sAddr = -1
      val uart = new StringBuilder
      // Ring of recent events, printed at the first violation.
      val ring = new Array[String](400)
      var ringN = 0
      def ev(s: String): Unit = { ring(ringN % ring.length) = s; ringN += 1 }
      var lastRot = 0
      var lastGh, lastAck, lastHalted = false
      var lastDirty = 0
      var violations = 0
      var sWrites = 0L
      var passEnds = 0
      var lastLocal = -1
      var altBad = 0
      var tJpc, tPc = -1
      val c1Addrs = scala.collection.mutable.HashSet[Long]()
      var c1Writes, c0Touch = 0
      var cycle = 0
      var done = false
      while (cycle < maxCycles && !done) {
        cycle += 1
        dut.clockDomain.waitSampling()
        if (dut.io.uartTxValid.toBoolean) {
          val ch = dut.io.uartTxData.toInt
          val c = if (ch >= 32 && ch < 127) ch.toChar else if (ch == 10) '\n' else '.'
          uart.append(c); print(c)
          if (c == '\n' && uart.indexOf("SMPSTACKLOOP ") >= 0) done = true
        }
        val gh = c0.sys.gcHaltReg.toBoolean
        val ack = c0.sys.io.syncIn.othersHalted.toBoolean
        val halted = c1.sys.io.halted.toBoolean
        val rot = c1.io.scDebugRotState.get.toInt
        val dirty = c1.io.scDebugBankDirty.get.toInt
        if (gh != lastGh) { ev(f"$cycle%,d gcHalt=$gh"); println(f"\n[gcHalt=$gh] cycle $cycle%,d c1 vp=${c1.io.debugVp.toInt} sp=${c1.io.debugSp.toInt}") }
        if (ack != lastAck) ev(f"$cycle%,d ack=$ack")
        if (halted != lastHalted) ev(f"$cycle%,d c1.halted=$halted pc=${c1.io.pc.toInt}%x")
        if (rot != lastRot) {
          val bases = c1.io.scDebugBankBase.get.map(_.toInt).mkString(",")
          ev(f"$cycle%,d c1.rot $lastRot->$rot dirty=$dirty%03d bases=$bases act=${c1.io.scDebugActiveBankIdx.get.toInt} " +
             f"res=${c1.io.scDebugBankResident.get.toInt}%03d vp=${c1.io.debugVp.toInt} sp=${c1.io.debugSp.toInt}")
        }
        if (dirty != lastDirty) ev(f"$cycle%,d c1.dirty ${lastDirty}%3s->$dirty%3s")
        lastGh = gh; lastAck = ack; lastHalted = halted; lastRot = rot; lastDirty = dirty

        for ((c, k) <- Seq((c0, 0), (c1, 1))) {
          val cmd = c.memCtrl.io.bmb.cmd
          if (cmd.valid.toBoolean && cmd.ready.toBoolean) {
            val wr = cmd.opcode.toInt == 1
            val ad = cmd.address.toLong
            val d = cmd.data.toLong & 0xFFFFFFFFL
            if (wr && d == 200002276L) println(f"\n[MEM] cycle $cycle%,d core $k WRITES 200002276 to $ad%x")
            if (k == 1 && wr) {
              c1Addrs += ad
              c1Writes += 1
              if (c1Writes <= 80) println(f"\n[MEM] cycle $cycle%,d core 1 write $ad%x = $d")
            }
            if (k == 0 && logCore0 && c1Addrs.contains(ad)) {
              c0Touch += 1
              if (c0Touch <= 200) println(f"\n[MEM] cycle $cycle%,d core 0 ${if (wr) "write" else "read"} $ad%x${if (wr) f" = $d" else ""}")
            }
          }
        }
        if (traceWins.exists { case (a, l) => cycle >= a && cycle < a + l }) {
          val pc = c1.io.pc.toInt
          val jpc = c1.io.jpc.toInt
          if (true)
            println(f"[T] $cycle%,d pc=$pc%03x jpc=$jpc%4d instr=${c1.io.debugInstr.toInt}%03x opd=${c1.io.debugBcopd.toInt}%04x vp=${c1.io.debugVp.toInt} sp=${c1.io.debugSp.toInt} halted=${c1.sys.io.halted.toBoolean} frozen=${c1.pipeline.fetch.io.frozen.toBoolean} rot=${c1.io.scDebugRotState.get.toInt} A=${c1.pipeline.stack.a.toLong}%x B=${c1.pipeline.stack.b.toLong}%x rotBusy=${c1.pipeline.stack.rotBusy.toBoolean} dly=${c1.pipeline.stack.rotBusyDly.toBoolean} wrEnaDly=${c1.pipeline.stack.wrEnaDly.toBoolean} ramDout=${c1.pipeline.stack.ramDout.toLong}%x rdAddrReg=${c1.pipeline.stack.ramRdaddrReg.toInt}")
          if (c1.io.scDebugPipeWrEn.get.toBoolean) println(f"[T] $cycle%,d   c1 stack WR ${c1.io.scDebugPipeWrAddr.get.toInt} = ${c1.io.scDebugPipeWrData.get.toLong}%x")
          tJpc = jpc; tPc = pc
          val cmd = c1.memCtrl.io.bmb.cmd
          if (cmd.valid.toBoolean && cmd.ready.toBoolean)
            println(f"[T] $cycle%,d   c1 mem ${if (cmd.opcode.toInt == 1) "WR" else "RD"} ${cmd.address.toLong}%x${if (cmd.opcode.toInt == 1) f" = ${cmd.data.toLong}%x" else ""}")
          if (c1.memCtrl.io.bmb.rsp.valid.toBoolean)
            println(f"[T] $cycle%,d   c1 rsp ${c1.memCtrl.io.bmb.rsp.data.toLong}%x")
        }
        if (c1.io.scDebugPipeWrEn.get.toBoolean) {
          val a = c1.io.scDebugPipeWrAddr.get.toInt
          val v = c1.io.scDebugPipeWrData.get.toLong & 0xFFFFFFFFL
          if (sAddr < 0) {
            (shadow.get(a), shadow.get(a + 1)) match {
              case (Some(s), Some(i)) if v != 0 && v == ((s + i) & 0xFFFFFFFFL) =>
                val n = hits.getOrElse(a, 0) + 1
                hits(a) = n
                if (n >= 20) { sAddr = a; println(f"\n[probe] s at stack address $a (vp ${c1.io.debugVp.toInt}), cycle $cycle%,d") }
              case _ =>
            }
          } else if (a == sAddr || a == sAddr + 1) {
            val want = if (a == sAddr) (shadow(sAddr) + shadow(sAddr + 1)) & 0xFFFFFFFFL
                       else (shadow(sAddr + 1) + 1) & 0xFFFFFFFFL
            if (a == sAddr) sWrites += 1
            // ALTERNATION: s += i, then i++. Two writes to one of them in a row,
            // with no zeroing (pass start), is an iteration half-executed.
            if (v != 0) {
              if (a == lastLocal) {
                altBad += 1
                if (altBad <= 3) {
                  println(f"\n[ALTERNATION $altBad] cycle $cycle%,d: ${if (a == sAddr) "s" else "i"} written twice in a row ($v); s=${shadow(sAddr)} i=${shadow(sAddr + 1)}")
                  val from = math.max(0, ringN - ring.length)
                  (from until ringN).map(k => ring(k % ring.length)).takeRight(30).foreach(e => println("    " + e))
                }
              }
              lastLocal = a
            } else lastLocal = -1
            if (a == sAddr && v == 0) {
              passEnds += 1
              if (passEnds <= 12) println(f"\n[pass end $passEnds] cycle $cycle%,d: s was ${shadow(sAddr)} (want 199990000) i was ${shadow(sAddr + 1)} vp=${c1.io.debugVp.toInt}")
            }
            if (v != 0 && v != want) {
              violations += 1
              if (violations <= 3) {
                val name = if (a == sAddr) "s" else "i"
                println(f"\n[VIOLATION $violations] cycle $cycle%,d: $name (addr $a) written $v, want $want " +
                        f"(s=${shadow(sAddr)} i=${shadow(sAddr + 1)}) vp=${c1.io.debugVp.toInt} sp=${c1.io.debugSp.toInt}")
                val from = math.max(0, ringN - ring.length)
                val recent = (from until ringN).map(k => ring(k % ring.length))
                println("  recent events:")
                recent.takeRight(60).foreach(e => println("    " + e))
              }
            }
          }
          shadow(a) = v
        }
      }
      println(f"\n=== $cycle%,d cycles; s at $sAddr, $sWrites%,d writes to s checked, $violations violations, $altBad alternation breaks ===")
      val from = math.max(0, ringN - ring.length)
      if (violations == 0) {
        println("last events:")
        (from until ringN).map(k => ring(k % ring.length)).takeRight(40).foreach(e => println("    " + e))
      }
    }
}
