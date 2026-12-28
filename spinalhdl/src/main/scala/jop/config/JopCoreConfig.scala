// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import spinal.core._
import hw._
import jop.io.{DeviceContext, DeviceTypes, IoDeviceDescriptor}
import jop.pipeline._
import jop.memory._

/** Per-bytecode implementation selection */
sealed trait Implementation
object Implementation {
  case object Java extends Implementation       // sys_noim -> Java runtime fallback
  case object Microcode extends Implementation  // Pure microcode handler (no HW peripheral)
  case object Hardware extends Implementation   // Microcode -> HW compute unit / ALU
}

/** Memory primitive style — controls ROM/RAM instantiation in pipeline stages.
  * Generic:   SpinalHDL Mem with init() -> $readmemb inference (works on Cyclone IV, Xilinx)
  * AlteraLpm: lpm_rom / lpm_ram_dp BlackBox with .mif -> works on all Altera incl. MAX10 */
sealed trait MemoryStyle {

  /** Create microcode ROM. Returns ROM data output.
    * @param combinationalAddr  pcMux (AlteraLpm: LPM registers internally)
    * @param registeredAddr     romAddrReg (Generic: async read from registered addr)
    * @param initBigInt         User-provided ROM init data (Generic only)
    * @param defaultInitBits    Fallback ROM init (Generic only, lazy) */
  def createRom(width: Int, addrWidth: Int, depth: Int,
                combinationalAddr: UInt, registeredAddr: UInt,
                initBigInt: Option[Seq[BigInt]],
                defaultInitBits: => Seq[Bits]): Bits

  /** Create stack RAM. Returns (ramDout, debugRamData).
    * @param wrAddr/wrEna       Undelayed write signals (AlteraLpm)
    * @param wrAddrDly/wrEnaDly Delayed write signals (Generic)
    * @param wrData             Write data (mmux)
    * @param rdAddr             Combinational read address
    * @param rdAddrReg          Registered read address (Generic async only)
    * @param debugAddr          Debug read address
    * @param debugWrEn/debugWrAddr/debugWrData  Debug write signals */
  def createRam(width: Int, addrWidth: Int, spWidth: Int, useSyncRam: Boolean,
                wrAddr: UInt, wrEna: Bool,
                wrAddrDly: UInt, wrEnaDly: Bool,
                wrData: Bits,
                rdAddr: UInt, rdAddrReg: UInt,
                debugAddr: UInt, debugWrEn: Bool,
                debugWrAddr: UInt, debugWrData: Bits,
                initData: Option[Seq[BigInt]]): (Bits, Bits)
}

object MemoryStyle {

  /** The style JOP builds its memories in on a family. JOP's choice, not a
    * fact about the family, so it is decided here and not in the hardware
    * layer (status item 173), where `FpgaFamily.memoryStyle` stood until
    * 2026-11-03 with the same answer: LPM on every Altera family -- MAX 10's
    * inference cannot initialise a memory from $readmemb, and on Cyclone IV
    * LPM matches the proven jopmin approach -- and Generic elsewhere.
    *
    * Takes the BOOT MODE because an LPM memory names its microcode variant by
    * path (see [[AlteraLpm]]), and this is the one place that path is made:
    * `JopConfig.resolvedSystems` calls it for every system, and every
    * generation path elaborates the resolved systems (status item 124). */
  def of(family: FpgaFamily, bootMode: BootMode): MemoryStyle = family.manufacturer match {
    case Manufacturer.Altera => AlteraLpm(MicrocodePaths.mifDirFromQuartus(bootMode))
    case _                   => Generic
  }

