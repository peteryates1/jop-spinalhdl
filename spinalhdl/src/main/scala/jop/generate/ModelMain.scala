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
 * cycles are not a board's; the boot loader, for the program is there when it
 * starts; and every device but the system's own and the console's output.
 */
case class JopModel(core: JopCoreConfig, cpuCnt: Int, memBytes: Int) extends Component {
  setDefinitionName("JopModel")
  val io = new Bundle {
    /** The debugger's bytes (docs/architecture/serial-remote-debug.md). */
    val rxValid, txValid, printed = Bool()
    val rxData, txData, character = Bits(8 bits)
    in(rxValid, rxData)
    out(txValid, txData, printed, character)
    /** Every core is halted; core 0 is at its first bytecode or past it; it is asked to halt. */
    val halted, started, asked = out Bool()
  }
  val cluster = JopCluster(cpuCnt = cpuCnt, baseConfig = core,
    romInit = Some(JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)),
    ramInit = Some(JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)),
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
  io.printed := cluster.io.uartTxValid
  io.character := cluster.io.uartTxData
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

  /** The first system's core as it is built, on a memory that is block RAM. */
  def core(config: JopConfig): JopCoreConfig = {
    val s = config.resolvedSystems.head
    val built = config.builtCoreConfig(s, s.coreConfig)
    built.copy(cpuCnt = s.cpuCnt, clkFreq = s.clkFreq, devices = JopCoreConfig().devices, ioBases = JopCoreConfig().ioBases,
      debug = Some(DebugConfig(console = false, microcode = true)),
      memConfig = built.memConfig.copy(mainMemSize = memBytes(config), burstLen = 0, stackBurstLen = None, registerCmdReady = false, hasBackendFill = false))
  }

  def apply(config: JopConfig): JopModel = JopModel(core(config), config.resolvedSystems.head.cpuCnt, memBytes(config))
}

/** `runMain jop.generate.ModelMain <preset> [switches] --to <dir>`: <dir>/JopModel.v and what it reads. */
object ModelMain extends App {
  private val at = args.indexOf("--to")
  require(at > 0 && args.length == at + 2, "ModelMain <preset> [switches] --to <dir>")
  private val named = args.take(at)
  private val config = Presets.resolve(named.head, named)
  SpinalConfig(targetDirectory = args(at + 1), defaultClockDomainFrequency = FixedFrequency(config.resolvedSystems.head.clkFreq),
    defaultConfigForClockDomains = ClockDomainConfig(resetKind = SYNC)).generateVerilog(JopModel(config))
}
