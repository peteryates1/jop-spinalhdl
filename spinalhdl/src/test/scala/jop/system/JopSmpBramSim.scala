// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system
import jop.config._

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.utils.{JopFileLoader, TestHistory, JopSimDefaults}
import jop.sim.SimLoop
import jop.memory.JopMemoryConfig
import java.io.PrintWriter

/**
 * SMP Test Harness: N JOP cores sharing BmbOnChipRam via BmbArbiter.
 *
 * Each core has internal Sys (with unique cpuId). Only core 0 has Uart.
 * CmpSync provides global lock synchronization.
 *
 * Uses BRAM (zero-latency) to keep simulation fast while testing multicore logic.
 */
case class JopSmpTestHarness(
  cpuCnt: Int,
  romInit: Seq[BigInt],
  ramInit: Seq[BigInt],
  mainMemInit: Seq[BigInt],
  memSize: Int = 128 * 1024,
  /** Cores built without the O$ and A$ -- the "little" cores of a big/little
    * cluster (status item 204). */
  littleCores: Set[Int] = Set.empty
) extends Component {
  require(cpuCnt >= 1)

  // ONE config, used for both the cluster and the io widths below.
  //
  // hasCardTable matters, and its absence made this harness incomparable with
  // JopIhluTestHarness: without it IO_CARD_SHIFT reads 0, GC.init falls back to
  // the classic collector, and the sim reports "no card table - generational
  // disabled" having exercised nothing generational. The two harnesses were
  // then being compared across DIFFERENT GC modes, and a core-1 no-start here
  // was wrongly read as a locking difference — both use Ihlu
  // (useCmpSync defaults to false and neither overrides it).
  val harnessCfg = JopCoreConfig(
    memConfig = JopMemoryConfig(mainMemSize = memSize,
      hasCardTable = true, cardTableBudgetBytes = 16 * 1024),
    useCmpSync = false
  )

  val io = new Bundle {
    // Per-core pipeline outputs
    // Widths come from the CONFIG, not literals: pcWidth moved 11 -> 12 (4K
    // microcode ROM) and this harness kept an 11-bit literal, so it failed
    // elaboration with WIDTH MISMATCH and nobody noticed — `compile` does not
    // elaborate, and this sim is not in CI.
    val pc  = out Vec(UInt(harnessCfg.pcWidth bits), cpuCnt)
    val jpc = out Vec(UInt((harnessCfg.jpcWidth + 1) bits), cpuCnt)

    // Per-core stack outputs
    val aout = out Vec(Bits(32 bits), cpuCnt)
    val bout = out Vec(Bits(32 bits), cpuCnt)

    // Per-core memory busy
    val memBusy = out Vec(Bool(), cpuCnt)

    // Per-core halted status (from CmpSync via internal Sys)
    val halted = out Vec(Bool(), cpuCnt)

    // UART output (from core 0 debug snoop)
    val uartTxData  = out Bits(8 bits)
    val uartTxValid = out Bool()

    // Per-core watchdog output
    val wd = out Vec(Bits(32 bits), cpuCnt)

    // Exception debug (core 0)
    val excFired = out Bool()
    val excType  = out Bits(8 bits)
  }

  // Extract JBC init from main memory (same as JopCoreTestHarness)
  val mpAddr = if (mainMemInit.length > 1) mainMemInit(1).toInt else 0
  val bootMethodStructAddr = if (mainMemInit.length > mpAddr) mainMemInit(mpAddr).toInt else 0
  val bootMethodStartLen = if (mainMemInit.length > bootMethodStructAddr) mainMemInit(bootMethodStructAddr).toLong else 0
  val bootCodeStart = (bootMethodStartLen >> 10).toInt
  val bytecodeStartWord = if (bootCodeStart > 0) bootCodeStart else 35
  val bytecodeWords = mainMemInit.slice(bytecodeStartWord, bytecodeStartWord + 512)
  val jbcInit = bytecodeWords.flatMap { word =>
    val w = word.toLong & 0xFFFFFFFFL
    Seq(BigInt((w >> 24) & 0xFF), BigInt((w >> 16) & 0xFF),
        BigInt((w >> 8) & 0xFF), BigInt((w >> 0) & 0xFF))
  }.padTo(harnessCfg.jbcDepth, BigInt(0))

  // ====================================================================
  // JOP Cluster: N cores with arbiter + CmpSync
  // ====================================================================

  val cluster = JopCluster(
    cpuCnt = cpuCnt,
    baseConfig = harnessCfg,
    romInit = Some(romInit),
    ramInit = Some(ramInit),
    jbcInit = Some(jbcInit),
    perCoreConfigs = if (littleCores.isEmpty) None else Some((0 until cpuCnt).map(i =>
      if (littleCores(i)) harnessCfg.copy(memConfig = harnessCfg.memConfig.withoutCaches)
      else harnessCfg))
  )

  // Expose CmpSync internals for simulation debugging
  cluster.cmpSync.foreach { sync =>
    sync.state.simPublic()
    sync.lockedId.simPublic()
  }

  // Expose core 0's signal register for SMP boot debugging
  cluster.cores(0).sys.signalReg.simPublic()

  // Expose I/O write signals from core 0 memory controller for debugging
  cluster.cores(0).memCtrl.io.ioWr.simPublic()
  cluster.cores(0).memCtrl.io.ioAddr.simPublic()
  cluster.cores(0).memCtrl.io.ioWrData.simPublic()
  cluster.cores(0).ioWrCounter.simPublic()

  // Expose memory controller internal state for putfield debugging
  cluster.cores(0).memCtrl.handleIsWrite.simPublic()
  cluster.cores(0).memCtrl.handleDataPtr.simPublic()
  cluster.cores(0).memCtrl.handleIndex.simPublic()
  cluster.cores(0).memCtrl.addrReg.simPublic()
  cluster.cores(0).memCtrl.state.simPublic()
  cluster.cores(0).memCtrl.io.bcopd.simPublic()
  cluster.cores(0).memCtrl.io.memIn.putfield.simPublic()
  cluster.cores(0).memCtrl.io.memIn.getfield.simPublic()

  // No UART RX in simulation
  if (cluster.devicePins.contains("uart")) cluster.devicePin[Bool]("uart", "rxd") := True

  // ====================================================================
  // Shared Block RAM
  // ====================================================================

  val memWords = (memSize / 4)
  val ram = BmbOnChipRam(
    p = cluster.bmbParameter,
    size = memSize,
    hexInit = null
  )

  val initData = mainMemInit.take(memWords).padTo(memWords, BigInt(0))
  ram.ram.init(initData.map(v => B(v, 32 bits)))

  ram.io.bus << cluster.io.bmb

  // ====================================================================
  // Per-core Debug Output Wiring
  // ====================================================================

  for (i <- 0 until cpuCnt) {
    io.pc(i)      := cluster.io.pc(i)
    io.jpc(i)     := cluster.io.jpc(i)
    io.aout(i)    := cluster.io.aout(i)
    io.bout(i)    := cluster.io.bout(i)
    io.memBusy(i) := cluster.io.memBusy(i)
    io.wd(i)      := cluster.io.wd(i)
    io.halted(i)  := cluster.io.halted(i)
  }

  // UART output (core 0 debug snoop)
  io.uartTxData  := cluster.io.uartTxData
  io.uartTxValid := cluster.io.uartTxValid

  // Exception debug (core 0)
  io.excFired := cluster.io.debugExc
  io.excType  := 0  // Exception type not easily snooped with internal I/O
}