  case object Generic extends MemoryStyle {
    def createRom(width: Int, addrWidth: Int, depth: Int,
                  combinationalAddr: UInt, registeredAddr: UInt,
                  initBigInt: Option[Seq[BigInt]],
                  defaultInitBits: => Seq[Bits]): Bits = {
      val rom = Mem(Bits(width bits), depth)
      initBigInt match {
        case Some(data) =>
          val padded = if (data.length < depth)
            data ++ Seq.fill(depth - data.length)(BigInt(0))
          else data
          rom.init(padded.map(v => B(v, width bits)))
        case None =>
          rom.init(defaultInitBits)
      }
      rom.readAsync(registeredAddr)
    }

    def createRam(width: Int, addrWidth: Int, spWidth: Int, useSyncRam: Boolean,
                  wrAddr: UInt, wrEna: Bool,
                  wrAddrDly: UInt, wrEnaDly: Bool,
                  wrData: Bits,
                  rdAddr: UInt, rdAddrReg: UInt,
                  debugAddr: UInt, debugWrEn: Bool,
                  debugWrAddr: UInt, debugWrData: Bits,
                  initData: Option[Seq[BigInt]]): (Bits, Bits) = {
      val stackRam = Mem(Bits(width bits), 1 << addrWidth)

      initData.foreach { data =>
        val ramSize = 1 << addrWidth
        val paddedInit = data.padTo(ramSize, BigInt(0))
        println(s"Stack RAM init (no shift): want RAM[32]=${data(32)}, RAM[38]=${data(38)}, RAM[45]=${data(45)}")
        stackRam.init(paddedInit.map { v =>
          val unsigned = if (v < 0) v + (BigInt(1) << width) else v
          B(unsigned.toLong, width bits)
        })
      }

      // Debug write port takes priority (delayed signals for Generic)
      val effectiveWrAddr = Mux(debugWrEn, debugWrAddr.resize(spWidth), wrAddrDly)
      val effectiveWrData = Mux(debugWrEn, debugWrData, wrData)
      val effectiveWrEn = debugWrEn | wrEnaDly

      stackRam.write(
        address = effectiveWrAddr.resize(addrWidth),
        data    = effectiveWrData,
        enable  = effectiveWrEn
      )

      if (useSyncRam) {
        val debugReading = (debugAddr =/= 0) || debugWrEn
        val effectiveRdAddr = Mux(debugReading, debugAddr, rdAddr.resize(addrWidth))
        val syncDout = stackRam.readSync(effectiveRdAddr)
        // Write-through bypass
        val wrBypass = RegNext(
          effectiveWrEn && effectiveWrAddr.resize(addrWidth) === effectiveRdAddr
        ) init(False)
        val wrBypassData = RegNext(effectiveWrData) init(0)
        val readResult = Mux(wrBypass, wrBypassData, syncDout)
        (readResult, readResult)
      } else {
        val ramDout = stackRam.readAsync(rdAddrReg.resize(addrWidth))
        val debugData = stackRam.readAsync(debugAddr)
        (ramDout, debugData)
      }
    }
  }

  /** @param mifBasePath  Directory holding rom.mif / ram.mif, written relative
    *   to the generated Quartus project. It becomes the megafunctions' LPM_FILE
    *   generic and Quartus initialises the ROM and stack RAM from it; the
    *   `initBigInt`/`initData` handed to createRom/createRam are DISCARDED. So
    *   this path, and nothing else, decides which microcode variant -- serial,
    *   flash or simulation -- is in an Altera bitstream.
    *
    *   NO DEFAULT. It was `../../build/microcode/serial`: the serial variant,
    *   two levels up where a generated project sits three, and exactly one of
    *   the three callers of `JopTopVerilog.generate` replaced it. Made by
    *   `MemoryStyle.of(family, bootMode)`, and `JopConfig.resolvedSystems`
    *   re-derives it for every LPM core from that core's boot mode, so a path
    *   an unresolved config carries is never the one built (status item 124). */
  case class AlteraLpm(mifBasePath: String) extends MemoryStyle {
    def createRom(width: Int, addrWidth: Int, depth: Int,
                  combinationalAddr: UInt, registeredAddr: UInt,
                  initBigInt: Option[Seq[BigInt]],
                  defaultInitBits: => Seq[Bits]): Bits = {
      val lpmRom = AlteraLpmRom(width, addrWidth, s"$mifBasePath/rom.mif")
      lpmRom.io.address := combinationalAddr
      lpmRom.io.q
    }

    def createRam(width: Int, addrWidth: Int, spWidth: Int, useSyncRam: Boolean,
                  wrAddr: UInt, wrEna: Bool,
                  wrAddrDly: UInt, wrEnaDly: Bool,
                  wrData: Bits,
                  rdAddr: UInt, rdAddrReg: UInt,
                  debugAddr: UInt, debugWrEn: Bool,
                  debugWrAddr: UInt, debugWrData: Bits,
                  initData: Option[Seq[BigInt]]): (Bits, Bits) = {
      // Debug write mux uses undelayed signals (aram.vhd delays internally)
      val lpmWrAddr = Mux(debugWrEn, debugWrAddr.resize(spWidth), wrAddr)
      val lpmWrEn   = debugWrEn | wrEna
      val lpmWrData = Mux(debugWrEn, debugWrData, wrData)
      val lpmRam = AlteraLpmRam(width, addrWidth, s"$mifBasePath/ram.mif")
      lpmRam.io.data      := lpmWrData
      lpmRam.io.wraddress := lpmWrAddr.resize(addrWidth)
      lpmRam.io.wren      := lpmWrEn
      // Debug/GC reads STEAL the read port. The comment here used to say "debug
      // shares the single read port" while driving rdaddress from rdAddr only —
      // so debugAddr was discarded and every debug read returned whatever the
      // pipeline happened to be reading. That silently broke cross-core GC root
      // scanning (current-status item 1): reading core N's stack word 64 and
      // word 70 returned the same value, and no handle was ever found.
      //
      // Stealing is safe because both users are mutually exclusive in practice:
      // the debug controller reads only while the core is debug-halted, and the
      // collector reads only while the core is gcHalt-ed. A halted pipeline is
      // not fetching operands. This mirrors what the Generic sync path already
      // did (`debugReading` mux).
      //
      // Address 0 means "not reading", exactly as in the Generic path, so word 0
      // is unreadable through this port. Nothing needs it: stack scans start at
      // Const.STACK_OFF.
      val lpmDebugReading = (debugAddr =/= 0) || debugWrEn
      lpmRam.io.rdaddress := Mux(lpmDebugReading, debugAddr, rdAddr).resize(addrWidth)
      (lpmRam.io.q, lpmRam.io.q)
    }
  }
}

