// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.pipeline

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.misc.pipeline._
import jop.config.MemoryStyle

/**
 * Fetch Stage Configuration
 *
 * Configures the microcode fetch stage parameters.
 *
 * @param pcWidth  Address bits of internal instruction ROM (default: 10)
 * @param iWidth   Instruction width (default: 10)
 * @param memoryStyle  Generic = SpinalHDL Mem, AlteraLpm = lpm_rom BlackBox with .mif
 */
case class FetchConfig(
  pcWidth: Int = 10,
  iWidth: Int = 10,
  memoryStyle: MemoryStyle = MemoryStyle.Generic
) {
  require(pcWidth > 0, "PC width must be positive")
  require(iWidth > 0, "Instruction width must be positive")

  /** ROM depth (number of entries) */
  def romDepth: Int = 1 << pcWidth

  /** ROM data width (instruction + jfetch + jopdfetch) */
  def romWidth: Int = iWidth + 2

  /** Wait instruction opcode */
  def waitOpcode: Int = 0x101  // 0b0100000001
}

/**
 * Fetch Stage Payloads
 *
 * Defines the data that flows through the fetch pipeline stage.
 * These payloads can be accessed from downstream pipeline stages.
 */
object FetchPayloads {
  /** Program counter value */
  def PC(config: FetchConfig) = Payload(UInt(config.pcWidth bits))

  /** Fetched instruction (i_width bits) */
  def INSTRUCTION(config: FetchConfig) = Payload(Bits(config.iWidth bits))

  /** Java bytecode fetch signal (from ROM) */
  val JFETCH = Payload(Bool())

  /** Java operand fetch signal (from ROM) */
  val JOPDFETCH = Payload(Bool())

  /** PC is waiting (wait instruction detected) */
  val PC_WAIT = Payload(Bool())
}

/**
 * Microcode ROM Fetch Stage
 *
 * Implements the fetch stage of the JOP microcode pipeline using SpinalHDL Pipeline API.
 *
 * Architecture:
 * - Microcode ROM with registered address, unregistered output
 * - PC control with priority: jfetch > branch > jump > stall > increment
 * - 6-bit signed branch offset from ir[5:0]
 * - 9-bit signed jump offset from ir[8:0]
 * - Wait instruction (0x101) stalls PC when bsy=1
 *
 * Pipeline Timing:
 * - Cycle N: pc_mux calculated, ROM address registered
 * - Cycle N+1: ROM output available, IR captures instruction, offsets calculated
 * - dout has 1-cycle latency from PC change
 *
 * Translated from: /srv/git/jop/vhdl/core/fetch.vhd
 *
 * @param config Fetch stage configuration
 * @param romInit Optional ROM initialization data (for testing)
 */