/**
 * SMP BRAM simulation: 2 cores running Small GC app.
 * Verifies both cores boot, print output, and GC works.
 */
object JopSmpBramSim extends App {
  val cpuCnt = 2

  // GcStressTest, not HelloWorld. This sim checks for "GC test start", which
  // only GcStressTest prints -- so it loaded a program that could never satisfy
  // its own assertion and failed every run with
  //   FAIL: Did not see 'GC test start'
  // after ~23 minutes of correct 2-core execution. The README calls this step
  // the "SMP GC simulation (garbage collection stress test)", which is what it
  // was always meant to run. Status item 97.
  val jopFilePath = jop.utils.SimApp.jop("Small", "GcStressTest")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam
  val logFilePath = "build/sim-logs/smp_bram_simulation.log"

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 128 * 1024 / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (${mainMemData.count(_ != BigInt(0))} non-zero)")
  println(s"CPU count: $cpuCnt")
  println(s"Log file: $logFilePath")

  val run = TestHistory.startRun("JopSmpBramSim", "sim-verilator", jopFilePath, romFilePath, ramFilePath)

  // HEAP SIZE IS THE RUNTIME OF THIS TEST. The assertion is "a GC happens with
  // N cores running", and it is reached the moment the heap first exhausts --
  // so the runtime is time spent FILLING memory, not time spent testing:
  //
  //     heap    free at R0   rounds to GC   cycles   wall
  //     128 KB      35392            464     58.0M   48m 23s
  //      64 KB       5776             16      2.7M       52s
  //
  // Same assertion, same pass criterion, 56x the wall clock.
  //
  // Note free fell 6.1x for a 2x smaller memory: free is `memSize - image`, a
  // difference of two similar quantities, so it AMPLIFIES any change in image
  // size. That is why removing ~190 lines of dead code from Startup (item 137)
  // pushed this test 28 rounds further out and made the nightly job exceed its
  // 90-minute wall three nights running -- a cleanup punished with a red build.
  //
  // 64 KB is the default: a fast, deterministic nightly signal. 128 KB stays
  // available as the deliberate soak that 464 rounds of sustained two-core
  // allocation actually is:
  //
  //     JOP_SMP_GC_HEAP=131072 sbt "Test/runMain jop.system.JopSmpBramSim"
  //
  // See item 147.
  val heapBytes = sys.env.get("JOP_SMP_GC_HEAP").map(Integer.decode(_).toInt)
                    .getOrElse(64 * 1024)

