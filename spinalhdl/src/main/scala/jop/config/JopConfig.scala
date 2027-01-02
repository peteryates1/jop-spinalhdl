// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import spinal.core._
import hw._
import jop.memory.JopMemoryConfig
import jop.pipeline.JumpTableInitData

/**
 * JOP System Configuration — Top-Level Config Driving Everything
 *
 * Hierarchy:
 *   JopConfig         — assembly + one or more JOP systems
 *     SystemAssembly  — collection of boards (physical hardware)
 *     JopSystem       — processor cluster (cores + memory + I/O)
 *       JopCoreConfig — per-core bytecode implementation choices
 *
 * JopConfig is the single source of truth. Every downstream artifact is derived from it:
 *   - Microcode ROM (gcc -D flags from bytecode config)
 *   - Jump table (patched per-core at elaboration)
 *   - Compute unit instantiation (derived from bytecode config)
 *   - Java runtime (Const.java, JopInstr.java, module selection)
 *   - SpinalHDL Verilog (top-level ports, memory controller, I/O)
 *   - FPGA build (pin assignments from board data)
 *   - JOPizer (IMP_ASM/IMP_JAVA from bytecode config)
 */

// ==========================================================================
// Boot Mode
// ==========================================================================

sealed trait BootMode {
  def dirName: String
}
object BootMode {
  case object Serial extends BootMode     { val dirName = "serial" }
  case object Flash extends BootMode      { val dirName = "flash" }
  case object Simulation extends BootMode { val dirName = "simulation" }
}

// ==========================================================================
// JOP System — a processor cluster targeting memory on the assembly
// ==========================================================================

/**
 * A single JOP processor system (cluster of cores sharing memory).
 *
 * Most assemblies have one JopSystem. The Wukong dual-subsystem has two,
 * each using a different memory device.
 *
 * @param name           System name (for logging and artifact naming)
 * @param memory         Which memory device to use (by part name or role)
 * @param bootMode       Boot source (Serial, Flash, Simulation)
 * @param clkFreq        System clock frequency (after PLL)
 * @param cpuCnt         Number of CPU cores
 * @param coreConfig     Default configuration for all cores
 * @param perCoreConfigs Optional per-core override (heterogeneous cores).
 *                       Per-core configs with non-empty `devices` keep their
 *                       own devices; otherwise core 0 inherits system `devices`
 *                       and cores 1+ start with an empty device map.
 */
case class JopSystem(
  name: String,
  memory: String,
  bootMode: BootMode,
  clkFreq: HertzNumber,
  cpuCnt: Int = 1,
  coreConfig: JopCoreConfig = JopCoreConfig(),
  perCoreConfigs: Option[Seq[JopCoreConfig]] = None,
  devices: Map[String, DeviceInstance] = Map.empty,
  /** The PLLs this system's clocks come from, defined by the DESIGN and built
    * by its FPGA family (status item 173). None only where a DRAM PHY makes
    * the system clock (the A-E115FB's DDR2); no board declares a PLL. Usually one;
    * two where an output cannot share the system clock's VCO -- GMII's
    * 125 MHz beside 80 needs 2000 MHz, past Cyclone IV's 1300. A design asks
    * for clocks by ROLE, and each role comes from one output. */
  plls: Seq[PllDefinition] = Nil
) {
  require(cpuCnt >= 1, s"System '$name': cpuCnt must be at least 1")
  JopSystem.requireCores(cpuCnt)
  private def twice(xs: Seq[Any]) = xs.diff(xs.distinct).distinct
  require(twice(plls.flatMap(_.outputs.map(_.role))).isEmpty,
    s"System '$name': its PLLs give ${twice(plls.flatMap(_.outputs.map(_.role))).mkString(", ")} more than once")
  require(twice(plls.map(_.module)).isEmpty && twice(plls.map(_.instance)).isEmpty,
    s"System '$name': two PLLs share a module or an instance name: ${plls.map(p => p.module + "/" + p.instance)}")
  // clkFreq feeds the UART divider and the timers, so a PLL running the system
  // at another frequency detunes them -- which reads as a dead board.
  for (p <- plls; o <- p.outputs.find(_.role == PllRole.System))
    require(o.mhz * 1000000 == clkFreq.toBigDecimal,
      s"System '$name' is built for ${clkFreq.toBigDecimal / 1000000} MHz, " +
        s"but its PLL ${p.module} makes the system clock ${o.mhz} MHz")
  // Two of a type whose Java is written for one were refused by Const.java
  // alone until 2026-12-26, after the RTL was built.
  for (cc <- coreConfigs) jop.io.DeviceTypes.checkSeveral(cc.effectiveDevices)
  perCoreConfigs.foreach(pcc =>
    require(pcc.length == cpuCnt,
      s"System '$name': perCoreConfigs length (${pcc.length}) must match cpuCnt ($cpuCnt)"))

  /** The board's device the console is on. */
  def consolePart: Option[String] = devices.values.find(_.deviceType == DeviceType.Uart).flatMap(_.devicePart)

  /** This system at `mhz`, its PLLs with it (`PllDefinition.atSystemClock`).
    * A preset derived at another clock -- `ep4cgx150Smp(8, 50)` -- would
    * otherwise keep its base's PLL and fail the check above. */
  def atClock(mhz: Int): JopSystem = copy(clkFreq = mhz MHz, plls = plls.map(_.atSystemClock(mhz)))

  // --- Derived paths from boot mode ---
  // The layout itself lives in MicrocodePaths, which is the only place it is
  // written down; see the note there on the simulation asymmetry.
  def romPath: String = MicrocodePaths.rom(bootMode)
  def ramPath: String = MicrocodePaths.ram(bootMode)

  def baseJumpTable: JumpTableInitData = bootMode match {
    case BootMode.Serial     => JumpTableInitData.serial
    case BootMode.Flash      => JumpTableInitData.flash
    case BootMode.Simulation => JumpTableInitData.simulation
  }

  // --- Derived: per-core configs with devices distributed ---
  // Core 0 inherits system `devices` (unless its config already has devices).
  // Cores 1+ start with empty devices (unless their config has explicit devices).
  def coreConfigs: Seq[JopCoreConfig] = {
    val base = perCoreConfigs.getOrElse(Seq.fill(cpuCnt)(coreConfig))
    base.zipWithIndex.map { case (cc, i) =>
      if (cc.devices.nonEmpty) cc
      else if (i == 0) cc.copy(devices = devices)
      else cc
    }
  }

  // --- Derived: union of all cores' needs ---
  def needsIntegerCompute: Boolean = coreConfigs.exists(_.needsIntegerCompute)
  def needsFloatCompute: Boolean = coreConfigs.exists(_.needsFloatCompute)

  // --- Resolved devices (union of all cores' devices) ---
  lazy val effectiveDevices: Map[String, DeviceInstance] =
    coreConfigs.flatMap(_.effectiveDevices).toMap

  // --- Per-core UART detection ---
  def hasPerCoreUart: Boolean = cpuCnt > 1 &&
    coreConfigs.drop(1).exists(_.effectiveDevices.values.exists(_.deviceType == DeviceType.Uart))

  // --- Device presence queries (single path via effectiveDevices) ---
  def hasDevice(dt: DeviceType): Boolean =
    effectiveDevices.values.exists(_.deviceType == dt)
  def ethGmii: Boolean =
    effectiveDevices.values.find(_.deviceType == DeviceType.Ethernet).exists(_.flag("gmii"))
  def phyDataWidth: Int = if (ethGmii || ethRgmii1000) 8 else 4
  /** RGMII pins: at 100 Mb/s through jop.io.Rgmii100 (the MAC in its 4-bit
    * mode), or at 1000 with `gigabit` (ethRgmii1000). */
  def ethRgmii: Boolean =
    effectiveDevices.values.find(_.deviceType == DeviceType.Ethernet).exists(_.flag("rgmii"))
  /** RGMII at 1000 Mb/s through jop.io.Rgmii1000 (the MAC in its 8-bit mode):
    * an Ethernet device with both `rgmii` and `gigabit`. */
  def ethRgmii1000: Boolean = ethRgmii &&
    effectiveDevices.values.find(_.deviceType == DeviceType.Ethernet).exists(_.flag("gigabit"))
}