// ==========================================================================
// BytecodeConfig — registry of 34 bytecodes: 32 configurable, plus frem and
// drem, which exist only in Java and are listed so a wildcard cannot silently
// drop the software float library they depend on.
// ==========================================================================

/** Constraint on which Implementations are valid for a bytecode */
sealed trait ImpConstraint
object ImpConstraint {
  /** IMP_ASM: JOPizer keeps bytecode. Java invalid (sys_noim expects invokestatic operands). */
  case object Asm extends ImpConstraint
  /** IMP_JAVA: JOPizer replaces with invokestatic. All implementations valid. */
  case object JavaOk extends ImpConstraint
  /** IMP_JAVA + no microcode handler exists. Only Java or Hardware. */
  case object NoMicrocode extends ImpConstraint
  /** IMP_JAVA and there is no microcode OR hardware handler. Java is the only
    * valid implementation.
    *
    * These are NOT configurable, and they are in the registry precisely so that
    * a wildcard cannot pretend they are. `frem` used to be absent entirely, so
    * `resolve` never saw it -- and because `needsJavaFloat` asks whether any
    * REGISTERED float bytecode still resolves to Java, `"*" -> "hw"` drove
    * SUPPORT_FLOAT false, dropped SoftFloat32, and left `JVM.f_frem` falling
    * through to `JVMHelp.noim()`. Being listed here is what keeps the library.
    */
  case object JavaOnly extends ImpConstraint
}

/** A single configurable bytecode entry */
case class BytecodeEntry(name: String, opcode: Int, group: String,
                         default: Implementation, constraint: ImpConstraint)

/** Registry and resolver for bytecode implementation configuration.
  *
  * Bytecodes map keys: individual name ("imul"), group ("int","float","long","double"), or "*".
  * Values: "java"/"j", "mc"/"microcode", "hw"/"hardware".
  * Resolution priority: individual name > group > "*" > default.
  */
object BytecodeConfig {
  import Implementation._
  import ImpConstraint._