  // THE SAME HEAP WHATEVER THE PROGRAM'S SIZE. The heap was what the image leaves of the
  // memory, so each change of the image moved the first collection: item 137's cleanup
  // by 28 rounds, and item 224's, which halved the image, past the budget. The program
  // learns where its heap may start from the image's first word, its length; so on the
  // default memory that word says 12,984, which leaves what this test was tuned to.
  val image = {
    val length = mainMemData.head.toInt
    val start = if (heapBytes == 64 * 1024) 12984 else length
    require(length <= start, s"the image is $length words, and the heap is to start at $start: raise it")
    mainMemData.updated(0, BigInt(start))
  }

  // A BUDGET, NOT A CEILING. This was a flat 100M cycles -- 37x more than the
  // default heap needs -- so a test that drifted slower did not fail, it ran
  // until CI's wall killed the job and the only log line was "The operation was
  // canceled". Sized to the heap, drift now fails fast and says what happened.
  val maxCycles = sys.env.get("JOP_SMP_GC_MAX_CYCLES").map(Integer.decode(_).toInt)
                    .getOrElse(if (heapBytes <= 64 * 1024) 10000000 else 100000000)

  println(s"GC test heap: ${heapBytes / 1024}KB, budget: $maxCycles cycles" +
          (if (heapBytes > 64 * 1024) "  (SOAK)" else ""))

  JopSimDefaults.config
    .compile(JopSmpTestHarness(cpuCnt, romData, ramData, image, memSize = heapBytes))
    .doSim { dut =>
      val log = { new java.io.File(logFilePath).getParentFile.mkdirs(); new PrintWriter(logFilePath) }
      var uartOutput = new StringBuilder

      def logLine(msg: String): Unit = {
        log.println(msg)
        log.flush()
      }

      logLine(s"=== JOP SMP BRAM Simulation ($cpuCnt cores) ===")

      dut.clockDomain.forkStimulus(10)  // 10ns = 100MHz
      dut.clockDomain.waitSampling(5)

      val reportInterval = 100000
      var done = false
      var cycle = 0

      // A clock callback, not a waitSampling() loop (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        cycle += 1

        // Check for exception firing (core 0)
        if (dut.io.excFired.toBoolean) {
          val pc0 = dut.io.pc(0).toInt
          val jpc0 = dut.io.jpc(0).toInt
          val excType = dut.io.excType.toInt
          println(f"\n[$cycle%8d] *** EXCEPTION type=$excType PC=$pc0%04x JPC=$jpc0%04x ***")
          logLine(f"[$cycle%8d] EXCEPTION type=$excType PC=$pc0%04x JPC=$jpc0%04x")
        }

        // Check for UART output (core 0)
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
          logLine(f"[$cycle%8d] UART: '${if (char >= 32 && char < 127) char.toChar.toString else f"\\x$char%02x"}' (0x$char%02x)")
        }