case class FetchStage(
  config: FetchConfig = FetchConfig(),
  romInit: Option[Seq[BigInt]] = None
) extends Component {

  val io = new Bundle {
    // Control inputs
    val br     = in Bool()                          // Branch control signal
    val jmp    = in Bool()                          // Jump control signal
    val bsy    = in Bool()                          // Memory busy signal
    val jpaddr = in UInt(config.pcWidth bits)       // Jump address for Java bytecode fetch
    val extStall = in Bool()                        // External stall: unconditionally freeze PC/IR

    // Outputs
    // True while this stage is frozen. jfetch/jopdfetch come from IR, and IR is
    // HELD during a freeze, so downstream must be told to hold rather than
    // treating those as per-cycle events.
    val frozen = out Bool()
    /** The wait hold is armed: the last ROM word was a `wait`, so while bsy is
      * high this stage sits on it. With a GC halt in bsy, that is a core
      * STOPPED -- what the collector's acknowledgement needs (item 165). */
    val atWait = out Bool()
    val nxt    = out Bool()                         // jfetch signal (fetch Java bytecode)
    val opd    = out Bool()                         // jopdfetch signal (fetch Java operand)
    val dout   = out Bits(config.iWidth bits)       // Instruction output

    // Debug outputs (for test observation)
    val pc_out = out UInt(config.pcWidth bits)      // Current PC for test observation
    val ir_out = out Bits(config.iWidth bits)       // Instruction register for test
  }

  // ==========================================================================
  // Microcode ROM
  // ==========================================================================

  // ROM stores: [jfetch(1)][jopdfetch(1)][instruction(iWidth)]
  // ROM address register (registered address, unregistered output for Generic path)
  val romAddrReg = Reg(UInt(config.pcWidth bits)) init(0)

  // pcMux declared early so AlteraLpm ROM can connect to it directly.
  // Assignments (when/elsewhen/otherwise) are below — SpinalHDL builds a
  // concurrent hardware graph, so declaration order doesn't affect semantics.
  val pcMux = UInt(config.pcWidth bits)

  val romData = config.memoryStyle.createRom(
    width = config.romWidth, addrWidth = config.pcWidth, depth = config.romDepth,
    combinationalAddr = pcMux, registeredAddr = romAddrReg,
    initBigInt = romInit, defaultInitBits = initDefaultRom()
  )

  // Extract fields from ROM data
  val jfetch    = romData(config.iWidth + 1)
  val jopdfetch = romData(config.iWidth)
  val romInstr  = romData(config.iWidth - 1 downto 0)

  // ==========================================================================
  // PC and Control Registers
  // ==========================================================================

  val pc     = Reg(UInt(config.pcWidth bits)) init(0)
  val brdly  = Reg(UInt(config.pcWidth bits)) init(0)  // Branch delay (target address)
  val jpdly  = Reg(UInt(config.pcWidth bits)) init(0)  // Jump delay (target address)
  val ir     = Reg(Bits(config.iWidth bits)) init(0)   // Instruction register
  pc.simPublic()
  ir.simPublic()
  val pcwait = Reg(Bool()) init(False)                  // Wait state flag
  // The freeze boundary is where jpc and jinstr can disagree by one; observing
  // it needs both halves of the freeze condition, not just its result.
  pcwait.simPublic()

  // ==========================================================================
  // PC Increment (Combinational)
  // ==========================================================================

  val pcInc = pc + 1

  // ==========================================================================
  // PC MUX with Priority Logic
  // ==========================================================================
  // Priority (highest to lowest):
  // 1. jfetch='1': Load from jpaddr (Java bytecode dispatch)
  // 2. br='1': Load from brdly (branch target)
  // 3. jmp='1': Load from jpdly (jump target)
  // 4. pcwait='1' AND bsy='1': Hold current PC (wait stall -- applied by the freeze below)
  // 5. Default: Increment PC (pc + 1)

  // pcNext: the next PC WITHOUT EITHER STALL. pcMux is pcNext overridden by the
  // freeze below, whose condition is the whole of priority 4 (`pcwait && bsy`)
  // plus extStall and which wins over every arm here -- so a `pcwait && bsy`
  // arm in this chain could never decide pcMux, and leaving it out changes
  // nothing. Leaving it IN put the stack cache on the ROM address anyway:
  // `bsy` includes stackRotBusy (JopPipeline), the same signal as extStall.
  val pcNext = UInt(config.pcWidth bits)
  when(jfetch) {
    pcNext := io.jpaddr
  }.elsewhen(io.br) {
    pcNext := brdly
  }.elsewhen(io.jmp) {
    pcNext := jpdly
  }.otherwise {
    pcNext := pcInc  // Normal increment
  }
  pcMux := pcNext

  // ==========================================================================
  // Clocked Logic
  // ==========================================================================

  // ROM ADDRESS REGISTER: loads pcNext, and the freeze below only HOLDS it --
  // status item 163. It used to load pcMux, whose freeze arm (`pcMux := pc`)
  // put the stack cache's rotBusy IN FRONT of the address: rotBusy -> freeze
  // (fanout ~200) -> three LUTs of pcMux -> the ROM BRAM's ADDRARDADDR, the tail
  // of the worst path on every stack-cache Artix-7 build (item 163 family A;
  // xc7a100tDbEth -0.313 ns, item 168). Same value every cycle: romAddrReg
  // always equals pc (both load pcMux, both reset to 0, both hold in a freeze),
  // so during a freeze pcMux = pc = romAddrReg and holding is what it did
  // anyway; out of a freeze pcMux = pcNext. Now the freeze -- the wait stall
  // and extStall alike -- is the register's ENABLE alone, which the BRAM takes
  // on its enable pin rather than through the address logic.
  romAddrReg := pcNext

  // IR and pcwait update (no reset needed per original VHDL)
  ir := romInstr

  // Decode wait instruction from unregistered ROM output
  pcwait := False
  when(romInstr === B(config.waitOpcode, config.iWidth bits)) {
    pcwait := True
  }

  // PC and offset register update (with async reset behavior)
  when(clockDomain.isResetActive) {
    pc    := 0
    brdly := 0
    jpdly := 0
  }.otherwise {
    // 6-bit signed branch offset from ir[5:0]
    val branchOffset = ir(5 downto 0).asSInt.resize(config.pcWidth bits)
    brdly := (pc.asSInt + branchOffset).asUInt

    // 9-bit signed jump offset from ir[iWidth-2:0] (bits 8:0)
    val jumpOffset = ir(config.iWidth - 2 downto 0).asSInt.resize(config.pcWidth bits)
    jpdly := (pc.asSInt + jumpOffset).asUInt

    pc := pcMux
  }

  // ==========================================================================
  // Pipeline Freeze During Memory Stall
  // ==========================================================================
  //
  // When the ROM outputs a "wait" instruction (0x101) and the memory
  // controller is busy, freeze the entire fetch stage. This holds PC, IR,
  // romAddrReg, and pcwait until bsy goes low.
  //
  // The JOP microcode uses DOUBLE wait instructions (e.g., at PCs 01da-01db
  // and 0195-0196) to ensure both the decode and execute/stack stages are
  // properly stalled:
  // - 1st wait: sets pcwait register (takes effect next cycle). Decode still
  //   processes the previous instruction (last real operation before freeze).
  // - 2nd wait: pcwait is now True. If bsy=True, pipeline freezes. IR holds
  //   the 1st wait instruction (NOP for decode), so decode sees NOP.
  //
  // extStall: unconditional freeze from external source (stack cache rotation).
  // Unlike wait-based stall, this can freeze on any instruction. On the un-stall
  // cycle, the frozen instruction replays and the pipeline resumes normally.
  //
  // Last-assignment-wins in SpinalHDL: this overrides the assignments above.
  when((pcwait && io.bsy) || io.extStall) {
    pcMux      := pc          // Hold ROM input (AlteraLpm feeds pcMux to ROM)
    romAddrReg := romAddrReg  // Hold ROM address (Generic feeds romAddrReg to ROM)
    ir         := ir          // Hold IR
    pcwait     := pcwait      // Hold pcwait state (preserve, not force True)
    pc         := pc          // Hold PC
    // HOLD THE PENDING BRANCH AND JUMP TARGETS TOO — status item 133.
    //
    // These were the two registers the freeze did not hold, and leaving them
    // free is not neutral: `brdly := pc + ir(5..0)` is recomputed EVERY cycle,
    // so during a freeze it is recomputed from the HELD pc and the HELD ir. The
    // held ir is whichever instruction was in flight when the freeze landed —
    // for a branch's delay slot that is a `nop`, offset 0 — so `brdly` becomes
    // `pc + 0`, i.e. "here". A branch latched before the freeze then applies to
    // the address the core is already sitting at, and the next cycle falls
    // through to the instruction after the delay slots. The branch is not
    // delayed, it is DESTROYED.
    //
    // `decode.io.br` survives (`brReg` is held by `when(!io.stall)`,
    // DecodeStage.scala:410) and `pcMux := brdly` does fire when the freeze
    // lifts, which is what made this so hard to see: everything that looks like
    // the branch mechanism is intact and only its target has been overwritten.
    //
    // WHY THE WAIT-STALL ARM NEVER SHOWED IT. `pcwait && io.bsy` can only
    // freeze ON A `wait` INSTRUCTION, and no branch is ever in flight there, so
    // for that arm clobbering brdly is harmless. `extStall` freezes on ANY
    // instruction — the comment above says so — which is why the stack cache is
    // what exposed a latent bug in the shared freeze.
    //
    // ON HARDWARE this knocked a parked core out of the microcode `cpux_loop`
    // and into `cpu0_load`, the serial downloader, so core 1 never reached
    // main(): 6 of 7 runs on the Wukong SMP + stack-cache build. Red-proved by
    // MicrocodeParkLoopFreezeTest, which drives the real park loop and sweeps
    // the freeze across every cycle of it.
    brdly      := brdly       // Hold pending branch target
    jpdly      := jpdly       // Hold pending jump target
  }

  // ==========================================================================
  // Output Assignments
  // ==========================================================================

  // Exactly the condition of the freeze `when` below — the same expression, so
  // the two cannot drift apart.
  io.frozen := (pcwait && io.bsy) || io.extStall
  io.atWait := pcwait
  io.nxt    := jfetch
  io.opd    := jopdfetch
  io.dout   := ir

  // Debug outputs
  io.pc_out := pc
  io.ir_out := ir

  // ==========================================================================
  // Pipeline API Integration (for downstream stages)
  // ==========================================================================

  /**
   * Pipeline node for downstream connection.
   *
   * This node exposes the fetch stage outputs as Pipeline API payloads
   * that can be connected to downstream stages using StageLink.
   *
   * Usage in a pipeline:
   *   val fetchStage = FetchStage(config)
   *   val decodeNode = Node()
   *   val link = StageLink(fetchStage.outputNode, decodeNode)
   *   Builder(link)
   *
   * Note: The outputNode must be connected to a downstream stage and built
   * via Builder() when used in a pipeline. For standalone testing, use
   * FetchStage standalone which does not include the Pipeline API node.
   */
  val outputNode = Node()

  // Create payload instances for this configuration
  val PC_PAYLOAD = FetchPayloads.PC(config)
  val INSTR_PAYLOAD = FetchPayloads.INSTRUCTION(config)

  // Export payloads to output node
  outputNode(PC_PAYLOAD) := pc
  outputNode(INSTR_PAYLOAD) := ir
  outputNode(FetchPayloads.JFETCH) := jfetch
  outputNode(FetchPayloads.JOPDFETCH) := jopdfetch
  outputNode(FetchPayloads.PC_WAIT) := pcwait

  // Valid signal - fetch is always producing valid output after reset
  outputNode.valid := True

  // Ready signal - always accept for standalone operation
  // This provides a default; in a real pipeline it will be driven by downstream
  outputNode.ready := True

  // ==========================================================================
  // Helper Functions
  // ==========================================================================

  /**
   * Initialize ROM with default test pattern
   * Matches the original VHDL test pattern
   */
  private def initDefaultRom(): Seq[Bits] = {
    val rom = Array.fill(config.romDepth)(B(0, config.romWidth bits))

    def setRom(addr: Int, jf: Int, jod: Int, instr: Int): Unit = {
      val value = (jf << (config.iWidth + 1)) | (jod << config.iWidth) | instr
      rom(addr) = B(value, config.romWidth bits)
    }

    // Address 0: NOP (skipped during reset)
    setRom(0, 0, 0, 0x000)

    // Address 1: Regular NOP instruction
    setRom(1, 0, 0, 0x000)

    // Address 2: Wait instruction (0x101)
    setRom(2, 0, 0, 0x101)

    // Address 3: Branch offset +5 in bits [5:0]
    setRom(3, 0, 0, 0x005)

    // Address 4: Branch offset -3 in bits [5:0] (0x3D = 0b111101)
    setRom(4, 0, 0, 0x03D)

    // Address 5: Jump offset +10 in bits [8:0]
    setRom(5, 0, 0, 0x00A)

    // Address 6-8: Sequential test values
    setRom(6, 0, 0, 0x006)
    setRom(7, 0, 0, 0x007)
    setRom(8, 0, 0, 0x008)

    // Address 9: Jump offset -5 in bits [8:0] (0x1FB = 0b111111011)
    setRom(9, 0, 0, 0x1FB)

    // Address 10: Distinct pattern
    setRom(10, 0, 0, 0x2AA)

    // Address 11: Another wait instruction
    setRom(11, 0, 0, 0x101)

    // Address 12-15: Sequence markers
    for (i <- 12 to 15) {
      setRom(i, 0, 0, i)
    }

    // Address 16-31: Incrementing pattern
    for (i <- 16 to 31) {
      setRom(i, 0, 0, i)
    }

    // Address 32: Branch offset +31 (max positive 6-bit)
    setRom(32, 0, 0, 0x01F)

    // Address 50: jfetch=1 instruction
    setRom(50, 1, 0, 0x000)

    // Address 51: jopdfetch=1 instruction
    setRom(51, 0, 1, 0x000)

    // Address 52: Both jfetch=1 and jopdfetch=1
    setRom(52, 1, 1, 0x000)

    // Address 64: Branch offset -32 (max negative 6-bit)
    setRom(64, 0, 0, 0x020)

    // Address 100: Jump offset +255 (max positive 9-bit)
    setRom(100, 0, 0, 0x0FF)

    // Address 300: Jump offset -256 (max negative 9-bit)
    setRom(300, 0, 0, 0x100)

    // Address 1023: Max PC (wraparound test)
    setRom(1023, 0, 0, 0x3FF)

    rom.toSeq
  }
}

/**
 * Generate Verilog for synthesis
 */
object FetchStageVerilog extends App {
  val config = SpinalConfig(
    targetDirectory = jop.generate.BuildLayout.default.standaloneDir("FetchStage"),
    defaultClockDomainFrequency = FixedFrequency(100 MHz)
  )

  config.generateVerilog(FetchStage())
    .printPruned()

  println(s"FetchStage Verilog generated at: ${jop.generate.BuildLayout.default.standaloneDir("FetchStage")}/FetchStage.v")
}
