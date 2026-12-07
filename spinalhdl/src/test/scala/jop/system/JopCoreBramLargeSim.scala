// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.io.SyncOut
import jop.config._

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.utils.{JopFileLoader, TestHistory, JopSimDefaults}
import jop.memory.JopMemoryConfig

/**
 * Test harness with configurable BRAM size to test address wrapping effects.
 *
 * I/O subsystem (Sys, Uart) is internal to JopCore.
 */
case class JopCoreLargeBramHarness(
  romInit: Seq[BigInt],
  ramInit: Seq[BigInt],
  mainMemInit: Seq[BigInt],
  bramSize: Int = 2 * 1024 * 1024,  // 2MB default
  // Array-cache line width, log2(elements). Exposed so a sim can sweep it:
  // a wider line amortises the handle dereference over more elements but
  // fetches elements a strided access never reads. Default 2 = 4 elements,
  // matching JopMemoryConfig.
  acacheFieldBits: Int = 2,
  perfCounters: Boolean = false,
  // Declared system clock. It sets the IO_US_CNT prescaler and nothing else in
  // this harness, so a LOW value makes any calibrate-to-one-second benchmark
  // (jbe.DoApp) converge in proportionally fewer cycles. Per-MHz results are
  // unaffected: reported rate = N x clkFreq / cycles, so rate/(clkFreq/1e6) =
  // N x 1e6 / cycles -- iterations per million cycles, with clkFreq cancelled.
  clkMhz: Int = 100,
  // Method cache geometry, exposed so item 51's sweep can separate the three
  // causes of a bytecode-fill miss that the stall profile cannot: capacity
  // (fix with jpcWidth), fragmentation (fix with blockBits -- more, smaller
  // blocks) and conflict (fix with replacement policy).
  //   blockWords = 1 << (jpcWidth - 2 - blockBits)
  jpcWidth: Int = 11,
  blockBits: Int = 4
) extends Component {

  val config = JopCoreConfig(
    memConfig = JopMemoryConfig(mainMemSize = bramSize, acacheFieldBits = acacheFieldBits,
      hasPerfCounters = perfCounters),
    clkFreq = HertzNumber(clkMhz.toLong * 1000000),
    jpcWidth = jpcWidth,
    blockBits = blockBits
  )

  val io = new Bundle {
    val pc = out UInt(config.pcWidth bits)
    val jpc = out UInt((config.jpcWidth + 1) bits)
    val memBusy = out Bool()
    val uartTxData = out Bits(8 bits)
    val uartTxValid = out Bool()
    // BMB debug
    val bmbCmdValid = out Bool()
    val bmbCmdReady = out Bool()
    val bmbCmdAddr = out UInt(config.memConfig.bmbParameter.access.addressWidth bits)
    val bmbCmdOpcode = out Bits(1 bits)
    val bmbRspValid = out Bool()
    val bmbRspData = out Bits(32 bits)
    // Which memory-controller state issued a command, so BMB traffic can be
    // attributed to handle dereference / bounds check / element / line fill
    // rather than counted as an undifferentiated total.
    val debugMemState = out UInt(5 bits)
  }

  // Extract JBC init from main memory
  val mpAddr = if (mainMemInit.length > 1) mainMemInit(1).toInt else 0
  val bootMethodStructAddr = if (mainMemInit.length > mpAddr) mainMemInit(mpAddr).toInt else 0
  val bootMethodStartLen = if (mainMemInit.length > bootMethodStructAddr) mainMemInit(bootMethodStructAddr).toLong else 0
  val bootCodeStart = (bootMethodStartLen >> 10).toInt
  val bytecodeStartWord = if (bootCodeStart > 0) bootCodeStart else 35
  val bytecodeWords = mainMemInit.slice(bytecodeStartWord, bytecodeStartWord + 512)

  val jbcInit = bytecodeWords.flatMap { word =>
    val w = word.toLong & 0xFFFFFFFFL
    Seq(
      BigInt((w >> 24) & 0xFF),
      BigInt((w >> 16) & 0xFF),
      BigInt((w >> 8) & 0xFF),
      BigInt((w >> 0) & 0xFF)
    )
  }.padTo(1 << jpcWidth, BigInt(0))   // JBC RAM is 1 << jpcWidth bytes

  // JOP Core (Sys + Uart internal)
  val jopSystem = JopCore(
    config = config,
    romInit = Some(romInit),
    ramInit = Some(ramInit),
    jbcInit = Some(jbcInit)
  )

  val ram = BmbOnChipRam(
    p = config.memConfig.bmbParameter,
    size = config.memConfig.mainMemSize,
    hexInit = null
  )

  val memWords = config.memConfig.mainMemWords.toInt
  val initData = mainMemInit.take(memWords).padTo(memWords, BigInt(0))
  ram.ram.init(initData.map(v => B(v, 32 bits)))

  ram.io.bus << jopSystem.io.bmb

  // Single-core: no CmpSync
  SyncOut.tieOff(jopSystem.io.syncIn)

  // No UART RX
  if (jopSystem.devicePins.contains("uart")) jopSystem.devicePin[Bool]("uart", "rxd") := True

  // Debug RAM (unused)
  jopSystem.io.debugRamAddr := 0
  jopSystem.io.debugHalt := False
  jopSystem.io.snoopIn.foreach { si =>
    si.valid := False; si.isArray := False; si.handle := 0; si.index := 0
  }

  io.pc := jopSystem.io.pc
  io.jpc := jopSystem.io.jpc
  io.memBusy := jopSystem.io.memBusy
  io.uartTxData := jopSystem.io.uartTxData
  io.uartTxValid := jopSystem.io.uartTxValid
  io.debugMemState := jopSystem.io.debugMemState
  io.bmbCmdValid := jopSystem.io.bmb.cmd.valid
  io.bmbCmdReady := jopSystem.io.bmb.cmd.ready
  io.bmbCmdAddr := jopSystem.io.bmb.cmd.fragment.address
  io.bmbCmdOpcode := jopSystem.io.bmb.cmd.fragment.opcode.asBits.resized
  io.bmbRspValid := jopSystem.io.bmb.rsp.valid
  io.bmbRspData := jopSystem.io.bmb.rsp.fragment.data
}