        // Progress report
        if (cycle > 0 && cycle % reportInterval == 0) {
          val pcStr = (0 until cpuCnt).map(i => f"C${i}:PC=${dut.io.pc(i).toInt}%04x").mkString(" ")
          val haltedStr = (0 until cpuCnt).map(i => if (dut.io.halted(i).toBoolean) "H" else ".").mkString
          println(f"\n[$cycle%8d] $pcStr halted=$haltedStr UART: '${uartOutput.toString}'")
        }

          // EXIT ON THE EVENT, NOT ON A ROUND NUMBER.
          //
          // This used to stop at "R80 f=", a threshold chosen when the heap
          // filled by ~R24 under mark-compact. It does not any more: the run
          // reports "GC: generational, 4-word cards", free-at-start is 34,496
          // bytes and each round consumes ~77.6, so the first collection lands
          // near R444. The test stopped 5x before the thing it exists to
          // observe and reported "GC never triggered", having done nothing
          // wrong.
          //
          // Shrinking the heap to make GC fire sooner does NOT work: the card
          // table requires cardCount to be a power of two, so memSize must be
          // too, and the next size down (64 KB) is below the ~96,576 bytes the
          // program and runtime already occupy. 128 KB is the smallest legal
          // heap here -- `cardCount must be a power of two >= 32` is what you
          // get for trying 96 KB.
          //
          // So stop when a collection has actually happened -- free memory
          // rising, the same signal the assertion after the loop uses. It ends
          // as soon as the property is proven rather than at an arbitrary
          // round, and it cannot silently drift again when allocation rates or
          // collector strategy change.
        val output = uartOutput.toString
          val freeSoFar = """R\d+ f=(\d+)""".r.findAllMatchIn(output).map(_.group(1).toInt).toList
          val sawGc = freeSoFar.length >= 2 &&
                      freeSoFar.sliding(2).exists { case List(a, b) => b > a case _ => false }
          if (sawGc) {
            println(s"\n*** GC observed after ${freeSoFar.length} rounds (free memory rose) ***")
          done = true
        }
      }
      // The drain after the event, from the next edge on
      if (done) SimLoop.forSamplings(dut.clockDomain, 50000) {
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
        }
      }

      log.close()

      println(s"\n\n=== SMP Simulation Complete ($cpuCnt cores, $cycle cycles) ===")
      println(s"UART Output: '${uartOutput.toString}'")
      println(s"Log written to: $logFilePath")

      if (!uartOutput.toString.contains("GC test start")) {
        run.finish("FAIL", "Did not see 'GC test start'")
        println("FAIL: Did not see 'GC test start'")
        System.exit(1)
      }
      if (!uartOutput.toString.contains("R0 f=")) {
        run.finish("FAIL", "Did not see allocation rounds")
        println("FAIL: Did not see allocation rounds")
        System.exit(1)
      }
      // Verify GC actually reclaimed memory (free went up at some point)
      val freePattern = """R\d+ f=(\d+)""".r
      val freeVals = freePattern.findAllMatchIn(uartOutput.toString).map(_.group(1).toInt).toList
      // TWO DIFFERENT FAILURES THAT USED TO READ THE SAME. Exhausting the cycle
      // budget while free memory is still FALLING means the test never reached
      // its assertion -- the collector is not implicated at all. Reporting "GC
      // never triggered" there sends the reader after the collector, which is
      // the wrong place entirely. On 2026-09-08 that failure reached CI as a
      // bare 90-minute timeout, and identifying it took a log diff against the
      // last good run.
      if (!done) {
        val trend = if (freeVals.length >= 2 && freeVals.last < freeVals.head)
                      s"free was still FALLING (${freeVals.head} -> ${freeVals.last} over ${freeVals.length} rounds)"
                    else s"${freeVals.length} allocation rounds seen"
        val msg = s"no GC within the $maxCycles-cycle budget -- $trend. The heap is " +
                  s"${heapBytes / 1024}KB; this test ends when the heap first exhausts, so a " +
                  s"SMALLER program takes LONGER to get here. Raise JOP_SMP_GC_MAX_CYCLES " +
                  s"or shrink JOP_SMP_GC_HEAP. See item 147."
        run.finish("FAIL", msg)
        println(s"FAIL: $msg")
        System.exit(1)
      }

      val gcOccurred = freeVals.length >= 2 && freeVals.sliding(2).exists { case List(a, b) => b > a case _ => false }
      if (!gcOccurred) {
        run.finish("FAIL", "GC never triggered (free memory never increased)")
        println("FAIL: GC never triggered (free memory never increased)")
        System.exit(1)
      }
      val gcCycles = freeVals.sliding(2).count { case List(a, b) => b > a case _ => false }
      run.finish("PASS", s"$cpuCnt cores, $cycle cycles, $gcCycles GC cycles observed")
      println(s"PASS: $cpuCnt cores, $gcCycles GC cycles observed in $cycle cycles")
    }
}