// ==========================================================================
// JOP Config — top-level
// ==========================================================================

/**
 * Top-level configuration — assembly + one or more JOP systems.
 *
 * This is the single source of truth that drives the entire build chain:
 * microcode assembly, Java runtime generation, SpinalHDL elaboration,
 * FPGA synthesis, JOPizer, and FPGA testing.
 */
/** Turn on the IO_PERFCNT memory-stall counters for a whole config.
  *
  * A build-time switch rather than a preset variant: every board needs the same
  * measurement build, and duplicating four presets to flip one Boolean would
  * guarantee they drift. `JopTopVerilog <preset> perf` applies it.
  *
  * Off in every preset on purpose — eleven 32-bit counters are not free on a
  * marginal fit, and the XC7A100T closes at +0.001 ns.
  */
/** Move the UART onto a different board connector by swapping the device part.
  *
  * `JopTopVerilog <preset> uart=PICO_UART0` retargets without duplicating a
  * preset; `uart=<system>:<part>` retargets one system of a multi-system
  * design (`wukongDualIndependent uart=ddr3:CH340N`).
  *
  * The part is checked the way the constraint generators will use it
  * (`PinResolver.devicePins`): every signal the UART takes must resolve,
  * through the ASSEMBLY, to an FPGA ball. Any board's part qualifies -- the
  * Wukong's J11 adapter is a second board, and on a module + base board the
  * console is the base board's -- and a part that does not resolve is a hard
  * error rather than a silently unconnected UART. Until 2026-10-10 the check
  * was the FPGA board's devices only, which refused J11_UART; until
  * 2026-12-08 it was the part's NAME, which passed an LED and moved both
  * systems of a dual design onto one pair of balls (status item 105).
  */