  val all: Seq[BytecodeEntry] = Seq(
    // Integer
    BytecodeEntry("imul",  0x68, "int",    Microcode, Asm),      // Microcode=shift-add ~35cyc, Hardware=CU ~22cyc or DSP 2cyc
    BytecodeEntry("idiv",  0x6C, "int",    Java,      NoMicrocode),  // Java=invokestatic ~1300cyc, Hardware=ICU DivUnit ~36cyc; no idiv_sw
    BytecodeEntry("irem",  0x70, "int",    Java,      NoMicrocode),  // Java=invokestatic ~1300cyc, Hardware=ICU DivUnit ~36cyc; no irem_sw
    // Float
    BytecodeEntry("fadd",  0x62, "float",  Java, NoMicrocode),
    BytecodeEntry("fsub",  0x66, "float",  Java, NoMicrocode),
    BytecodeEntry("fmul",  0x6A, "float",  Java, NoMicrocode),
    BytecodeEntry("fdiv",  0x6E, "float",  Java, NoMicrocode),
    BytecodeEntry("fneg",  0x76, "float",  Java, JavaOk),   // fneg_sw = pure microcode, one XOR of the sign bit; no CU
    BytecodeEntry("i2f",   0x86, "float",  Java, NoMicrocode),  // no i2f_sw
    BytecodeEntry("f2i",   0x8B, "float",  Java, NoMicrocode),  // no f2i_sw
    BytecodeEntry("fcmpl", 0x95, "float",  Java, JavaOk),   // fcmpl_sw: pure microcode, no FCU
    BytecodeEntry("fcmpg", 0x96, "float",  Java, JavaOk),   // fcmpg_sw: pure microcode, no FCU
    // Java-only. No microcode handler and no compute unit implements a
    // remainder; JVM.f_frem calls SoftFloat32.float_rem. Listed so that
    // needsJavaFloat stays true under `"*" -> "hw"` and the library survives.
    BytecodeEntry("frem",  0x72, "float",  Java, JavaOnly),
    // Same shape as frem and found the same way (item 123): IMP_JAVA in
    // JopInstr, no microcode handler, and in NO compute-unit predicate --
    // needsFloatCompute and needsLongCompute both omit them -- so there is no
    // hardware to select. Their Java bodies read Const.SUPPORT_FLOAT.
    BytecodeEntry("l2f",   0x89, "float",  Java, JavaOnly),
    BytecodeEntry("f2l",   0x8C, "float",  Java, JavaOnly),
    // Long — IMP_ASM ops have pure microcode handlers; lmul is IMP_JAVA.
    BytecodeEntry("ladd",  0x61, "long",   Microcode, Asm),
    BytecodeEntry("lsub",  0x65, "long",   Microcode, Asm),
    BytecodeEntry("lmul",  0x69, "long",   Java,      JavaOk),  // Microcode (lmul_sw) requires ICU for partial products
    BytecodeEntry("lneg",  0x75, "long",   Microcode, Asm),
    BytecodeEntry("lshl",  0x79, "long",   Microcode, Asm),
    BytecodeEntry("lshr",  0x7B, "long",   Microcode, Asm),
    BytecodeEntry("lushr", 0x7D, "long",   Microcode, Asm),
    BytecodeEntry("lcmp",  0x94, "long",   Microcode, Asm),
    // Double — IMP_JAVA, no microcode handlers exist
    BytecodeEntry("dadd",  0x63, "double", Java, NoMicrocode),
    BytecodeEntry("dsub",  0x67, "double", Java, NoMicrocode),
    BytecodeEntry("dmul",  0x6B, "double", Java, NoMicrocode),
    BytecodeEntry("ddiv",  0x6F, "double", Java, NoMicrocode),
    BytecodeEntry("i2d",   0x87, "double", Java, NoMicrocode),
    BytecodeEntry("d2i",   0x8E, "double", Java, NoMicrocode),
    BytecodeEntry("l2d",   0x8A, "double", Java, NoMicrocode),
    BytecodeEntry("d2l",   0x8F, "double", Java, NoMicrocode),
    BytecodeEntry("f2d",   0x8D, "double", Java, NoMicrocode),
    BytecodeEntry("d2f",   0x90, "double", Java, NoMicrocode),
    BytecodeEntry("dcmpl", 0x97, "double", Java, NoMicrocode),
    BytecodeEntry("dcmpg", 0x98, "double", Java, NoMicrocode),
    // Java-only, same as frem. SUPPORT_DOUBLE is currently hardcoded true in
    // ConstGenerator, so SoftFloat64 is never dropped and drem was not broken
    // the way frem was -- but the CONFIGURATION fact is identical, and stating
    // it here is what stops `drem -> hw` being accepted as a silent no-op.
    BytecodeEntry("drem",  0x73, "double", Java, JavaOnly)
  )

  private val byName: Map[String, BytecodeEntry] = all.map(e => e.name -> e).toMap
  val groups: Set[String] = all.map(_.group).toSet  // "int", "float", "long", "double"
  val validKeys: Set[String] = byName.keySet ++ groups + "*"

  def inGroup(group: String): Seq[BytecodeEntry] = all.filter(_.group == group)

  /** Parse implementation string to Implementation enum */
  def parseImpl(s: String): Implementation = s.toLowerCase match {
    case "java" | "j"             => Java
    case "microcode" | "mc"       => Microcode
    case "hardware" | "hw"        => Hardware
    case other => throw new IllegalArgumentException(
      s"Unknown implementation: '$other'. Use java/mc/hw.")
  }

  /** Resolve a bytecodes map to per-bytecode Implementation.
    * Priority: individual name > group > "*" > default. */
  def resolve(bytecodes: Map[String, String]): Map[String, Implementation] = {
    // Validate keys
    for (key <- bytecodes.keys)
      require(validKeys.contains(key),
        s"Unknown bytecode key '$key'. Valid: ${validKeys.toSeq.sorted.mkString(", ")}")
    val star = bytecodes.get("*").map(parseImpl)
    all.map { entry =>
      // `"*"` and a group key mean "every CONFIGURABLE bytecode". A JavaOnly
      // entry has exactly one valid implementation, so neither may retarget it
      // -- otherwise `"*" -> "hw"` silently claims hardware for an operation
      // that has none, which is how SoftFloat32 came to be dropped. An EXPLICIT
      // name still resolves, and validate() then refuses it by name.
      val impl = entry.constraint match {
        case JavaOnly =>
          bytecodes.get(entry.name).map(parseImpl).getOrElse(entry.default)
        case _ =>
          bytecodes.get(entry.name).map(parseImpl)
            .orElse(bytecodes.get(entry.group).map(parseImpl))
            .orElse(star)
            .getOrElse(entry.default)
      }
      entry.name -> impl
    }.toMap
  }