/**
 * Run BRAM sim with 2MB memory (no address wrapping for typical program addresses)
 * to test if the BRAM sim works because of wrapping or because of correct execution.
 */
object JopCoreBramLargeSim extends App {
  val jopFilePath = jop.utils.SimApp.jop("Smallest", "HelloWorld")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam

  val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
  val ramData = JopFileLoader.loadStackRam(ramFilePath)
  // Load enough data for 2MB BRAM
  val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 2 * 1024 * 1024 / 4)

  val bramSize = 2 * 1024 * 1024  // 2MB

  println(s"Loaded ROM: ${romData.length} entries")
  println(s"Loaded RAM: ${ramData.length} entries")
  println(s"Loaded main memory: ${mainMemData.length} entries (for ${bramSize/1024}KB BRAM)")

  val run = TestHistory.startRun("JopCoreBramLargeSim", "sim-verilator", jopFilePath, romFilePath, ramFilePath)

  JopSimDefaults.config
    .compile(JopCoreLargeBramHarness(romData, ramData, mainMemData, bramSize))
    .doSim { dut =>
      var uartOutput = new StringBuilder
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)

      val maxCycles = 200000
      var running = true
      var cycle = 0

      while (running && cycle < maxCycles) {
        dut.clockDomain.waitSampling()
        cycle += 1

        if (dut.io.uartTxValid.toBoolean) {
          val char = dut.io.uartTxData.toInt
          uartOutput.append(if (char >= 32 && char < 127) char.toChar else '.')
          print(if (char >= 32 && char < 127) char.toChar else '.')
        }

        // Log ALL BMB transactions
        val cmdFire = dut.io.bmbCmdValid.toBoolean && dut.io.bmbCmdReady.toBoolean
        if (cmdFire) {
          val addr = dut.io.bmbCmdAddr.toLong
          val wordAddr = addr / 4
          val op = if (dut.io.bmbCmdOpcode.toInt == 0) "RD" else "WR"
          println(f"\n[$cycle%6d] BMB CMD $op addr=0x$addr%08x (word=$wordAddr)")
        }
        if (dut.io.bmbRspValid.toBoolean) {
          val data = dut.io.bmbRspData.toLong & 0xFFFFFFFFL
          println(f"[$cycle%6d] BMB RSP data=0x$data%08x")
        }

        if (cycle > 0 && cycle % 50000 == 0) {
          println(f"\n[$cycle%6d] PC=${dut.io.pc.toInt}%04x JPC=${dut.io.jpc.toInt}%04x UART='${uartOutput.toString}'")
        }

        if (uartOutput.toString.contains("Hello World")) {
          println(s"\n*** Hello World detected at cycle $cycle ***")
          for (_ <- 0 until 5000) {
            dut.clockDomain.waitSampling()
            if (dut.io.uartTxValid.toBoolean) {
              val c = dut.io.uartTxData.toInt
              uartOutput.append(if (c >= 32 && c < 127) c.toChar else '.')
              print(if (c >= 32 && c < 127) c.toChar else '.')
            }
          }
          println()
          running = false
        }
      }

      println(s"\n\n=== Simulation Complete ===")
      println(s"UART Output: '${uartOutput.toString}'")
      println(s"Final PC: ${dut.io.pc.toInt}")
      println(s"Final JPC: ${dut.io.jpc.toInt}")

      run.finish("PASS", s"$cycle cycles")
    }
}
