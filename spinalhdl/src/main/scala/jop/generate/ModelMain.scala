// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import spinal.core._
import spinal.core.sim._
import spinal.lib.bus.bmb._
import jop.config._
import jop.debug.DebugConfig
import jop.system.JopCluster
import jop.utils.JopFileLoader

/**
 * A preset's processor as a program (status item 231): its cores with their
 * caches, compute units and microcode as they are built, for Verilator to make
 * C++ of, and spinalhdl/src/main/cpp/jop-model.cpp to run.
 *
 * WHAT IS NOT THE BOARD'S: the main memory, which is block RAM of `memBytes`
 * and answers in a cycle, so there is no memory controller, no L2, and the
 * cycles are not a board's; and every device but the system's own and the
 * console's UART, whose line runs at a tenth of the clock.
 *
 * Its microcode is that of `boot`: Simulation, which finds the program in the
 * memory, or Serial, a board's, whose boot loader takes it over the console
 * (and says more often that it is ready: `stackRam`).
 */
case class JopModel(core: JopCoreConfig, cpuCnt: Int, memBytes: Int, boot: BootMode) extends Component {
  setDefinitionName("JopModel")
  val io = new Bundle {
    /** The debugger's bytes (docs/architecture/serial-remote-debug.md). */
    val rxValid, txValid = Bool()
    val rxData, txData = Bits(8 bits)
    in(rxValid, rxData)
    out(txValid, txData)
    /** The console's line. */
    val rxd = in Bool()
    val txd = out Bool()
    /** Every core is halted; core 0 is at its first bytecode or past it; it is asked to halt. */
    val halted, started, asked = out Bool()
  }
  val cluster = JopCluster(cpuCnt = cpuCnt, baseConfig = core,
    romInit = Some(JopFileLoader.loadMicrocodeRom(MicrocodePaths.rom(boot))),
    ramInit = Some(JopModel.stackRam(boot)),
    jbcInit = Some(Seq.fill(core.jbcDepth)(BigInt(0))))
  val memory = BmbOnChipRam(p = cluster.bmbParameter, size = memBytes, hexInit = null)
  memory.io.bus << cluster.io.bmb
  memory.ram.simPublic()  // jop-model.cpp puts the program there

  val transport = cluster.io.debugTransport.get
  transport.rxByte.valid := io.rxValid
  transport.rxByte.payload := io.rxData
  transport.txByte.ready := True
  io.txData := transport.txByte.payload
  io.txValid := transport.txByte.valid
  cluster.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.rxd
  io.txd := cluster.devicePinOf[Bool](DeviceType.Uart, "txd")
  io.halted := cluster.io.halted.asBits.andR
  io.started := cluster.cores(0).io.dbg.started.pull()
  io.asked := cluster.cores(0).io.dbg.halt.pull()
}

object JopModel {
  /** As JopSim has it: the board's memory, up to 16 MB. */
  def memBytes(config: JopConfig): Int = {
    val s = config.resolvedSystems.head
    config.resolveMemory(s).fold(s.coreConfig.memConfig.mainMemSize)(m => BigInt(m.sizeBytes)).min(16 << 20).toInt
  }

  /** The microcode's constants, with one of them changed: a board's boot loader says every half
    * second that it is ready, and half a second of this machine's time is a minute of ours. */
  def stackRam(boot: BootMode): Seq[BigInt] = {
    val (halfSecond, soon) = (BigInt(500000), BigInt(5000))
    val ram = JopFileLoader.loadStackRam(MicrocodePaths.ram(boot))
    require(ram.count(_ == halfSecond) == (if (boot == BootMode.Serial) 1 else 0),
      "asm/src/jvm.asm's rdy_timeout_us is not the one constant of 500000 any more")
    ram.map(w => if (w == halfSecond) soon else w)
  }

  /** Clock cycles a bit of the console takes; jop-model.cpp has it too. A board's 50 would
    * only make the simulated machine wait. */
  val CyclesPerBit = 10

  /** The first system's core as it is built, on a memory that is block RAM. */
  def core(config: JopConfig, boot: BootMode): JopCoreConfig = {
    val s = config.resolvedSystems.head
    val built = config.builtCoreConfig(s, s.coreConfig)
    val uart = s.effectiveDevices.find(_._2.deviceType == DeviceType.Uart).getOrElse(
      throw new IllegalArgumentException(s"${config.designName} has no UART, and so no console"))
    val fast = uart._2.copy(params = uart._2.params + ("baudRate" -> (s.clkFreq.toBigDecimal / CyclesPerBit).toInt))
    built.copy(cpuCnt = s.cpuCnt, clkFreq = s.clkFreq, devices = Map(uart._1 -> fast), supersetJumpTable = s.copy(bootMode = boot).baseJumpTable,
      debug = Some(DebugConfig(console = false, microcode = true)),
      memoryStyle = Some(MemoryStyle.Generic),  // Altera's own ROM and RAM are nothing Verilator has
      memConfig = built.memConfig.copy(mainMemSize = memBytes(config), burstLen = 0, stackBurstLen = None, registerCmdReady = false, hasBackendFill = false))
  }

  def apply(config: JopConfig, boot: BootMode): JopModel =
    JopModel(core(config, boot), config.resolvedSystems.head.cpuCnt, memBytes(config), boot)
}

/** `runMain jop.generate.ModelMain <preset> [switches] --to <dir>`: JopModel.v with the files it
  * reads in <dir>/simulation and in <dir>/serial. Two designs, for the addresses of the
  * microcode's handlers are in it. */
object ModelMain extends App {
  private val at = args.indexOf("--to")
  require(at > 0 && args.length == at + 2, "ModelMain <preset> [switches] --to <dir>")
  private val named = args.take(at)
  private val config = Presets.resolve(named.head, named)
  for (boot <- Seq(BootMode.Simulation, BootMode.Serial)) {
    val to = new java.io.File(args(at + 1), boot.dirName)
    to.mkdirs()
    SpinalConfig(targetDirectory = to.getPath, defaultClockDomainFrequency = FixedFrequency(config.resolvedSystems.head.clkFreq),
      defaultConfigForClockDomains = ClockDomainConfig(resetKind = SYNC)).generateVerilog(JopModel(config, boot))
  }
}