  /** Validate resolved implementations against constraints */
  def validate(resolved: Map[String, Implementation]): Unit = {
    for (entry <- all) {
      val impl = resolved(entry.name)
      entry.constraint match {
        case Asm =>
          require(impl != Java,
            s"${entry.name}: java is invalid — ${entry.name} is IMP_ASM. Use mc or hw.")
        case NoMicrocode =>
          require(impl != Microcode,
            s"${entry.name}: mc is invalid — no SW handler exists. Use java or hw.")
        case JavaOnly =>
          require(impl == Java,
            s"${entry.name}: only java is valid — no microcode handler and no " +
            s"compute unit implements it. ${entry.name} runs in the software " +
            "float library; asking for mc or hw would drop that library and " +
            "leave the bytecode trapping to JVMHelp.noim() at runtime.")
        case JavaOk => // all valid
      }
    }
  }
}

// ==========================================================================
// JopCoreConfig
// ==========================================================================

/**
 * JOP Core Configuration
 *
 * @param dataWidth    Data path width (32 bits)
 * @param pcWidth      Microcode PC width (12 bits = 4K ROM)
 * @param instrWidth   Microcode instruction width (10 bits)
 * @param jpcWidth     Java PC width (13 bits = 8KB bytecode cache)
 * @param ramWidth     Stack RAM address width: 9 = 512 entries, the default
 *                     since 2026-12-06 (item 197) -- 384 usable words with a
 *                     64-word overflow margin, against 176 with 8 and 16. One
 *                     block RAM on Xilinx and ECP5; 2 M9Ks on Cyclone IV (+1,
 *                     no timing cost measured on the A-E115FB). `stack=256`
 *                     restores the original.
 * @param blockBits    Method cache block bits (6 = 64 blocks in JBC RAM)
 * @param memConfig    Memory subsystem configuration
 * @param supersetJumpTable  Superset jump table (all HW handlers present). Patched by resolveJumpTable().
 * @param cpuId        CPU identifier (for multi-core; 0 for single-core)
 * @param cpuCnt       Total number of CPUs (1 for single-core)
 * @param clkFreq      System clock frequency (for Sys microsecond prescaler)
 * @param bytecodes    Declarative bytecode implementation map. Keys: name ("imul"), group
 *                     ("int","float","long","double"), or "*". Values: "java"/"mc"/"hw".
 *                     Resolution: name > group > "*" > default. Empty = all defaults.
 */