object UartPartOverride {
  def apply(c: JopConfig, arg: String): JopConfig = {
    val (only, part) = arg.split(":", 2) match {
      case Array(sys, p) => (Some(sys), p)
      case _             => (None, arg)
    }
    val names = c.systems.map(_.name)
    only.foreach(s => require(names.contains(s),
      s"uart=$arg: this design has no system '$s'; its systems are ${names.mkString(", ")}"))
    def targeted(sys: JopSystem) = only.forall(_ == sys.name)
    def uarts(sys: JopSystem) = sys.devices.values.filter(_.deviceType == DeviceType.Uart).toSeq

    // The balls `p` gives UART `d`, if every signal `d` takes resolves.
    def balls(p: String, d: DeviceInstance): Option[Set[String]] = {
      val mapping = c.assembly.pinMapping(p)
      val signals = JopPorts.uart(d.params).flatMap(_.signals).toSet
      if (signals.nonEmpty && signals.forall(mapping.contains)) Some(signals.map(mapping)) else None
    }
    val moved = c.systems.filter(targeted).flatMap(uarts)
    require(moved.nonEmpty, s"uart=$arg: ${only.getOrElse("this design")} has no UART to move")
    for (d <- moved) require(balls(part, d).isDefined, {
      val usable = c.assembly.allDevices.map(_.part).distinct.filter(p => balls(p, d).isDefined)
      s"uart=$arg: '$part' is no UART on assembly ${c.assembly.name} -- its " +
        s"${JopPorts.uart(d.params).flatMap(_.signals).sorted.mkString(" and ")} must reach FPGA balls; " +
        s"parts that do: ${usable.mkString(", ")}"
    })

    val out = c.copy(systems = c.systems.map { sys =>
      if (!targeted(sys)) sys
      else {
        def on(cc: JopCoreConfig) = cc.copy(devices = cc.devices.map {
          case (k, d) if d.deviceType == DeviceType.Uart => k -> d.copy(devicePart = Some(part))
          case other => other
        })
        sys.copy(
          devices = sys.devices.map {
            case (k, d) if d.deviceType == DeviceType.Uart => k -> d.copy(devicePart = Some(part))
            case other => other
          },
          coreConfig = on(sys.coreConfig),
          perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
      }
    })

    // Two systems' consoles cannot share balls, whatever their parts are
    // called: PICO_UART0 reaches the Wukong's J11 header, where J11_UART is.
    val used = out.systems.map(s =>
      s.name -> uarts(s).flatMap(d => d.devicePart.flatMap(p => balls(p, d))).flatten.toSet)
    for (Seq((a, ba), (b, bb)) <- used.combinations(2); shared = ba intersect bb)
      require(shared.isEmpty,
        s"uart=$arg puts systems $a and $b on the same balls (${shared.toSeq.sorted.mkString(", ")}); " +
          s"move one system's console with uart=<system>:<part>")
    out
  }
}

/** Change the console baud without duplicating a preset.
  *
  * `JopTopVerilog <preset> baud=1000000`. The rate lives in the UART
  * DeviceInstance's `baudRate` param and defaults to 2,000,000, so until now
  * trying another rate meant a new preset -- and the console tooling reads the
  * rate the BUILD recorded (status item 70), so an override here reaches
  * console.mk and the summary for free.
  *
  * Added 2026-09-23 to test whether the mid-line UART corruption on the 75 MHz
  * SMP SDR build is the FRACTIONAL baud divider: 2 Mbaud is 37.5 clocks at
  * 75 MHz, 1 Mbaud is exactly 75.0. Same design, same board, one number.
  */
object BaudOverride {
  def apply(c: JopConfig, baud: Int): JopConfig = {
    require(baud > 0, s"baud must be positive, got $baud")
    c.copy(systems = c.systems.map { sys =>
      def onDev(d: DeviceInstance) =
        if (d.deviceType == DeviceType.Uart) d.copy(params = d.params + ("baudRate" -> baud)) else d
      def on(cc: JopCoreConfig) = cc.copy(devices = cc.devices.map { case (k, d) => k -> onDev(d) })
      sys.copy(
        devices = sys.devices.map { case (k, d) => k -> onDev(d) },
        coreConfig = on(sys.coreConfig),
        perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

object PerfCountersOverride {
  def apply(c: JopConfig): JopConfig = c.copy(systems = c.systems.map { sys =>
    def on(cc: JopCoreConfig) = cc.copy(memConfig = cc.memConfig.copy(hasPerfCounters = true))
    sys.copy(
      coreConfig = on(sys.coreConfig),
      perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
  })
}

/** Method cache geometry override: `mcache=<jpcWidth>/<blockBits>`.
  *
  * Exists so item 51's sweep result can be built on hardware without hand-
  * editing a preset. The geometry is
  *   size  = 1 << jpcWidth bytes,  blocks = 1 << blockBits,
  *   blockWords = 1 << (jpcWidth - 2 - blockBits)
  * and the sweep found FRAGMENTATION dominates: at 2 KB the 32-word block
  * costs Kfl 34.8 % and UdpIp 23.2 % miss, while 4 KB with 32 blocks takes
  * both to ~0.1-0.6 %. `12/5` is that point; `12/6` goes further at twice the
  * comparators. JopCoreConfig validates the combination.
  */
/** The stack cache's burst (`JopMemoryConfig.stackBurstLen`) for a design that names
  * none (status item 228). Eight words: a line of the L2 on DDR2, two on DDR3, and a
  * line is written whole without being read first. On SDRAM it is as long as the
  * other cores should wait. */
object StackBurst {
  def of(memory: MemoryType): Int = if (memory == MemoryType.BRAM) 0 else 8
}

/** Build-time override for the DRAM L2 size, so a sweep needs no preset edit:
  * `JopTopVerilog auSerial l2sets=256`. Sets must be a power of two.
  *
  * 1 does NOT elaborate -- log2Up(1) = 0 against a 1-bit index gives
  * "Vec address width mismatch: lruArray". 2 is the practical floor. */
object L2SetsOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val n = spec.toInt
    require(n >= 2 && (n & (n - 1)) == 0,
      s"l2sets=$spec must be a power of two and at least 2 (1 does not elaborate)")
    c.requireDramL2(s"l2sets=$spec")
    c.copy(systems = c.systems.map { sys =>
      def on(cc: JopCoreConfig) = cc.copy(memConfig = cc.memConfig.copy(l2SetCount = Some(n)))
      sys.copy(coreConfig = on(sys.coreConfig),
               perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

/** Bytecode implementation override: `bc=<key>:<impl>[,<key>:<impl>...]`,
  * e.g. `bc=double:java` or `bc=double:java,float:java`.
  *
  * Exists because the method cache's real competitor for LUTs is the compute
  * units, not the core count, and that trade could not be explored without
  * hand-editing a preset. Per-core costs measured on this part
  * (`docs/analysis/wukong-utilization-sweep.md`): DCU 4,961 LUTs, FCU 1,788,
  * LCU 1,452 -- against ~850 per core to take the method cache from 16 to 64
  * blocks. CUs are PER CORE, so at four cores dropping the DCU frees ~19,800
  * LUTs and buys the 64-block geometry nearly six times over.
  *
  * Merged ON TOP of the preset's map, and `BytecodeConfig.resolve` ranks
  * name > group > "*", so `bc=double:java` demotes just that group on a preset
  * built with `"*" -> "hw"`. Keys are validated there.
  *
  * NOT free: microcode fallbacks are unevenly covered (item 18 -- `lmul_sw`
  * went years unexecuted with a `require` checking the wrong predicate), so a
  * build that drops a CU needs the JVM suite run against it, not just a fit.
  */
object BytecodesOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val pairs = spec.split(",").filter(_.nonEmpty).map { p =>
      val kv = p.split(":")
      require(kv.length == 2, s"bc=$spec: each entry must be <key>:<impl>, e.g. double:java")
      kv(0) -> kv(1)
    }.toMap
    require(pairs.nonEmpty, s"bc=$spec set no bytecodes")
    c.copy(systems = c.systems.map { sys =>
      def on(cc: JopCoreConfig) = cc.copy(bytecodes = cc.bytecodes ++ pairs)
      sys.copy(coreConfig = on(sys.coreConfig),
               perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

/** Method-size limit override: `methodmax=<bytes>`.
  *
  * Lowers the linker's limit below what this hardware could run, so the image
  * also executes on a smaller-cache target. See
  * `JopCoreConfig.methodMaxSizeOverride`. Status item 137.
  */
object MethodMaxOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val bytes = spec.toInt
    require(bytes > 0 && bytes % 4 == 0, s"methodmax=$spec must be a positive multiple of 4 bytes")
    c.copy(systems = c.systems.map { sys =>
      def on(cc: JopCoreConfig) = cc.copy(methodMaxSizeOverride = Some(bytes))
      sys.copy(coreConfig = on(sys.coreConfig),
               perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

/** Stack RAM size override for a core with no stack cache:
  * `stack=<words>[/<margin>]`, words a power of two from 256 to 65536.
  * Sets `ramWidth`; the margin above the overflow threshold defaults to
  * JopCoreConfig's (64 from 512 words up -- item 197). */
object StackOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val parts = spec.split("/")
    val words = parts(0).toInt
    require(words >= 256 && words <= 65536 && Integer.bitCount(words) == 1,
      s"stack=$spec: words must be a power of two from 256 to 65536")
    require(c.systems.exists(!c.effectiveUseStackCache(_)), s"stack=$spec sets the size of a stack that is all " +
      s"on the chip, and ${c.designName}'s is behind a stack cache: stackcache=<words> sets that")
    val rw = Integer.numberOfTrailingZeros(words)
    val margin = parts.lift(1).map(_.toInt)
    c.copy(systems = c.systems.map { sys =>
      def on(cc: JopCoreConfig) = cc.copy(ramWidth = rw, stackOverflowMarginOverride = margin)
      sys.copy(coreConfig = on(sys.coreConfig),
               perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

/** A stack cache, and the size of the stack behind it: `stackcache=<words>`, a
  * power of two from 1024 (status item 227). Each core gets that much of main
  * memory, 8,192 words if nothing says otherwise. A design that has the cache
  * without asking takes the size; one that can have it if it asks gets both;
  * one that cannot refuses. An RtThread keeps room for a whole stack, so each
  * costs this much heap as well. */
object StackCacheOverride {
  /** 32 MB per core: a bound on the pointer's width, not on a memory. */
  val MaxWords: Int = 1 << 23

  def apply(c: JopConfig, spec: String): JopConfig = {
    val words = spec.toIntOption.getOrElse(0)
    require(words >= 1024 && words <= MaxWords && Integer.bitCount(words) == 1,
      s"stackcache=$spec: words must be a power of two from 1024 to $MaxWords")
    val asked = c.copy(systems = c.systems.map(sys => PresetSwitches.onCores(sys)(cc => cc.copy(
      useStackCache = true, memConfig = cc.memConfig.copy(stackRegionWordsPerCore = words)))))
    val having = asked.systems.filter(asked.effectiveUseStackCache)
    require(having.nonEmpty, s"stackcache=$spec: ${c.designName} can have no stack cache, by its memory and " +
      "its core count (JopConfig.effectiveUseStackCache)")
    for (s <- having)
      require(2L * s.cpuCnt * words <= asked.effectiveMemWords(s), s"stackcache=$spec: ${s.cpuCnt} such stacks " +
        s"are more than half of the memory of system '${s.name}', ${asked.effectiveMemWords(s)} words")
    asked
  }
}

/** `debug`, `debug=<breakpoints>` or `debug=<part>`: what a Java debugger needs,
  * `jop debug` on a board (status item 224, step 5.6; jop.debug). It shares the
  * line of the console, so a system has to have one; or it has a line of its own,
  * the device `part` of the board (status item 242), and the console is left alone. */
object DebugOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val part = if (spec.isEmpty || spec.toIntOption.nonEmpty) None else Some(spec)
    val breakpoints = spec.toIntOption.getOrElse(jop.debug.DebugConfig().breakpoints)
    require(breakpoints >= 1 && breakpoints <= 8, s"debug=$spec: breakpoints are 1 to 8")
    for (s <- c.resolvedSystems) {
      val uarts = s.effectiveDevices.values.count(_.deviceType == DeviceType.Uart)
      require(uarts == 1, s"debug: the debugger shares the console's UART, and system '${s.name}' of " +
        s"${c.designName} has " + (if (uarts == 0) "none" else s"$uarts UARTs"))
    }
    for (p <- part) {
      require(c.systems.size == 1, s"debug=$p: ${c.designName} has ${c.systems.size} systems, and one line can be only one's")
      def balls(p: String, second: Boolean): Set[String] = {
        val mapping = c.assembly.pinMapping(p)
        val signals = JopPorts.debugLine(second).flatMap(_.signals)
        if (signals.forall(mapping.contains)) signals.map(mapping).toSet else Set.empty
      }
      val console = c.systems.head.consolePart
      val taken = console.toSet[String].flatMap(balls(_, second = false))
      def free(p: String) = { val b = balls(p, console.contains(p)); b.nonEmpty && (b intersect taken).isEmpty }
      require(free(p), {
        val usable = c.assembly.allDevices.map(_.part).distinct.filter(free)
        s"debug=$p: " + (if (balls(p, second = false).nonEmpty) s"$p is the console's line" else s"${c.assembly.name} has no serial line $p") +
          "; lines the debugger can have: " + (if (usable.isEmpty) "none, so `debug` alone, which shares the console's" else usable.mkString(", "))
      })
    }
    c.copy(systems = c.systems.map(sys => PresetSwitches.onCores(sys)(_.copy(
      debug = Some(jop.debug.DebugConfig(breakpoints = breakpoints, console = part.isEmpty, part = part))))))
  }
}

/** `xadc`: the FPGA's temperature and supply voltages, as a device (status item
  * 238). A design that has it already is left as it is. */
object XadcOverride {
  def apply(c: JopConfig): JopConfig = {
    require(c.systems.size == 1, s"xadc: ${c.designName} has ${c.systems.size} systems, and nothing says which has the sensor")
    c.copy(systems = c.systems.map(s =>
      if (s.effectiveDevices.values.exists(_.deviceType == DeviceType.Xadc)) s
      else s.copy(devices = s.devices + ("xadc" -> DeviceInstance(DeviceType.Xadc)))))
  }
}

object MCacheOverride {
  def apply(c: JopConfig, spec: String): JopConfig = {
    val parts = spec.split("/")
    require(parts.length == 2, s"mcache=$spec must be <jpcWidth>/<blockBits>, e.g. mcache=12/5")
    val (jw, bb) = (parts(0).toInt, parts(1).toInt)
    c.copy(systems = c.systems.map { sys =>
      def on(cc: JopCoreConfig) = cc.copy(jpcWidth = jw, blockBits = bb, fixedMethodCache = true)
      sys.copy(coreConfig = on(sys.coreConfig),
               perCoreConfigs = sys.perCoreConfigs.map(_.map(on)))
    })
  }
}

/** A board reset input: top-level port, FPGA pin, and how it is wired. */
case class ResetInput(port: String, pin: String, activeLow: Boolean)

case class JopConfig(
  assembly: SystemAssembly,
  systems: Seq[JopSystem],
  /** DDR3 memory-clock profile, for boards whose system clock is MIG's ui_clk.
    * None everywhere else. See MigProfile for why this is an enum of measured
    * points rather than a frequency parameter. */
  migProfile: Option[MigProfile] = None,
  /** The board clock this configuration takes in -- see BoardDesign. Named
    * only on an assembly that offers several (the A-E115FB). */
  override val clockName: Option[String] = None
) extends BoardDesign {
  require(systems.nonEmpty, "At least one JopSystem required")
  // One clock input today: a system's PLL takes the clock the design takes in.
  for (s <- systems; p <- s.plls)
    require(p.reference == inputClock.name,
      s"System '${s.name}': its PLL ${p.module} takes ${p.reference}, but the design takes in " +
        s"${inputClock.name}; a PLL on another board clock needs a second clock input, " +
        "which the generated top does not have yet")

  override def plls: Seq[PllDefinition] = systems.flatMap(_.plls)

  override def debugLine: Option[(String, Seq[hw.binding.PortRequest])] = for {
    s    <- systems.headOption
    part <- s.coreConfig.debug.flatMap(_.part)
  } yield part -> JopPorts.debugLine(second = s.consolePart.contains(part))

  // Every PLL is instantiated in one top and generated into one ip/, so names
  // are unique across systems as well as within one (the Wukong's dual).
  private def twice(xs: Seq[String]) = xs.diff(xs.distinct).distinct
  require(twice(plls.map(_.module)).isEmpty && twice(plls.map(_.instance)).isEmpty,
    s"Two of the design's PLLs share a module or an instance name: ${plls.map(p => p.module + "/" + p.instance)}")

  // MIG dictates its input clock from a table (MigProfile) and silently retunes
  // a mismatch, so the memory clock -- and ui_clk, the DDR3 system clock --
  // lands off target while the build stays clean. The PLL feeding it must make
  // what this design's profile demands.
  private def migDemands = migProfile.getOrElse(MigProfile.Ddr3_400)
  for (s <- systems; p <- s.plls; o <- p.outputs if o.role == PllRole.MigSys)
    require(o.mhz == BigDecimal(migDemands.migInputMhz),
      s"System '${s.name}': its PLL ${p.module} feeds MIG ${o.mhz} MHz, but MIG profile " +
        s"${migDemands.name} demands ${migDemands.migInputMhz} MHz (MigProfile)")

  // --- Single-system convenience ---
  def system: JopSystem = {
    require(systems.length == 1,
      s"Use .systems for multi-system configs (have ${systems.length} systems)")
    resolvedSystems.head
  }

  /** Systems with useSyncRam and memoryStyle auto-resolved from FPGA family.
    *
    * useSyncRam: always true — readAsync emits ram_style=distributed, preventing
    * BRAM inference.  readSync with write-bypass works on all targets.
    *
    * memoryStyle: AlteraLpm for Altera (lpm_rom/lpm_ram_dp BlackBox with .mif),
    * Generic for others.  MAX10 requires AlteraLpm because its inference engine
    * does not support MIF initialization from $readmemb.  Cyclone IV inference
    * works but AlteraLpm is more robust and matches proven jopmin approach. */
  /**
   * Does this system get a stack cache? THE ONE PLACE THAT DECIDES.
   *
   * `JopCoreConfig.useStackCache` is the preset's wish; this is what is
   * actually built. It used to live only inside `JopTop` (item 130: JopTop
   * silently overrides preset fields), which meant nothing outside elaboration
   * could find out -- and `ConstGenerator` needs to know, because on a cached
   * config the collector must read another core's stack from its spill region
   * rather than through the cross-core root port (item 133).
   *
   * Duplicating the predicate in the generator was the alternative, and it is
   * exactly the drift item 130 is about.
   */
  def effectiveUseStackCache(sys: JopSystem): Boolean = {
    val mt = resolveMemory(sys).map(_.memType)
    // The FPGA's board: whether the stack cache fits is a property of the FPGA
    // (it was boards.head, which is the same board in every assembly that
    // predates the module/base-board split).
    val board = assembly.fpgaBoard
    (mt.contains(MemoryType.SDRAM_DDR3) && sys.cpuCnt == 1) ||
    // DDR2: only if the preset asks (status item 227), and with one core, as
    // DDR3. The A-E115FB's presets do not: they were measured without it.
    (mt.contains(MemoryType.SDRAM_DDR2) && sys.cpuCnt == 1 && sys.coreConfig.useStackCache) ||
    // SDR: the board's setting is the default, and a preset may ask for it
    // (status item 67; no shipped EP4CGX150 preset does -- it costs that
    // board its 80 MHz margin). Nothing turns it OFF on a board that has it.
    (mt.contains(MemoryType.SDRAM_SDR) &&
      (JopBoardSettings.of(board).useStackCache || sys.coreConfig.useStackCache))
  }

  /**
   * Words of spill region per core, as BUILT: the preset's own
   * `stackRegionWordsPerCore`, or 8,192 if it states none, wherever there is a
   * stack cache, and none where there is not. (Until status item 227 it was
   * 8,192 whatever the preset stated.)
   */
  def effectiveStackRegionWords(sys: JopSystem): Int =
    builtCoreConfig(sys, sys.coreConfig).memConfig.stackRegionWordsPerCore

  /**
   * The core config a system is actually BUILT with — `JopTop`'s override block
   * (item 130), moved to where everything else can see it.
   *
   * The `effective*` helpers above answered one field each, and a field-at-a-
   * time answer is only as good as the reader's memory of the other branches:
   * `effectiveMemWords` took the size from the memory DEVICE whenever one
   * resolved, while `JopTop` takes it from the device on the DDR paths ONLY —
   * an SDR system keeps the preset's `mainMemSize` however large the chip is.
   * The Wukong carries 32 MB and JOP uses 8, so `STACK_SPILL_BASE` came out at
   * word 8,380,416 while the RTL spilled to 2,088,960: a collector reading a
   * halted core's stack would have read words nothing ever wrote. It is
   * recorded two dozen lines down this same file and still went wrong, which is
   * the argument for one function rather than three.
   *
   * `bramMemSize` is JopTop's own constructor parameter, not a config field, so
   * a caller outside elaboration cannot know it; BRAM keeps the preset's value
   * instead. No BRAM system has a stack cache, so the spill geometry is
   * unaffected either way.
   */
  def builtCoreConfig(sys: JopSystem, cc: JopCoreConfig,
                      bramMemSize: Option[Int] = None): JopCoreConfig = {
    // The system's, not `cc`'s: the cores' regions lie side by side, so they
    // have to be of one size.
    val stackWords =
      if (!effectiveUseStackCache(sys)) 0
      else Some(sys.coreConfig.memConfig.stackRegionWordsPerCore).filter(_ > 0).getOrElse(8192)
    val md = resolveMemory(sys)
    val mt = builtMemType(sys)
    val isDdr = mt == MemoryType.SDRAM_DDR3 || mt == MemoryType.SDRAM_DDR2
    val isSdr = mt == MemoryType.SDRAM_SDR
    val isBram = mt == MemoryType.BRAM
    val burstLen = if (sys.cpuCnt > 1 && isSdr) 4 else 0
    // A core's command ready from a register -- a skid buffer per core in front
    // of the arbiter (status item 41) -- WHERE IT IS MEASURED TO HELP AND
    // VERIFIED ON THE BOARD, and nowhere else (owner's decision, 2026-12-13):
    // the A-E115FB's DDR2 SMP builds (4 cores meet at 5/5 seeds) and the
    // Wukong's DRAM SMP builds (`wukongSdrSmp 4 75`, `wukongDdr3SmpMshr 8 4`
    // went from missing to meeting; SmpGcTest on the board). Behaviour-neutral
    // -- the arbiter sees the same commands on the same cycles -- but on the
    // EP4CGX150 `ep4cgx150Smp 4` missed at one fitter seed of four with it
    // (-0.306 against +0.079), and the CYC5000 gained nothing: both unchanged.
    val stackBurst: Option[Int] =
      if (!effectiveUseStackCache(sys)) None
      else sys.coreConfig.memConfig.stackBurstLen.orElse(Some(StackBurst.of(mt)))
    val registerCmdReady = sys.cpuCnt > 1 && !isBram &&
      (mt == MemoryType.SDRAM_DDR2 || JopBoardSettings.of(assembly.fpgaBoard).registerSdrCmdReady)
    val memConfig =
      if (isDdr) cc.memConfig.copy(
        addressWidth = log2Up((md.get.sizeBytes / 4).toInt) + 2,
        mainMemSize = md.get.sizeBytes,
        burstLen = burstLen,
        // RESERVE ONLY IF THE CACHE IS ACTUALLY ENABLED. This was an
        // unconditional 8192 while the enable is gated
        // (`effectiveUseStackCache`), so a
        // config with no stack cache still lost 8192 words of heap PER CORE --
        // `usableMemWords` subtracts the reservation either way.
        //
        //   DDR2 A-E115FB   reserved 8192, enabled no   ->  32 KB lost
        //   DDR3 1 core     reserved 8192, enabled yes  ->  none
        //   DDR3 N cores    reserved 8192*N, enabled no ->  N * 32 KB lost
        //
        // wukongDdr3Smp-6 lost 192 KB; an 8-core build 256 KB. The SDR branch
        // below always gated both on one predicate and so could not drift --
        // this gives the DDR branch the same property.
        stackRegionWordsPerCore = stackWords,
        stackBurstLen = stackBurst,
        registerCmdReady = registerCmdReady)
      else if (isBram) cc.memConfig.copy(
        mainMemSize = bramMemSize.map(BigInt(_)).getOrElse(cc.memConfig.mainMemSize),
        burstLen = 0)
      else cc.memConfig.copy(
        burstLen = burstLen,
        registerCmdReady = registerCmdReady,
        // The spill region follows the DECISION, as in the DDR branch, not the
        // board's default: a preset that asks for the cache gets its region.
        stackRegionWordsPerCore = stackWords,
        stackBurstLen = stackBurst)
    cc.copy(memConfig = memConfig, useStackCache = effectiveUseStackCache(sys), ioBases = ioAddressMap)
  }

  /** This design with its system `name` before the others, for a program that is to run on that
    * one (status item 247): the constants a program has, and its simulation, are the first
    * system's. It is not for the FPGA, where both are what they were; and the I/O
    * addresses are the same, which are allocated over all of them. */
  def forSystem(name: String): JopConfig = {
    val (chosen, others) = systems.partition(_.name == name)
    require(chosen.size == 1, s"the design has no system $name; it has ${systems.map(_.name).mkString(", ")}")
    copy(systems = chosen ++ others)
  }

  /** The build's one I/O allocation, over every system's devices: what every
    * built core places its devices by and Const.java is written from (status
    * item 122). */
  lazy val ioAddressMap: Map[String, Int] =
    jop.io.IoAddressAllocator.addressMap(systems.map(_.effectiveDevices))

  /** Main memory in WORDS, as built. Derived from [[builtCoreConfig]] so it
    * cannot disagree with what elaborates. Item 130. */
  def effectiveMemWords(sys: JopSystem): Int =
    (builtCoreConfig(sys, sys.coreConfig).memConfig.mainMemSize / 4).toInt

  lazy val resolvedSystems: Seq[JopSystem] = {
    val needsSync = true
    def resolveCore(mode: BootMode)(cc: JopCoreConfig): JopCoreConfig = {
      val r1 = cc.useSyncRam match {
        case Some(_) => cc
        case None    => cc.copy(useSyncRam = Some(needsSync))
      }
      // THE MICROCODE VARIANT IS THE BOOT MODE'S (status item 124). An LPM
      // memory loads the .mif its path names, whatever the .dat says, so the
      // path is DERIVED here for every LPM core -- including one that already
      // carries a path. `config.system` returns the RESOLVED system, and the
      // idiom `c.copy(systems = Seq(c.system.copy(bootMode = ...)))` (the JVM
      // test harness uses it) would otherwise carry the old mode's path into
      // the new design.
      r1.memoryStyle match {
        case Some(_: MemoryStyle.AlteraLpm) =>
          r1.copy(memoryStyle = Some(MemoryStyle.AlteraLpm(MicrocodePaths.mifDirFromQuartus(mode))))
        case Some(_) => r1
        case None    => r1.copy(memoryStyle = Some(MemoryStyle.of(fpgaFamily, mode)))
      }
    }
    // THE METHOD CACHE STEPS DOWN WITH THE CORE COUNT where the board says so
    // (status item 53). Only the DEFAULT geometry is replaced: one a preset or
    // `mcache=` chose stays, so the rule cannot overrule a decision.
    val dflt = JopCoreConfig()
    def methodCache(sys: JopSystem)(cc: JopCoreConfig): JopCoreConfig =
      JopBoardSettings.of(assembly.fpgaBoard).smpMethodCache match {
        case Some(r) if sys.cpuCnt >= r.fromCores && !cc.fixedMethodCache &&
                        cc.jpcWidth == dflt.jpcWidth && cc.blockBits == dflt.blockBits =>
          cc.copy(jpcWidth = r.jpcWidth, blockBits = r.blockBits)
        case _ => cc
      }
    systems.map { sys =>
      val core = resolveCore(sys.bootMode) _ andThen methodCache(sys)
      val resolved = core(sys.coreConfig)
      val resolvedPerCore = sys.perCoreConfigs.map(_.map(core))
      sys.copy(coreConfig = resolved, perCoreConfigs = resolvedPerCore)
    }
  }

  // --- Validation ---

  // Each system's memory must exist on the assembly (by part name or role), or be "bram"
  systems.foreach { sys =>
    require(
      sys.memory == "bram" ||
      assembly.findDevice(sys.memory).isDefined ||
      assembly.findDeviceByRole(sys.memory).isDefined,
      s"System '${sys.name}' references memory '${sys.memory}' " +
      s"but assembly '${assembly.name}' has no such device or role")
  }

  // Each device's devicePart must exist on the assembly (when specified)
  systems.foreach { sys =>
    sys.effectiveDevices.foreach { case (name, inst) =>
      inst.devicePart.foreach { part =>
        require(assembly.findDevice(part).isDefined,
          s"System '${sys.name}' device '$name' references part " +
          s"'$part' but assembly '${assembly.name}' has none")
      }
      inst.deviceType.refusalOn(fpgaFamily).foreach { why =>
        throw new IllegalArgumentException(
          s"System '${sys.name}' device '$name' (${inst.deviceType.key}) cannot be on ${fpgaFamily}: $why")
      }
    }
  }

  /** The board reset INPUT: which port exists, on which pin, at what polarity.
    *
    * ONE definition, used by `JopTop` to decide whether to declare the port and
    * how to interpret it, and by `XdcGenerator`/`QsfGenerator` to constrain it.
    * Before this it was a private predicate inside `JopTop` plus a hardcoded
    * port name in `XdcGenerator` plus nothing at all in `QsfGenerator` — which
    * is why the generated QSF silently omitted the EP4CGX150's reset button
    * (item 57).
    *
    * The two families differ and both are captured here:
    *
    *  - **Xilinx** tops already carry `resetn`, SpinalHDL's default clock-domain
    *    reset, which reaches the core by unlocking the clock wizard. There is
    *    never a second port; the button is constrained onto that one.
    *  - **Everyone else** gets an explicit `reset_n` port, and only when the
    *    board actually maps a SWITCH "reset" pin. Adding it unconditionally
    *    would give every board a top-level input with nowhere to go.
    *
    * NOT YET AVAILABLE ON DDR2/DDR3, and that is an RTL limit rather than a
    * config one: those paths build their resets per memory controller
    * (`ddr2RuntimeReset`, `ddr3RuntimeReset` in `JopTop`) and deliberately do
    * not reset the MIG, so calibration survives. Wiring a button into them is
    * real work, not a flag. Boards with a spare switch — the A-E115FB has
    * one — stay without a reset button until that is done.
    */
  def resetInput: Option[ResetInput] = {
    val pin = jop.generate.PinResolver.resetFpgaPin(assembly)
    val activeLow = assembly.resetActiveLow
    if (fpgaFamily.manufacturer == Manufacturer.Xilinx) {
      // Always present: it is the clock domain's own reset.
      pin.map(ResetInput("resetn", _, activeLow))
    } else {
      val singleSystem = systems.length == 1
      val mem = if (singleSystem) resolveMemory(system).map(_.memType) else None
      val dramReset = mem.contains(MemoryType.SDRAM_DDR3) || mem.contains(MemoryType.SDRAM_DDR2)
      if (singleSystem && !dramReset) pin.map(ResetInput("reset_n", _, activeLow))
      // The DRAM tops have no reset BUTTON, but they do have a reset PORT, and
      // those are different things. `ddr2Ctl.io.global_reset_n` is driven from
      // `ClockDomain.current.readResetWire`, which SpinalHDL materialises as a
      // top-level `reset` input -- so the port exists whether or not anyone
      // wired a button to it, and leaving it out of the .qsf does not omit a
      // feature, it leaves a REQUIRED INPUT unassigned for the fitter to place
      // wherever it likes. That is the same defect as the EP4CGX150's floating
      // SW1 (item 57), which this generator was written to fix.
      //
      // The port is `reset`, not `reset_n`: SpinalHDL names it, not us.
      // POLARITY IS NOT SETTLED HERE and this does not attempt to settle it --
      // `activeLow` is carried but the .qsf consumes only pin and port, so this
      // changes no behaviour beyond giving the port the pin that the
      // hand-written jop_ddr2.qsf gave it, on a board that ran DoAll 66/66 and
      // a 537k-round GC soak with exactly that assignment.
      else if (singleSystem && dramReset) pin.map(ResetInput("reset", _, activeLow))
      else None
    }
  }

  // --- Derived from physical assembly ---
  def fpga: FpgaDevice = assembly.fpga
  def fpgaFamily: FpgaFamily = assembly.fpgaFamily

  /** Resolve the memory device for a system */
  def resolveMemory(sys: JopSystem): Option[MemoryDevice] = {
    val bd = assembly.findDevice(sys.memory)
      .orElse(assembly.findDeviceByRole(sys.memory))
    bd.flatMap(d => MemoryDevice.byName(d.part))
  }

  /**
   * A system's memory type as BUILT. A system with no memory device is on-chip
   * BRAM -- validation admits a missing device only as `memory = "bram"`.
   *
   * `JopTop`, `JopTopVerilog` and `builtCoreConfig` each wrote this rule out,
   * and `builtCoreConfig` wrote it wrong: it asked whether the resolved
   * device's type was BRAM, and no device's is, so every BRAM system was built
   * by the SDR branch (item 176). That kept the preset's size whatever BRAM
   * `JopTop` instantiated, and on the Wukong, whose SDR builds have a stack
   * cache, reserved a spill region: `IO_MEM_SIZE` read 8192 of a 64 KB BRAM's
   * 16,384 words, and `JopTopBramSim`'s 12,523-word image never got past
   * `GC.init`. BramBuildTest holds every BRAM preset to this answer.
   */
  def builtMemType(sys: JopSystem): MemoryType =
    resolveMemory(sys).map(_.memType).getOrElse(MemoryType.BRAM)

  /** Refuse `switch`, which sizes the DRAM L2, on a design that has none: it
    * changed nothing there and did not say so (status item 234). */
  private[config] def requireDramL2(switch: String): Unit =
    require(systems.map(builtMemType).exists(t => t == MemoryType.SDRAM_DDR3 || t == MemoryType.SDRAM_DDR2),
      s"$switch: $designName has no DRAM L2 -- only a DDR3 or DDR2 system has one")

  /** Resolve the board device entry for a system's memory */
  def resolveBoardDevice(sys: JopSystem): Option[BoardDevice] =
    assembly.findDevice(sys.memory)
      .orElse(assembly.findDeviceByRole(sys.memory))

  /** All memory types used across all systems */
  def memoryTypes: Seq[MemoryType] =
    systems.flatMap(sys => resolveMemory(sys).map(_.memType)).distinct

  /** Entity name derived from JOP's settings for the board (JopBoardSettings:
    * entityTag, entitySuffix) and the memory type */
  // --- BoardDesign ---------------------------------------------------------
  // Every one of these was already computed at the point of use inside a
  // generator; naming them here is what lets a non-JOP design supply them too.
  def designName: String = systems.map(_.name).mkString(" and ")
  def devices: Map[String, DeviceInstance] = system.effectiveDevices
  def memType: Option[MemoryType] = resolveMemory(system).map(_.memType)
  def usesSdr: Boolean =
    systems.exists(s => resolveMemory(s).exists(_.memType == MemoryType.SDRAM_SDR))

  def entityName: String = {
    val settings = JopBoardSettings.of(assembly.fpgaBoard)
    if (systems.length > 1) {
      // Multi-system: JopDual<suffix>Top
      s"JopDual${settings.entitySuffix}Top"
    } else {
      val sys = systems.head
      val smp = if (sys.cpuCnt >= 2) "Smp" else ""
      val platform = if (settings.entityTag.nonEmpty) {
        settings.entityTag
      } else {
        val memPart =
          if (memoryTypes.contains(MemoryType.SDRAM_DDR3)) "Ddr3"
          else if (memoryTypes.contains(MemoryType.SDRAM_DDR2)) "Ddr2"
          else if (memoryTypes.contains(MemoryType.SDRAM_SDR)) "Sdram"
          else if (sys.bootMode == BootMode.Serial) "BramSerial"
          else "Bram"
        memPart + settings.entitySuffix
      }
      s"Jop${smp}${platform}Top"
    }
  }
}

// ==========================================================================
// Presets — builder pattern with copy()
// ==========================================================================

object JopConfig {

  // ========================================================================
  // The presets are data files, presets/<assembly>/<name>.toml (status item 220, step
  // 3.2.4); until 2026-12-25 they were defined here. What stays: the PLL
  // builders tests and sims use, and the configurations that are not presets
  // -- simulation, auMinimal, wukongDual, wukongBramFull -- which tests and
  // sims build on.
  // ========================================================================

  /** EP4CGX150 single-core, the primary board's default: UART only, though the
    * assembly includes the daughter board. Its Ethernet, VGA and SD are in
    * `ep4cgx150DbFull`. */
  /**
   * The EP4CGX150's PLL (status item 173): the system clock, and on SDR the
   * SDRAM's copy of it 3 ns early, and 25 MHz where a VGA device needs it, all
   * from the 50 MHz CLK50M. DramPllGen's template gave every design the same
   * four outputs; a design now has the ones it uses.
   *
   * -3000 ps at every clock, as a DELAY: a deliberate sweep found it makes no
   * measurable difference (-4000 ps left a 4-core run bit-identical), so it
   * was kept from 80 MHz rather than re-derived per clock. Quartus implements
   * it at the nearest phase step its VCO offers, -3125 ps at 80 MHz.
   */
  def ep4cgx150Pll(mhz: Int, sdram: Boolean, vga: Boolean = false): PllDefinition =
    PllDefinition("CLK50M",
      Seq(PllOutput(PllRole.System, mhz)) ++
        (if (sdram) Seq(PllOutput(PllRole.Sdram, mhz, phasePs = -3000)) else Nil) ++
        (if (vga) Seq(PllOutput(PllRole.Vga, 25)) else Nil),
      module = "ep4cgx150_pll", instance = "pll")

  /**
   * The GMII transmit clock's own PLL, 125 MHz from the clock the design takes
   * in (status item 173): what the boards' hand-written pll_125.v were. Its
   * own PLL because 125 MHz cannot share the system clock's VCO (80 and 125
   * from 50 need 2000 MHz; Cyclone IV's VCO stops at 1300). Named `ethPll`,
   * as the SDC has always named it.
   */
  def gmii125Pll(reference: String): PllDefinition =
    PllDefinition(reference, Seq(PllOutput(PllRole.Eth, 125)), module = "pll_125", instance = "ethPll")

  /**
   * The SDR PLL on the Artix-7 boards, the Wukong and the i9+ (status item
   * 173): the system clock and the SDRAM's copy 3.0 ns early, plus the
   * Ethernet transmit clock where the design has one -- GMII's 125 MHz, or
   * RGMII's 50 (jop.io.Rgmii100.TxClockMhz) -- and, with `idelayRef`, the
   * 200 MHz IDELAYCTRL reference a design that delays its own input pads
   * needs (RGMII at 1000, jop.io.Rgmii1000). Built by clk_wiz (XilinxClkWiz).
   *
   * -3000 ps as a DELAY: it is physical -- board trace plus the SDRAM's own
   * setup and hold -- and an angle would move it with the clock (-108 deg is
   * 3.0 ns at 100 MHz, 3.75 at 80). The hand-made IPs held it the same way.
   *
   * NO OUTPUT A DESIGN DOES NOT USE. Every output shares one VCO, and an
   * unused 125 MHz one forced 80 MHz onto a compromise that split the system
   * and SDRAM clocks (status item 164); the hand-made IPs carried it into
   * every SDR design and worked around it with `-eth_mhz`.
   */
  def xilinxSdrPll(reference: String, mhz: Int, eth: Option[Int] = None, idelayRef: Boolean = false,
                   module: String = "sdr_clk", instance: String = "pll"): PllDefinition =
    PllDefinition(reference,
      Seq(PllOutput(PllRole.System, mhz), PllOutput(PllRole.Sdram, mhz, phasePs = -3000)) ++
        eth.map(PllOutput(PllRole.Eth, _)) ++
        (if (idelayRef) Seq(idelayRefOutput) else Nil),
      module = module, instance = instance)

  /** IDELAYCTRL's reference: 200 MHz, which it takes within +-10 MHz (DS181),
    * as MIG's (migPll). */
  val idelayRefOutput: PllOutput = PllOutput(PllRole.IdelayRef, 200, tolerancePpm = 50000)

  /**
   * A MIG design's PLL (status item 173): MIG's input at what `mig` demands,
   * the 200 MHz IDELAYCTRL reference, GMII's 125 MHz where the design has it,
   * and VGA's 25 MHz pixel clock where it has that. There is no system output:
   * a DDR3 design runs on MIG's ui_clk.
   *
   * The two MIG clocks state tolerances, the only outputs here that do. MIG
   * takes the input it is given -- the memory clock and ui_clk scale with it --
   * and clk_wiz cannot make Ddr3_366's 97.787 MHz exactly beside 200 from
   * 50 MHz: it makes 97.826, 400 ppm high (Vivado 2025.2, 2026-11-02). 1000 ppm
   * keeps the UART and the timers, which are derived from the profile's
   * nominal ui_clk, far inside a UART's margin. IDELAYCTRL takes its reference
   * at 200 +- 10 MHz (DS181); the same IP makes 200.893.
   */
  def migPll(reference: String, mig: MigProfile, gmii: Boolean, vga: Boolean = false,
             module: String = "ddr3_clk", instance: String = "pll"): PllDefinition =
    PllDefinition(reference,
      Seq(PllOutput(PllRole.MigSys, BigDecimal(mig.migInputMhz), tolerancePpm = 1000),
          PllOutput(PllRole.MigRef, 200, tolerancePpm = 50000)) ++
        (if (gmii) Seq(PllOutput(PllRole.Eth, 125)) else Nil) ++
        (if (vga) Seq(PllOutput(PllRole.Vga, 25)) else Nil),
      module = module, instance = instance)

  /** The CYC5000's PLL (status item 173): 80 MHz from its 12 MHz CLK12M, and
    * the SDRAM's copy 2.5 ns early. Cyclone V's ALTPLL builder makes it; it
    * was the hand-written cyc5000_pll.vhd, an altpll that Quartus implements
    * on the fractional PLL in integer mode. -2500 ps is this board's
    * validated lead, not the -3000 the others run. */
  def cyc5000Pll: PllDefinition = PllDefinition("CLK12M",
    Seq(PllOutput(PllRole.System, 80), PllOutput(PllRole.Sdram, 80, phasePs = -2500)),
    module = "cyc5000_pll", instance = "pll")

  /** Alchitry Au V2 — minimum: no caches, no HW math */
  def auMinimal = JopConfig(
    assembly = SystemAssembly.named("alchitry-au-v2"),
    systems = Seq(JopSystem(
      name = "min",
      memory = "ddr3",
      bootMode = BootMode.Serial,
      clkFreq = HertzNumber(BigDecimal(250000000) / 3),
      plls = Seq(migPll("CLK100M", MigProfile.Ddr3_400, gmii = false)),
      coreConfig = JopCoreConfig(memConfig = noCacheMemConfig),
      devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("FT2232H"))))))


  /** Simulation (no physical board — uses QMTECH assembly as placeholder) */
  def simulation = JopConfig(
    assembly = SystemAssembly.named("qmtech-ep4cgx150-db-v4"),
    systems = Seq(JopSystem(
      name = "sim",
      memory = "sdr",
      bootMode = BootMode.Simulation,
      clkFreq = 100 MHz,
      plls = Seq(ep4cgx150Pll(100, sdram = true)),
      coreConfig = JopCoreConfig(bytecodes = Map("idiv" -> "hw", "irem" -> "hw")),
      devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"))))))

  // ========================================================================
  // The Wukong dual-subsystem configuration (tests; the presets
  // wukongDualIndependent and wukongDualSmp are files)
  // ========================================================================

  /** Wukong: heavy compute on DDR3 + light I/O on SDR SDRAM */
  // Card-table budgets on the Wukong presets (presets/wukong*.toml).
  //
  // hasCardTable is required for generational GC to be SOUND, not just fast:
  // without it GC.init sees IO_CARD_SHIFT == 0 and falls back to the classic
  // collector (safe, but no minor GC at all). See the CYC5000 note above.
  //
  // Sizing: cardShift is derived as the smallest shift fitting the budget over
  // `mainMemWords`, and JopTop only overrides mainMemSize from the memory
  // device for DDR3/DDR2 — SDR systems keep the 8 MB JopMemoryConfig default
  // regardless of the physical chip (the Wukong carries 32 MB but JOP uses 8).
  // So:
  //   ddr3 (256 MB, device-derived) + 16 KB -> 512 words/card
  //   sdr  (8 MB default)           +  8 KB ->  32 words/card
  // Both cover the whole GC-visible heap, which matters: CardTable resizes the
  // index, so an address past the covered range would ALIAS onto a low card and
  // the real one would never be marked.
  /** Which connector the Wukong console comes out of, stated ONCE.
    *
    * DEFAULTS TO THE ON-BOARD CH340N for every single-system build. Both are
    * physically available -- the CH340N at E3/F3 and the Pico UARTs on the J11
    * header -- so this is a choice about the rig, not a constraint of the
    * design, and the CH340N needs no extra hardware.
    *
    * The earlier reason for preferring J11 on DDR3 builds is gone: it was that
    * a second `1a86:7523` bridge on the host could not be told apart from the
    * A-E115FB's. Those adapters now pass their serial numbers through, so both
    * boards' CH340s are addressable at once (`fpga/scripts/usb_serial_map`).
    *
    * TO PICK A DIFFERENT ONE FOR A SETUP, do not add a preset:
    *
    *   sbt "runMain jop.system.JopTopVerilog wukongDdr3 uart=PICO_UART0"
    *
    * `UartPartOverride` checks that the part's TXD and RXD reach FPGA balls
    * through the assembly, so a typo or a non-UART part is a hard error rather
    * than a silently unconnected UART.
    *
    * THE DUAL BUILDS move one system at a time, `uart=<system>:<part>`
    * (`wukongDualIndependent uart=ddr3:CH340N`): one connector cannot serve
    * two systems, and two systems on the same balls are refused (item 105).
    *
    * Getting this wrong is expensive and silent: the config said CH340N while
    * the DDR3 XDC routed to J11, so the build summary named a connector the
    * bitstream did not drive, and an hour went on a silent /dev/ttyUSB3 while
    * the board answered on /dev/ttyACM0. `ConstraintDriftTest` now fails if the
    * config and the constraints disagree.
    */
  private val wukongConsolePart = "CH340N"

  def wukongDual = JopConfig(
    assembly = SystemAssembly.named("wukong-xc7a100t"),
    systems = Seq(
      JopSystem(
        name = "compute",
        memory = "ddr3",                 // by role
        bootMode = BootMode.Serial,
        clkFreq = 100 MHz,
        cpuCnt = 4,
        plls = Seq(migPll("CLK50M", MigProfile.Ddr3_400, gmii = false, instance = "ddr3Pll")),
        coreConfig = JopCoreConfig(memConfig = JopMemoryConfig(hasCardTable = true, cardTableBudgetBytes = 16 * 1024),
        
          bytecodes = Map("idiv" -> "hw", "irem" -> "hw", "float" -> "hw")),
        devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("PICO_UART1")))),   // ddr3 half -- see wukongConsolePart
      JopSystem(
        name = "io",
        memory = "sdr",                  // by role
        bootMode = BootMode.Serial,
        clkFreq = 50 MHz,
        cpuCnt = 2,
        // Its own 50 MHz: until 2026-11-02 this half ran on the shared 100 MHz
        // clock IP while its UART and timers were built for 50.
        plls = Seq(xilinxSdrPll("CLK50M", 50, instance = "sdrPll")),
        coreConfig = JopCoreConfig(memConfig = JopMemoryConfig(hasCardTable = true, cardTableBudgetBytes = 8 * 1024),
        bytecodes = Map("idiv" -> "hw", "irem" -> "hw")),
        devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("PICO_UART0"))))))  // sdr half -- see wukongConsolePart


  /** Smallest-FPGA memory config: no object/array caches to save ~1900 LEs */
  private def noCacheMemConfig = JopMemoryConfig(
    useOcache = false,
    useAcache = false
  )

  /** The Wukong BRAM designs' PLL: the system clock only. */
  private def wukongBramPll =
    PllDefinition("CLK50M", Seq(PllOutput(PllRole.System, 100)), module = "bram_clk", instance = "pll")

  /** The PLL every Colorlight i5 design here builds, from the module's 25 MHz
    * CLK25M: 40 MHz system, 40 MHz SDRAM at 315 deg, 50 MHz RGMII TX
    * (jop.io.Rgmii100.TxClockMhz). Until 2026-11-02 the BOARD declared it
    * (PllType.LatticeEcp5I5); it is the design's choice, so it is here now,
    * and the ECP5 family builds it (status item 173).
    *
    * 315 deg = -45 deg = -3.1 ns at 40 MHz, in DEGREES because that stays
    * correct if the frequency moves. This is the hardware-validated PLL
    * (PllVendorTest pins its dividers); the Eth output, added 2026-10-27,
    * kept every existing divider and phase. The BRAM preset takes it whole,
    * SDRAM and Eth outputs unused, so that a working BRAM build predicts the
    * SDRAM one: the two instantiate the same PLL. */
  val colorlightI5Pll = PllDefinition("CLK25M", Seq(
      PllOutput(PllRole.System, 40),
      PllOutput(PllRole.Sdram, 40, phaseDeg = 315),
      PllOutput(PllRole.Eth, jop.io.Rgmii100.TxClockMhz)),
    module = "pll_jop_i5", instance = "i5Pll")

  /** Wukong BRAM with all compute units (DCU debug — simulation only) */
  def wukongBramFull = {
    val base = Presets("wukongFull")
    base.copy(systems = Seq(base.system.copy(
      name = "main",
      memory = "bram",
      bootMode = BootMode.Simulation,
      cpuCnt = 1,
      coreConfig = JopCoreConfig(
        memConfig = JopMemoryConfig(mainMemSize = 64 * 1024),
        bytecodes = base.system.coreConfig.bytecodes),
      devices = uartOnly(base.system),
      plls = Seq(wukongBramPll))))
  }

  // ========================================================================
  // Helpers (DeviceNameTest holds them by name)
  // ========================================================================

  /** `sys`'s devices with every device of type `dt` replaced by `by`. By TYPE
    * (status item 106): this was `sys.devices - "vgaText"`, a silent no-op if
    * the preset had named its VGA text driver otherwise, which would have left
    * ep4cgx150DbVgaDma instantiating both VGA drivers. */
  private[config] def replaceDevice(sys: JopSystem, dt: DeviceType, by: (String, DeviceInstance)): Map[String, DeviceInstance] =
    sys.devices.filterNot(_._2.deviceType == dt) + by

  /** Just the UART entry from a system's device map, Ethernet/SD dropped.
    *
    * Rebuilding the map as `Map("uart" -> DeviceInstance(Uart, CH340N))` looks
    * equivalent and is not: it silently discards the PARAMS on the entry it
    * replaces. `wukongFull` sets `baudRate -> 1000000` there, deliberately --
    * the on-board CH340N drops characters at 2 Mbaud, and a GcPauseTest run
    * came back with "generatlona disabled" and hSize=6696246 for a real
    * 66562496, i.e. text still readable while numbers were silently wrong.
    * Every preset that rebuilt the map inherited the 2 Mbaud default instead
    * and lost that protection without saying so. Filter, do not rebuild. */
  private[config] def uartOnly(sys: JopSystem): Map[String, DeviceInstance] =
    sys.devices.filter(_._2.deviceType == DeviceType.Uart)   // by TYPE (item 106)
}

object JopSystem {
  /** For JopCluster, whose root port this is, and for a system, which can be
    * asked for where no hardware is made of it (a platform, for one). */
  def requireCores(cpuCnt: Int): Unit = require(cpuCnt <= 16,
    s"cpuCnt = $cpuCnt exceeds 16: the cross-core GC root port's target field " +
    "is 4 bits (Sys.rootSel(11 downto 8)), so cores above 15 alias onto lower " +
    "ones and the collector would read the wrong core's stack. Widen rootSel " +
    "and the root mux in JopCluster to go further.")
}