/**
 * SMP NCoreHelloWorld simulation: N cores (default 2).
 * Core 0: prints "small - NCoreHelloWorld" and toggles watchdog
 * Other cores: just toggle watchdog
 * Verifies all cores run independently and toggle their watchdog LEDs.
 *
 * Usage: sbt "Test / runMain jop.system.JopSmpNCoreHelloWorldSim [cpuCnt]"
 */
object JopSmpNCoreHelloWorldSim extends App {
  val cpuCnt = if (args.length > 0) args(0).toInt else 2

  val jopFilePath = jop.utils.SimApp.jop("Small", "NCoreHelloWorld")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam
  val logFilePath = "build/sim-logs/smp_ncore_simulation.log"

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 128 * 1024 / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (${mainMemData.count(_ != BigInt(0))} non-zero)")
  println(s"CPU count: $cpuCnt")
  println(s"Log file: $logFilePath")

  val run = TestHistory.startRun("JopSmpNCoreHelloWorldSim", "sim-verilator", jopFilePath, romFilePath, ramFilePath)

  JopSimDefaults.config
    .compile(JopSmpTestHarness(cpuCnt, romData, ramData, mainMemData))
    .doSim { dut =>
      val log = { new java.io.File(logFilePath).getParentFile.mkdirs(); new PrintWriter(logFilePath) }
      var uartOutput = new StringBuilder

      def logLine(msg: String): Unit = {
        log.println(msg)
        log.flush()
      }

      logLine(s"=== JOP SMP NCoreHelloWorld Simulation ($cpuCnt cores) ===")

      dut.clockDomain.forkStimulus(10)  // 10ns = 100MHz
      dut.clockDomain.waitSampling(5)

      val maxCycles = 40000000  // 40M cycles (~400ms at 100MHz)
      val reportInterval = 5000000
      var done = false
      var cycle = 0

      // Track per-core watchdog values and toggle counts
      val lastWd = Array.fill(cpuCnt)(0)
      val wdToggles = Array.fill(cpuCnt)(0)

      // A clock callback, not a waitSampling() loop (jop.sim.SimLoop).
      SimLoop.whileSampling(dut.clockDomain)(cycle < maxCycles && !done) {
        cycle += 1

        // Check for exception firing (core 0)
        if (dut.io.excFired.toBoolean) {
          val pc0 = dut.io.pc(0).toInt
          val jpc0 = dut.io.jpc(0).toInt
          val excType = dut.io.excType.toInt
          println(f"\n[$cycle%8d] *** EXCEPTION type=$excType PC=$pc0%04x JPC=$jpc0%04x ***")
          logLine(f"[$cycle%8d] EXCEPTION type=$excType PC=$pc0%04x JPC=$jpc0%04x")
        }

        // Check for UART output (core 0)
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
          logLine(f"[$cycle%8d] UART: '${if (char >= 32 && char < 127) char.toChar.toString else f"\\x$char%02x"}' (0x$char%02x)")
        }

        // Monitor per-core watchdog changes
        for (i <- 0 until cpuCnt) {
          val wd = dut.io.wd(i).toInt
          if (wd != lastWd(i)) {
            wdToggles(i) += 1
            if (wdToggles(i) <= 10) {
              println(f"\n[$cycle%8d] Core $i WD: $wd (toggle #${wdToggles(i)})")
              logLine(f"[$cycle%8d] Core $i WD: $wd (toggle #${wdToggles(i)})")
            }
            lastWd(i) = wd
          }
        }

        // Progress report
        if (cycle > 0 && cycle % reportInterval == 0) {
          val pcStr = (0 until cpuCnt).map(i => f"C${i}:PC=${dut.io.pc(i).toInt}%04x").mkString(" ")
          val haltedStr = (0 until cpuCnt).map(i => if (dut.io.halted(i).toBoolean) "H" else ".").mkString
          val wdStr = (0 until cpuCnt).map(i => f"C${i}:WD=${lastWd(i)}").mkString(" ")
          println(f"\n[$cycle%8d] $pcStr halted=$haltedStr $wdStr toggles=${wdToggles.mkString(",")}")
        }

        // Exit after all cores have toggled watchdog at least once
        if (wdToggles.forall(_ >= 1)) {
          println(s"\n*** All cores toggling watchdog! toggles=${wdToggles.mkString(",")} ***")
          done = true
        }
      }
      // Run a bit more to collect more UART output, from the next edge on
      if (done) SimLoop.forSamplings(dut.clockDomain, 10000) {
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
        }
      }

      log.close()

      println(s"\n\n=== SMP NCoreHelloWorld Simulation Complete ($cpuCnt cores, $cycle cycles) ===")
      println(s"UART Output: '${uartOutput.toString}'")
      println(s"Per-core WD toggles: ${wdToggles.zipWithIndex.map { case (t, i) => s"C$i=$t" }.mkString(" ")}")
      println(s"Log written to: $logFilePath")

      if (!uartOutput.toString.contains("NCoreHelloWorld")) {
        run.finish("FAIL", "Did not see 'NCoreHelloWorld' from core 0")
        println("FAIL: Did not see 'NCoreHelloWorld' from core 0")
        System.exit(1)
      }
      for (i <- 0 until cpuCnt) {
        if (wdToggles(i) < 1) {
          run.finish("FAIL", s"Core $i never toggled watchdog (expected >= 1)")
          println(s"FAIL: Core $i never toggled watchdog (expected >= 1)")
          System.exit(1)
        }
      }
      run.finish("PASS", s"$cpuCnt cores, $cycle cycles, all cores toggling watchdog LEDs")
      println(s"PASS: All $cpuCnt cores running and toggling watchdog LEDs!")
    }
}