case class JopCoreConfig(
  dataWidth:    Int              = 32,
  pcWidth:      Int              = 12,
  instrWidth:   Int              = 10,
  // 8 KB / 64 blocks x 32 words, changed from 2 KB / 16 x 32w on 2026-08-19.
  // Measured, not guessed: at 2 KB the method cache costs Kfl 34.8 % and UdpIp
  // 23.2 % miss, and the loss is FRAGMENTATION (only a method's first block
  // carries a tag, so block COUNT caps how many methods are resident).
  // A-E115FB hardware: 2 KB -> 4 KB/32 was +34.4 % Kfl and +27.7 % UdpIp; the
  // sweep puts 8 KB/64 at the compulsory floor, each method loaded about once.
  // 128 B per block means a low-complexity method never needs a second slot.
  //
  // Costs nothing in timing on either fabric tested: A-E115FB slack is +0.446 ns
  // at 16, 32, 64 AND 128 blocks (the DDR2 PHY owns the critical path), and the
  // Wukong's WNS is unchanged at -0.376 ns on its pre-existing sdram_DQ path.
  // It costs BRAM -- 8 KB of JBC RAM per CORE, so an SMP build pays per core.
  jpcWidth:     Int              = 13,
  ramWidth:     Int              = 9,
  stackOverflowMarginOverride: Option[Int] = None,
  blockBits:    Int              = 6,   // 64 blocks -- see jpcWidth above
  /** The geometry above was CHOSEN, not defaulted, so a board's core-count
    * rule (`JopBoardSettings.smpMethodCache`, status item 53) leaves it alone.
    * The `mcache=` switch sets it, so an A/B can still build the default
    * geometry at a core count where the rule would replace it. A preset that
    * sets any geometry other than the default needs no flag: the rule only
    * ever replaces the default. */
  fixedMethodCache: Boolean      = false,
  /** Cap the linker's method-size limit BELOW what this hardware could run.
    *
    * `Const.METHOD_MAX_SIZE` is normally derived from the method cache, so an
    * 8 KB build accepts methods a 2 KB build would refuse — and an image built
    * on the larger one will not run on the smaller. Set this to build a
    * PORTABLE image: `methodmax=2048` on an 8 KB target produces something the
    * 2 KB target can also execute.
    *
    * Only ever lowers the limit. Raising it past what the cache or the 10-bit
    * `len` field can express is refused at elaboration — status item 137. */
  methodMaxSizeOverride: Option[Int] = None,
  memConfig:    JopMemoryConfig  = JopMemoryConfig(),
  supersetJumpTable: JumpTableInitData = JumpTableInitData.simulation,
  cpuId:        Int              = 0,
  cpuCnt:       Int              = 1,
  clkFreq:      HertzNumber      = HertzNumber(100000000),
  useCmpSync:   Boolean          = false,
  useStackCache: Boolean         = false,
  spillBaseAddrOverride: Option[Int] = None,
  /** With `spillBaseAddrOverride`: the words of spill memory the override's
    * base has, so StackStage can raise EXC_SPOV at its edge. Unset, the extent
    * is unknown and the stack is unbounded (status item 185: the stack-cache
    * harness's SP ran past its 64 KB spill BRAM and wrapped). */
  spillWordsOverride: Option[Int] = None,
  useDspMul:    Boolean          = false,
  useSyncRam:   Option[Boolean]  = None,
  memoryStyle:  Option[MemoryStyle] = None,
  devices:      Map[String, DeviceInstance] = Map.empty,
  /** Where this core's devices sit (name -> I/O base): the build's ONE
    * allocation, which JopConfig.builtCoreConfig fills in and Const.java is
    * written from (status item 122). Empty for a core built alone, which then
    * allocates over its own devices. */
  ioBases:      Map[String, Int] = Map.empty,
  bytecodes:    Map[String, String] = Map.empty,
  /** What a debugger needs: `debug` (status item 224, step 5.6). */
  debug:        Option[jop.debug.DebugConfig] = None
) {
  import Implementation._

  // --- Resolved bytecode implementations ---
  lazy val resolved: Map[String, Implementation] = {
    val r = BytecodeConfig.resolve(bytecodes)
    BytecodeConfig.validate(r)
    r
  }

  /** Get the resolved Implementation for a bytecode by name */
  def impl(name: String): Implementation = resolved(name)

  /** Core 0's console is the debugger's line as well (jop.debug.DebugLink). */
  def sharesConsole: Boolean = debug.exists(_.console) && cpuId == 0

  // --- Device map ---
  lazy val effectiveDevices: Map[String, DeviceInstance] = devices

  // --- Device queries ---
  def hasDevice(dt: DeviceType): Boolean =
    effectiveDevices.values.exists(_.deviceType == dt)
  def uartBaudRate: Int =
    effectiveDevices.values.find(_.deviceType == DeviceType.Uart)
      .map(ConsoleRate.of).getOrElse(ConsoleRate.Default)

  /** Build device descriptors from effectiveDevices */
  def effectiveDeviceDescriptors(ctx: DeviceContext = DeviceContext()): Seq[IoDeviceDescriptor] = {
    val devs = effectiveDevices
    DeviceTypes.toDescriptors(devs, DeviceTypes.bootDeviceName(devs), this, ctx)
  }

  /** The width of the I/O address this core decodes (status item 220, step
    * 3.4): 16 if the BUILD has a device in the wide window, whichever core has
    * it, else 8. */
  def ioAddrBits: Int = {
    val bases = if (ioBases.nonEmpty) ioBases else jop.io.IoAddressAllocator.addressMap(Seq(effectiveDevices))
    if (bases.values.exists(jop.memory.JopIoSpace.isWide)) 16 else 8
  }

  /** Interrupt count from effectiveDevices */
  def effectiveNumIoInt: Int = DeviceTypes.interruptCount(effectiveDevices)

  require(dataWidth == 32, "Only 32-bit data width supported")
  require(instrWidth == 10, "Instruction width must be 10 bits")
  require(pcWidth == 12, "PC width must be 12 bits (4K ROM)")
  // The method cache used to be pinned here with `require(jpcWidth == 11)`.
  // Nothing in the RTL needed that: BytecodeFetchStage derives jbcDepth =
  // 1 << jpcWidth and every register from config.jpcWidth, and
  // BmbMemoryController/MethodCache take the geometry as parameters. It was a
  // guard, and it blocked the one cheap experiment on the largest single line
  // item in the stall profile -- bytecode fill is ~1/3 of all Kfl cycles
  // (item 51). Replaced with the constraints that are actually real:
  require(jpcWidth >= 11, s"jpcWidth $jpcWidth < 11: MethodCache requires at least a 2KB cache")
  require(jpcWidth - 2 - blockBits >= 1,
    s"jpcWidth $jpcWidth with blockBits $blockBits leaves ${jpcWidth - 2 - blockBits} word-offset bits; " +
    "a block must be at least 2 words. Raise jpcWidth or lower blockBits.")
  // METHOD_SIZE_BITS is 10, and nrOfBlks = bcLen[9:blockWordBits] is resized to
  // blockBits -- so a method longer than the whole cache silently wraps. Keep
  // the cache able to hold the largest method the format can express.
  require(blockBits + (jpcWidth - 2 - blockBits) >= 9,
    s"jpcWidth $jpcWidth cannot hold a maximum-size (1023-word) method without nrOfBlks truncation")
  require(!useStackCache || spillBaseAddrOverride.isDefined || memConfig.stackRegionWordsPerCore > 0,
    "useStackCache requires stackRegionWordsPerCore > 0 (or spillBaseAddrOverride) to prevent GC heap/stack overlap")

  // lmul_sw computes its partial products with ICU imul/imul_wide (sthw 0/3), so
  // it needs the ICU's MULTIPLIER, not merely an ICU.
  //
  // This used to require needsIntegerCompute, which is isHw("imul","idiv","irem")
  // — satisfied by idiv = hw alone. But IntegerComputeUnitConfig.withMul is
  // needsIntMul, i.e. imul == Hardware specifically, so "idiv = hw, imul = mc,
  // lmul = mc" passed this check and then built an ICU with no multiplier at
  // all. sthw 3 had nothing to dispatch to and lmul returned garbage: measured
  // as 6 DoAll failures (FloatTest, LongTest, LongArithmetic, DoubleArith,
  // MathTest, WrapperTest — the float and double ones because SoftFloat32/64
  // call lmul for mantissa multiplication).
  //
  // That looked exactly like a broken lmul_sw and was recorded as one for a
  // while. It is not: with imul = hw the same handler passes DoAll 66/66.
  require(impl("lmul") != Microcode || needsIntMul,
    "lmul: mc requires imul = hw. lmul_sw computes partial products with ICU " +
    "imul/imul_wide, and the ICU's multiplier is only built when imul itself " +
    "is hardware (IntegerComputeUnitConfig.withMul = needsIntMul). Setting " +
    "idiv/irem = hw is NOT sufficient — it yields an ICU with no multiplier. " +
    "Use lmul = java or lmul = hw instead if imul must stay microcode.")

  // --- Derived: what hardware to instantiate ---
  private def isHw(names: String*): Boolean = names.exists(impl(_) == Hardware)

  def needsIntegerCompute: Boolean = isHw("imul", "idiv", "irem")
  def needsFloatCompute: Boolean   = isHw("fadd", "fsub", "fmul", "fdiv", "i2f", "f2i", "fcmpl", "fcmpg")
  def needsLongCompute: Boolean    = isHw("ladd", "lsub", "lmul", "lneg", "lshl", "lshr", "lushr", "lcmp")
  def needsDoubleCompute: Boolean  = isHw("dadd", "dsub", "dmul", "ddiv", "i2d", "d2i", "l2d", "d2l", "f2d", "d2f", "dcmpl", "dcmpg")

  def needsIntMul: Boolean = impl("imul") == Hardware
  def needsIntDiv: Boolean = isHw("idiv", "irem")

  /** The LCU's adder: `ladd_hw`, `lsub_hw`, and `lneg_hw` (`0 - x` through
    * its subtract). Hardware only. `lneg_sw` used to fall through into
    * `ladd_hw`'s `sthw CU_LADD` instead of `ladd_sw`, so `lneg = mc` needed the
    * adder too and every preset built it (item 12; JopJvmTestsBramSim fell to
    * 58/68 without it, item 17's failures). `lneg_sw` now sits directly above
    * `ladd_sw` and reaches no compute unit (item 17);
    * MicrocodeCuReachabilityTest holds this predicate to the microcode. */
  def needsLongAdd: Boolean   = isHw("ladd", "lsub", "lneg")
  def needsLongCmp: Boolean   = impl("lcmp") == Hardware
  def needsLongMul: Boolean   = impl("lmul") == Hardware
  def needsLongShift: Boolean = isHw("lshl", "lshr", "lushr")

  def needsDoubleAdd: Boolean     = isHw("dadd", "dsub")
  def needsDoubleMul: Boolean     = impl("dmul") == Hardware
  def needsDoubleDiv: Boolean     = impl("ddiv") == Hardware
  def needsDoubleConvert: Boolean = isHw("i2d", "d2i", "l2d", "d2l", "f2d", "d2f")
  def needsDoubleCmp: Boolean     = isHw("dcmpl", "dcmpg")

  /** True if any bytecode whose Java body needs SoftFloat32 resolves to Java.
    *
    * NOT simply "the float group": `d2f` lives in the DOUBLE group, because the
    * DCU genuinely implements it (`needsDoubleConvert`), yet `JVM.f_d2f` is
    * gated on `Const.SUPPORT_FLOAT`. So `double -> java` with `float -> hw`
    * leaves d2f resolved to Java while this predicate — had it asked only about
    * the float group — reported false, dropped SoftFloat32, and left d2f
    * trapping to `JVMHelp.noim()`. That is the frem defect in a combination
    * nobody had tried. Item 123.
    *
    * `l2f` and `f2l` need no special case: they are registered in the float
    * group as JavaOnly, since no compute unit implements them. */
  def needsJavaFloat: Boolean =
    BytecodeConfig.inGroup("float").exists(e => impl(e.name) == Java) ||
    impl("d2f") == Java

  /** Resolve the jump table: patch bytecodes based on their configured Implementation.
    *
    * - Java -> patch to sys_noim (JOPizer replaces these with invokestatic)
    * - Microcode -> use the ROM's `_sw` handler (e.g. imul_sw)
    * - Hardware -> keep default (HW handler from superset ROM)
    *
    * `useAlt` throws if the requested `_sw` handler does not exist rather than
    * leaving the entry at its `_hw` default, because that default dispatches to
    * a compute unit — so failing open turns "implement in microcode" into
    * "implement in hardware" and, when the unit is not instantiated, into wrong
    * arithmetic with no build error. Only 13 of the 32 configurable bytecodes
    * have a `_sw` alternate; see JumpTableInitData.useAlt.
    */
  /** JBC RAM depth in BYTES — the method cache's data store.
    * jbcInit is a BYTE sequence packed 4-to-a-word, so any caller building an
    * initial image must produce exactly this many entries. It was hardcoded to
    * 2048 in three places in JopTop, which silently meant "2 KB only". */
  def jbcDepth: Int = 1 << jpcWidth

  def resolveJumpTable: JumpTableInitData = {
    var result = supersetJumpTable
    for (entry <- BytecodeConfig.all) {
      impl(entry.name) match {
        case Java     => result = result.disable(entry.opcode)
        case Microcode => result = result.useAlt(entry.opcode, entry.name)
        case Hardware =>
          if (entry.name == "imul" && useDspMul)
            result = result.useDspAlt(entry.opcode, entry.name)
      }
    }
    result
  }

  def resolvedMemoryStyle: MemoryStyle = memoryStyle.getOrElse(MemoryStyle.Generic)

  def fetchConfig = FetchConfig(pcWidth, instrWidth, memoryStyle = resolvedMemoryStyle)
  def decodeConfig = DecodeConfig(instrWidth, ramWidth)
  /** Words above the overflow threshold of a stack with no cache. 16 is the
    * original JOP margin, and too small for one invoke's jump (item 197). A
    * 512-word or larger RAM gets 96: one invoke's jump (36) plus the
    * StackOverflowError handler's 47 words (measured, item 198), so the
    * handler runs on top of the overflowed stack and the error can be CAUGHT,
    * as on the stack-cache design. It was 64, enough for the jump only; the
    * error then ended the program (JVMHelp.except()). */
  def stackOverflowMargin: Int =
    stackOverflowMarginOverride.getOrElse(if (ramWidth >= 9) 96 else 16)

  /** Words of main memory behind a stack cache. 0 when an override supplies the
    * base without them, because then the extent is not ours to know (item 133). */
  private def spillWords: Int =
    if (spillBaseAddrOverride.isDefined) spillWordsOverride.getOrElse(0) else memConfig.stackRegionWordsPerCore

  def stackConfig = StackConfig(dataWidth, jpcWidth, ramWidth,
    overflowMargin = stackOverflowMargin,
    debug = debug.isDefined,
    useDspMul = useDspMul,
    useSyncRam = useSyncRam.getOrElse(true),
    memoryStyle = resolvedMemoryStyle,
    cacheConfig = if (useStackCache) Some(StackCacheConfig(
      burstLen = memConfig.stackBurstLen.filter(_ != 1).getOrElse(if (memConfig.stackBurstLen.isDefined) 0 else memConfig.burstLen),
      wordAddrWidth = memConfig.addressWidth - 2,
      // The region this core owns, so StackStage can fault at its edge instead
      // of spilling into the next core's.
      spillWords = spillWords,
      virtualSpWidth = StackCacheConfig.pointerWidth(spillWords),
      spillBaseAddr = spillBaseAddrOverride.getOrElse {
        val memWords = (memConfig.mainMemSize / 4).toInt
        if (memConfig.stackRegionWordsPerCore > 0) {
          memWords - (cpuId + 1) * memConfig.stackRegionWordsPerCore
        } else if (memConfig.burstLen == 0) {
          (memWords * 3 / 4) + cpuId * 4096
        } else {
          0x780000 + cpuId * 0x8000
        }
      }
    )) else None
  )
  def bcfetchConfig = BytecodeFetchConfig(jpcWidth, pcWidth, resolveJumpTable, debug.isDefined)
}
