// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.io.{DeviceTypes, SyncOut}
import jop.config._

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import org.scalatest.funsuite.AnyFunSuite
import jop.utils.{JopFileLoader, JopSimDefaults}
import jop.memory.JopMemoryConfig

/**
 * Test harness for JopCore with BmbOnChipRam
 * Uses default SpinalHDL clock domain for simpler simulation.
 *
 * I/O subsystem (Sys, Uart) is internal to JopCore.
 * UART TX is snooped via JopCore's debug outputs.
 */
case class JopCoreTestHarness(
  romInit: Seq[BigInt],
  ramInit: Seq[BigInt],
  mainMemInit: Seq[BigInt],
  memSize: Int = 256 * 1024,  // default 256KB; increase for large .jop files
  coreConfig: Option[JopCoreConfig] = None,  // override core config (default: JopCoreConfig())
  uartRx: Boolean = false  // drive the UART's rxd from io.rxd (needs a UART in coreConfig)
) extends Component {

  val config = coreConfig.getOrElse(JopCoreConfig(
    memConfig = JopMemoryConfig(mainMemSize = memSize)
  ))

  val io = new Bundle {
    // Pipeline outputs
    val pc = out UInt(config.pcWidth bits)
    val jpc = out UInt((config.jpcWidth + 1) bits)
    val instr = out Bits(config.instrWidth bits)
    val jfetch = out Bool()
    val jopdfetch = out Bool()

    // Stack outputs
    val aout = out Bits(config.dataWidth bits)
    val bout = out Bits(config.dataWidth bits)

    // Memory status
    val memBusy = out Bool()

    // UART output (from JopCore debug snoop)
    val uartTxData = out Bits(8 bits)
    val uartTxValid = out Bool()

    // Debug
    val debugState = out UInt(4 bits)

    // Exception debug
    val excFired = out Bool()
    val excType = out Bits(8 bits)

    // Stack pointer debug
    val debugSp = out UInt(config.stackConfig.spWidth bits)
    val debugVp = out UInt(config.stackConfig.spWidth bits)

    // Stack RAM debug probe (read-only; address hardwired to 0 internally)
    val debugRamData = out Bits(config.dataWidth bits)

    // UART RX, bit-serial from the testbench (uartRx only)
    val rxd = uartRx generate (in Bool())
  }

  // JBC RAM starts empty — microcode fills it from main memory on demand
  // (Pre-loading extracted bytecodes causes BC fill state machine conflicts)
  val jbcInit = Seq.fill(config.jbcDepth)(BigInt(0))

  // JOP System core (Sys + Uart internal)
  val jopCore = JopCore(
    config = config,
    romInit = Some(romInit),
    ramInit = Some(ramInit),
    jbcInit = Some(jbcInit)
  )

  // The card table this harness must provide itself -- shared with the cache
  // harness, so a CardCtrlPort change reaches both (status item 139).
  CardTableTestWiring(jopCore, config)

  // Connect BMB (arbiter if stack DMA present)
  val memWords = config.memConfig.mainMemWords.toInt
  val initData = mainMemInit.take(memWords).padTo(memWords, BigInt(0))

  jopCore.io.stackDmaBmb match {
    case Some(dmaBmb) =>
      val inputParam = config.memConfig.bmbParameter
      val inputSourceParam = inputParam.access.sources.values.head
      val outputParam = BmbParameter(
        access = BmbAccessParameter(
          addressWidth = inputParam.access.addressWidth,
          dataWidth = inputParam.access.dataWidth
        ).addSources(2, BmbSourceParameter(
          contextWidth = inputSourceParam.contextWidth,
          lengthWidth = inputSourceParam.lengthWidth,
          canWrite = true,
          canRead = true,
          alignment = BmbParameter.BurstAlignement.WORD
        )),
        invalidation = BmbInvalidationParameter()
      )
      val arbiter = BmbArbiter(
        inputsParameter = Seq.fill(2)(inputParam),
        outputParameter = outputParam,
        lowerFirstPriority = false
      )
      arbiter.io.inputs(0) << jopCore.io.bmb
      arbiter.io.inputs(1) << dmaBmb
      val ram = BmbOnChipRam(p = outputParam, size = config.memConfig.mainMemSize, hexInit = null)
      ram.ram.init(initData.map(v => B(v, 32 bits)))
      ram.io.bus << arbiter.io.output
    case None =>
      val ram = BmbOnChipRam(p = config.memConfig.bmbParameter, size = config.memConfig.mainMemSize, hexInit = null)
      ram.ram.init(initData.map(v => B(v, 32 bits)))
      ram.io.bus << jopCore.io.bmb
  }

  // Single-core: no CmpSync
  SyncOut.tieOff(jopCore.io.syncIn)

  // UART RX idles high unless the testbench drives it
  if (jopCore.devicePins.contains("uart"))
    jopCore.devicePin[Bool]("uart", "rxd") := (if (uartRx) io.rxd else True)
  require(!uartRx || jopCore.devicePins.contains("uart"), "uartRx needs a UART device in coreConfig")

  // The FPGA's sensor as a simulation has it, and as JopSim's XadcSim does (status item 238).
  DeviceTypes.allOf(config.effectiveDevices, DeviceType.Xadc).foreach { xadc =>
    jop.io.Xadc.nominal(jopCore.devicePin[hw.periph.XadcReadings](xadc, "readings"))
  }
  // And its buttons, which nobody presses.
  DeviceTypes.nameOf(config.effectiveDevices, DeviceType.Buttons).foreach(b => jopCore.devicePin[Bits](b, "pressed").clearAll())
  // Each GPIO's pads with nothing outside them: a driven pin reads what it drives,
  // an undriven one 0. JopSim's GpioSim is the same (status item 220).
  DeviceTypes.allOf(config.effectiveDevices, DeviceType.Gpio).foreach { gpio =>
    jopCore.devicePin[Bits](gpio, "pinsIn") :=
      jopCore.devicePin[Bits](gpio, "pinsOut") & jopCore.devicePin[Bits](gpio, "pinsOe")
  }

  // Debug RAM probe: hardwire to 0 to avoid readSync MUX corruption in simulation.
  // When debugRamAddr is an external IO port, Verilator leaves it uninitialized (X),
  // which causes the StackStage readSync address MUX to corrupt pipeline reads.
  jopCore.io.debugRamAddr := 0
  io.debugRamData := jopCore.io.debugRamData
  jopCore.io.snoopIn.foreach { si =>
    si.valid := False; si.isArray := False; si.handle := 0; si.index := 0
  }

  // SimPublic for I/O tracing
  jopCore.memCtrl.io.ioRd.simPublic()
  jopCore.memCtrl.io.ioWr.simPublic()
  jopCore.memCtrl.io.ioAddr.simPublic()
  jopCore.memCtrl.io.ioWrData.simPublic()
  jopCore.memCtrl.io.ioRdData.simPublic()
  jopCore.io.debugIoRdCount.simPublic()
  jopCore.io.debugIoWrCount.simPublic()

  // SimPublic for memory controller internals
  jopCore.memCtrl.io.memIn.rd.simPublic()
  jopCore.memCtrl.io.memIn.wr.simPublic()
  jopCore.memCtrl.io.memIn.wrf.simPublic()
  jopCore.memCtrl.io.memIn.addrWr.simPublic()
  jopCore.memCtrl.addrIsIo.simPublic()
  jopCore.memCtrl.aoutIsIo.simPublic()
  jopCore.memCtrl.addrReg.simPublic()
  jopCore.memCtrl.memReadRequested.simPublic()
  jopCore.memCtrl.rdDataReg.simPublic()
  jopCore.io.debugRdDataReg.simPublic()

  // Outputs
  io.pc := jopCore.io.pc
  io.jpc := jopCore.io.jpc
  io.instr := jopCore.io.instr
  io.jfetch := jopCore.io.jfetch
  io.jopdfetch := jopCore.io.jopdfetch
  io.aout := jopCore.io.aout
  io.bout := jopCore.io.bout
  io.memBusy := jopCore.io.memBusy
  io.uartTxData := jopCore.io.uartTxData
  io.uartTxValid := jopCore.io.uartTxValid
  io.debugState := 0  // Placeholder - internal signal not accessible
  io.excFired := jopCore.io.debugExc
  io.excType := 0  // Exception type not easily snooped with internal I/O
  io.debugSp := jopCore.io.debugSp
  io.debugVp := jopCore.io.debugVp
}