/**
 * Diagnostic SMP sim for Small/NCoreHelloWorld.
 * Monitors signal register and halted state to debug core 1 boot failure.
 */
object JopSmpSmallNCoreDebugSim extends App {
  val cpuCnt = 2
  val bramSize = 128 * 1024  // Test: back to 128KB to confirm crash is reproducible

  val jopFilePath = jop.utils.SimApp.jop("Small", "NCoreHelloWorld")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, bramSize / 4)

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (${mainMemData.count(_ != BigInt(0))} non-zero)")
  println(s"BRAM size: ${bramSize / 1024}KB")
  println(s"CPU count: $cpuCnt")

  JopSimDefaults.config
    .compile(JopSmpTestHarness(cpuCnt, romData, ramData, mainMemData, memSize = bramSize))
    .doSim { dut =>
      var uartOutput = new StringBuilder

      dut.clockDomain.forkStimulus(10)  // 10ns = 100MHz
      dut.clockDomain.waitSampling(5)

      val maxCycles = 2000000  // 2M cycles (enough to diagnose)
      val reportInterval = 500000
      var cycle = 0
      var signalSetCycle = -1
      var core1BootCycle = -1
      var lastPc1 = -1
      var ioWrToSys0Count = 0  // Writes to Sys (slave 0)

      val lastWd = Array.fill(cpuCnt)(0)
      val wdToggles = Array.fill(cpuCnt)(0)

      while (cycle < maxCycles) {
        cycle += 1
        dut.clockDomain.waitSampling()

        // Monitor when putfield fires in IDLE state
        val putfieldFires = dut.cluster.cores(0).memCtrl.io.memIn.putfield.toBoolean
        val bcopdVal = dut.cluster.cores(0).memCtrl.io.bcopd.toInt & 0xFFFF
        val memState = dut.cluster.cores(0).memCtrl.state.toBigInt.toInt

        if (putfieldFires && cycle > 100000 && cycle < 200000) {
          val boutVal = dut.io.bout(0).toLong & 0xFFFFFFFFL
          val aoutVal = dut.io.aout(0).toLong & 0xFFFFFFFFL
          println(f"\n[$cycle%8d] PUTFIELD fires: bcopd=0x$bcopdVal%04x bout=0x$boutVal%08x aout=0x$aoutVal%08x state=$memState")
        }

        // Monitor HANDLE_ACCESS: check if putfield reaches I/O path
        val handleIsWrite = dut.cluster.cores(0).memCtrl.handleIsWrite.toBoolean
        val handleDataPtr = dut.cluster.cores(0).memCtrl.handleDataPtr.toLong
        val addrRegVal = dut.cluster.cores(0).memCtrl.addrReg.toLong
        val handleIdx = dut.cluster.cores(0).memCtrl.handleIndex.toLong

        // Log when handleDataPtr is in I/O range (top 2 of 24 bits = 11 = 0xC00000+)
        if (handleIsWrite && handleDataPtr >= 0xC00000L && cycle < 200000) {
          println(f"\n[$cycle%8d] HANDLE_WRITE: dataPtr=0x$handleDataPtr%06x idx=$handleIdx addrReg=0x$addrRegVal%06x state=$memState")
        }

        // Monitor I/O writes from core 0's memory controller
        if (dut.cluster.cores(0).memCtrl.io.ioWr.toBoolean) {
          val addr = dut.cluster.cores(0).memCtrl.io.ioAddr.toInt
          val data = dut.cluster.cores(0).memCtrl.io.ioWrData.toLong
          val slaveId = (addr >> 4) & 3
          val subAddr = addr & 0xF
          if (slaveId == 0 && ioWrToSys0Count < 20) {
            ioWrToSys0Count += 1
            println(f"\n[$cycle%8d] IO_WR slave=$slaveId addr=$subAddr data=0x$data%08x (Sys write #$ioWrToSys0Count)")
          } else if (slaveId == 0) {
            ioWrToSys0Count += 1
          }
        }

        // Monitor signal register (core 0's Sys)
        val signalSet = dut.cluster.cores(0).sys.signalReg.toBoolean
        if (signalSet && signalSetCycle < 0) {
          signalSetCycle = cycle
          println(f"\n[$cycle%8d] *** SIGNAL SET by core 0 ***")
        }

        // Monitor core 1 PC changes
        val pc1 = dut.io.pc(1).toInt
        if (pc1 != lastPc1 && (pc1 != 0x10 || lastPc1 < 0)) {
          if (pc1 != 0x10 && lastPc1 == 0x10 && core1BootCycle < 0) {
            core1BootCycle = cycle
            println(f"\n[$cycle%8d] *** CORE 1 LEFT SIGNAL LOOP, PC=$pc1%04x ***")
          }
          lastPc1 = pc1
        }

        // Check for UART output
        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
        }

        // Monitor watchdog changes
        for (i <- 0 until cpuCnt) {
          val wd = dut.io.wd(i).toInt
          if (wd != lastWd(i)) {
            wdToggles(i) += 1
            if (wdToggles(i) <= 5) {
              println(f"\n[$cycle%8d] Core $i WD: $wd (toggle #${wdToggles(i)})")
            }
            lastWd(i) = wd
          }
        }

        // Progress report
        if (cycle % reportInterval == 0) {
          val pcStr = (0 until cpuCnt).map(i => f"C${i}:PC=${dut.io.pc(i).toInt}%04x").mkString(" ")
          val haltedStr = (0 until cpuCnt).map(i => if (dut.io.halted(i).toBoolean) "H" else ".").mkString
          val ioWrCount = dut.cluster.cores(0).ioWrCounter.toInt
          println(f"\n[$cycle%8d] $pcStr halted=$haltedStr signal=$signalSet ioWr=$ioWrCount sysWr=$ioWrToSys0Count toggles=${wdToggles.mkString(",")}")
        }
      }

      println(s"\n\n=== Diagnostic SMP Sim Complete ($cycle cycles) ===")
      println(s"Signal set at cycle: $signalSetCycle")
      println(s"Core 1 boot at cycle: $core1BootCycle")
      println(s"Total IO writes from core 0: ${dut.cluster.cores(0).ioWrCounter.toInt}")
      println(s"Sys writes: $ioWrToSys0Count")
      println(s"UART: '${uartOutput.toString}'")
      println(s"WD toggles: ${wdToggles.zipWithIndex.map { case (t, i) => s"C$i=$t" }.mkString(" ")}")
    }
}
