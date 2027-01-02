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
import jop.io.DeviceTypes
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
 * console's UART, whose line runs at a tenth of the clock, and the lights and buttons of the
 * switches `leds` and `buttons`.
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
  // Nobody presses a button here yet, and the lights are to be read back only.
  DeviceTypes.nameOf(core.effectiveDevices, DeviceType.Buttons).foreach(n => cluster.devicePin[Bits](n, "pressed").clearAll())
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
    built.copy(cpuCnt = s.cpuCnt, clkFreq = s.clkFreq, devices = Map(uart._1 -> fast) ++
        s.effectiveDevices.filter(d => Set[DeviceType](DeviceType.Leds, DeviceType.Buttons)(d._2.deviceType)), supersetJumpTable = s.copy(bootMode = boot).baseJumpTable,
      debug = Some(DebugConfig(console = false, microcode = true)),
      memoryStyle = Some(MemoryStyle.Generic),  // Altera's own ROM and RAM are nothing Verilator has
      memConfig = built.memConfig.copy(mainMemSize = memBytes(config), burstLen = 0, stackBurstLen = None, registerCmdReady = false, hasBackendFill = false))
  }

  def apply(config: JopConfig, boot: BootMode): JopModel =
    JopModel(core(config, boot), config.resolvedSystems.head.cpuCnt, memBytes(config), boot)
}

/**
 * How jop-model.cpp sees into the cores, to stop between two microinstructions (status item
 * 243): JopLook.h, which names the registers and the memories of each core's stack in the C++
 * that Verilator makes, and look.vlt, which has it keep them. The design is the same.
 */
object JopLook {
  private def path(c: Component): Seq[String] = (if (c.parent == null) Seq(c.definitionName) else path(c.parent) :+ c.getName())
  private def kept(module: String, name: String) = s"public_flat_rd -module \"$module\" -var \"$name\""

  /** JopLook.h and look.vlt. */
  def apply(top: JopModel): (String, String) = {
    val keep = scala.collection.mutable.LinkedHashSet[String]()
    def at(c: Component, name: String): String = {
      keep += kept(c.definitionName, name)
      "m." + (path(c) :+ name).mkString("__DOT__")
    }
    def signal(s: BaseType): String = at(s.component, s.getName())
    val cores = top.cluster.cores.map(_.pipeline)
    val views = cores.zipWithIndex.map { case (p, i) =>
      val s = p.stack
      val seen = Seq(p.fetch.pc, p.bcfetch.jpc, s.sp, s.vp0, s.ar, s.a, s.b, p.bcfetch.io.opd, p.fetch.io.frozen)
      s"    case $i: return { ${seen.map(signal).mkString(", ")} };"
    }
    val words = cores.zipWithIndex.map { case (p, i) =>
      val s = p.stack
      val memories = scala.collection.mutable.ArrayBuffer[Mem[_]]()
      s.dslBody.walkStatements { case m: Mem[_] => memories += m; case _ => }
      def name(m: Mem[_]) = at(s, m.getName())
      def sizes = s"the stack's memories are of ${memories.map(_.wordCount).mkString(", ")} words"
      val body = p.config.stackConfig.cacheConfig match {
        case None =>
          require(memories.map(_.wordCount) == Seq(p.config.stackConfig.words), sizes)
          s"word = ${name(memories.head)}[at]; return true;"
        case Some(c) =>
          // The scratch area and then the banks, as StackStage makes them.
          require(memories.map(_.wordCount) == c.scratchSize +: Seq.fill(c.numBanks)(c.bankPhysicalSize), sizes)
          val banks = (0 until c.numBanks).map { b =>
            val base = signal(s.io.scDebugBankBase.get(b))
            s"      if ((${signal(s.io.scDebugBankResident.get)} >> $b & 1) && at >= $base && at < $base + ${c.bankSize}u) { word = ${name(memories(b + 1))}[at - $base]; return true; }"
          }
          (s"if (at < ${c.scratchSize}u) { word = ${name(memories.head)}[at]; return true; }" +: banks :+
            s"      place = ${c.spillBaseAddr}u + at - ${c.scratchSize}u; return false;").mkString("\n")
      }
      s"    case $i: $body"
    }
    val header =
      s"""// The cores of this design, for jop-model.cpp. Written by jop.generate.JopLook; do not edit.
         |struct Look { uint32_t pc, jpc, sp, vp, ar, a, b, operand; bool frozen; };
         |static const int CORES = ${cores.size};
         |/** The registers as they are. `pc` is of the instruction that is read from the ROM. */
         |static Look look(const VJopModel___024root &m, int core) {
         |  switch (core) {
         |${views.mkString("\n")}
         |  }
         |  return {};
         |}
         |/** A word of the stack; if it is in the main memory, false and where. */
         |static bool stackWord(const VJopModel___024root &m, int core, uint32_t at, uint32_t &word, uint32_t &place) {
         |  switch (core) {
         |${words.mkString("\n")}
         |  }
         |  return true;
         |}
         |static const uint32_t STACK_WORDS = ${cores.head.config.stackConfig.words};
         |""".stripMargin
    (header, "`verilator_config\n" + keep.mkString("", "\n", "\n"))
  }
}

/** `runMain jop.generate.ModelMain <preset> [switches] --to <dir> [--system <name>]`: JopModel.v with the files it
  * reads in <dir>/simulation and in <dir>/serial. Two designs, for the addresses of the
  * microcode's handlers are in it. */
object ModelMain extends App {
  private val at = args.indexOf("--to")
  require(at > 0 && (args.length == at + 2 || args.length == at + 4 && args(at + 2) == "--system"), "ModelMain <preset> [switches] --to <dir> [--system <name>]")
  private val named = args.take(at)
  private val whole = Presets.resolve(named.head, named)
  private val config = args.lift(at + 3).fold(whole)(whole.forSystem)
  for (boot <- Seq(BootMode.Simulation, BootMode.Serial)) {
    val to = new java.io.File(args(at + 1), boot.dirName)
    to.mkdirs()
    val made = SpinalConfig(targetDirectory = to.getPath, defaultClockDomainFrequency = FixedFrequency(config.resolvedSystems.head.clkFreq),
      defaultConfigForClockDomains = ClockDomainConfig(resetKind = SYNC)).generateVerilog(JopModel(config, boot))
    val (header, keep) = JopLook(made.toplevel)
    for ((name, text) <- Seq("JopLook.h" -> header, "look.vlt" -> keep))
      java.nio.file.Files.write(new java.io.File(to, name).toPath, text.getBytes("UTF-8"))
  }
}