/**
 * JopCore Tests
 */
class JopCoreTest extends AnyFunSuite {

  // Paths to initialization files
  val jopFilePath = jop.utils.SimApp.jop("Smallest", "HelloWorld")
  val romFilePath = MicrocodePaths.simulationRom
  val ramFilePath = MicrocodePaths.simulationRam

  test("JopCore: basic execution with BMB memory") {
    // Load initialization data
    val romData = JopFileLoader.loadMicrocodeRom(romFilePath)
    val ramData = JopFileLoader.loadStackRam(ramFilePath)
    val mainMemData = JopFileLoader.jopFileToMemoryInit(jopFilePath, 128 * 1024 / 4)  // 128KB / 4 = 32K words

    println(s"Loaded ROM: ${romData.length} entries")
    println(s"Loaded RAM: ${ramData.length} entries")
    println(s"Loaded main memory: ${mainMemData.length} entries")

    JopSimDefaults.config
      // .withWave  // Disabled for faster testing
      .compile(JopCoreTestHarness(romData, ramData, mainMemData))
      .doSim { dut =>
        // Initialize clock
        dut.clockDomain.forkStimulus(10)  // 10ns period

        dut.clockDomain.waitSampling(5)

        // Run for a small number of cycles to verify integration
        val maxCycles = 100

        for (cycle <- 0 until maxCycles) {
          dut.clockDomain.waitSampling()
        }

        println(s"=== Executed $maxCycles cycles ===")
        println(s"Final PC: ${dut.io.pc.toInt}")
        println(s"Final JPC: ${dut.io.jpc.toInt}")
        println(s"memBusy: ${dut.io.memBusy.toBoolean}")
        println(s"debugState: ${dut.io.debugState.toInt}")

        // Verify the system is running (PC should have changed from initial value)
        val finalPc = dut.io.pc.toInt
        assert(finalPc > 0, "Pipeline should have started executing")
        println("=== Test PASSED: JopCore integration works ===")
      }
  }
}
