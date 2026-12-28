// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.pipeline

import spinal.core._
import spinal.core.sim._
import jop.core.Shift
import jop.config.MemoryStyle

/**
 * Stack Cache Configuration (3-bank rotating stack cache with DMA spill/fill)
 *
 * When present, the stack is split into:
 *   - scratchRam: 64 entries (addresses 0-63), never rotated
 *   - 3 bank RAMs: each 192 usable entries (256 physical, 192 used)
 *
 * SP/VP/AR widen to `virtualSpWidth` bits for virtual addressing across multiple banks.
 * Banks are rotated via DMA spill/fill to external memory when SP crosses
 * bank boundaries.
 *
 * @param numBanks        Number of bank RAMs (3 = active + ready + anti-thrash)
 * @param bankSize        Usable entries per bank (192 = 256 - 64 scratch)
 * @param scratchSize     Scratch/constants area size (64 entries, addresses 0-63)
 * @param virtualSpWidth  Width of virtual SP/VP/AR registers (StackCacheConfig.pointerWidth)
 * @param spillBaseAddr   Base word address in external memory for stack spill area
 * @param burstLen        DMA burst length in words (4 for SDR, 8 for DDR3)
 * @param wordAddrWidth   Word address width (addressWidth - 2 type bits)
 */
case class StackCacheConfig(
  numBanks: Int = 3,
  bankSize: Int = 192,
  scratchSize: Int = 64,
  virtualSpWidth: Int = 16,
  spillBaseAddr: Int = 0x780000,
  /** Words of spill region this core owns, from `stackRegionWordsPerCore`.
    *
    * THE STACK HAS TO HAVE AN EDGE. A virtual SP of 16 bits can
    * address 65,472 words above scratch, while the region reserved per core is
    * 8,192 by default. Nothing checked the two against each other: the only guard is
    * `stackRegionWordsPerCore > 0` (JopCoreConfig.scala:448). Past the region a
    * core's spill address runs into the NEXT core's region -- the bases are
    * carved downward from the top of memory, `memWords - (cpuId+1)*words` -- or
    * off the end of memory for core 0. Silently, because a spill is just a DMA
    * write.
    *
    * 0 means "unbounded", used only when spillBaseAddrOverride supplies a base
    * whose extent this config cannot know. Status item 133. */
  spillWords: Int = 0,
  burstLen: Int = 4,
  wordAddrWidth: Int = 24
) {
  require(numBanks == 3, "Only 3-bank configuration supported")
  require(bankSize > 0 && bankSize <= 256, "Bank size must be 1-256")
  require(scratchSize == 64, "Scratch size must be 64 (fixed by JOP microcode)")

  /** Words left between the overflow limit and the region's end -- status
    * item 185. Recovery runs ON TOP of the overflowed stack (JVMHelp.except()
    * no longer moves SP on a cached core), so this must hold the frame that
    * crossed the limit (it is pushed whole before the exception is taken: up
    * to ~67 words, 31 locals + 31 stack + linkage) plus except() ->
    * handleException() -> f_athrow() -> f_instanceof(). Measured 2026-12-06:
    * 51 words past the limit for a small overflowing frame. The old 16 was
    * never enough -- recovery would have run past the region's end. */
  def overflowHeadroom: Int = 128
  require(virtualSpWidth >= 8 && virtualSpWidth <= 24, "Virtual SP width must be 8-24")
  // THE POINTER REACHES PAST THE STACK'S END, by the two banks that can lie
  // there (status item 227). With fewer bits it comes round to the bottom, and
  // `hasEdge` finds no edge to fault at: the 65,536 words of a 16-bit pointer
  // end at 65,600.
  require(spillWords == 0 || scratchSize + spillWords + 2 * bankSize <= (1 << virtualSpWidth),
    s"a stack of $spillWords words needs a pointer of more than $virtualSpWidth bits")
  require(burstLen == 0 || (burstLen >= 2 && (burstLen & (burstLen - 1)) == 0),
    "burstLen must be 0 or power-of-2 >= 2")
  // A burst stays in its aligned block, as the SDRAM bridges need of a write burst
  // (status item 228): the pages begin at one.
  require(burstLen == 0 || (spillBaseAddr % burstLen == 0 && bankSize % burstLen == 0),
    s"pages of $bankSize words from word $spillBaseAddr do not begin at a burst of $burstLen")

  /** Physical RAM entries per bank (M9K = 256 words) */
  def bankPhysicalSize: Int = 256

  /** Total virtual stack entries (limited by virtualSpWidth) */
  def maxVirtualAddr: Int = (1 << virtualSpWidth) - 1

  /** Number of DMA bursts to transfer one full bank */
  def burstsPerBank: Int = if (burstLen > 0) bankSize / burstLen else bankSize

  // `prefillThreshold` was declared here (`bankSize / 4`, "when SP enters lower
  // quarter of active bank, pre-fill previous") and REFERENCED NOWHERE. Deleted
  // 2026-10-01, status item 133.
  //
  // It was a leftover constant, not a missing feature. Prefill would have
  // anticipated a window miss; every miss is already handled correctly by the
  // DEMAND path, which reassigns a victim to `activeBase - bankSize` and fills it
  // from memory, spilling first if dirty (:846-860), with `rotBusy` freezing fetch
  // and decode throughout (JopPipeline.scala:204-205). So the missing access is
  // retried against correct data rather than answered wrongly — prefill would
  // have been a latency optimisation and nothing more.
  //
  // Deleted rather than left in place because a declared threshold that nothing
  // reads is indistinguishable, to a later reader, from a mechanism that exists.
}

object StackCacheConfig {
  /** The stack pointer's width for a stack of `spillWords` words: 16 bits, or
    * what reaches two banks past its end. */
  def pointerWidth(spillWords: Int): Int =
    log2Up(BigInt(64) + spillWords + 2 * 192).max(16)
}

/**
 * Stack Stage Configuration
 *
 * Configures the stack/execute stage parameters.
 *
 * @param width     Data word width (default: 32)
 * @param jpcWidth  Java bytecode PC width (default: 10)
 * @param ramWidth  Stack RAM address width (default: 8, giving 256 entries)
 * @param cacheConfig Optional stack cache configuration (None = original single-RAM)
 */
case class StackConfig(
  width: Int = 32,
  jpcWidth: Int = 11,
  ramWidth: Int = 8,
  cacheConfig: Option[StackCacheConfig] = None,
  useDspMul: Boolean = false,
  useSyncRam: Boolean = false,  // true = readSync (BRAM inference), false = readAsync
  memoryStyle: MemoryStyle = MemoryStyle.Generic,  // AlteraLpm = lpm_ram_dp BlackBox with .mif
  overflowMargin: Int = 16,
  debug: Boolean = false
) {
  require(width == 32, "Data width must be 32 bits")
  require(jpcWidth >= 10 && jpcWidth <= 16, "JPC width must be between 10 and 16 bits")
  require(ramWidth > 0 && ramWidth <= 16, "RAM width must be between 1 and 16")

  require(overflowMargin > 0 && overflowMargin < (1 << ramWidth) - 64,
    s"overflow margin $overflowMargin leaves no stack in a ${1 << ramWidth}-word RAM")

  /** Stack overflow threshold, single-RAM mode: spOv is `sp >= this`. The
    * margin above it must hold the largest one-step SP jump, an invoke's
    * `stsp` of up to 31 locals plus its 5-word frame, or that jump lands past
    * the top of the RAM, wraps into the microcode scratch and is never seen
    * (item 197). 16 does not; JopCoreConfig picks 64 for a RAM of 512 words
    * or more. */
  def stackOverflowThreshold: Int = (1 << ramWidth) - 1 - overflowMargin

  /** The positions there are, the microcode's 64 included. */
  def words: Int = cacheConfig.fold(1 << ramWidth)(cc => cc.scratchSize + cc.spillWords)

  /** The SP at which this core raises spOv, in either mode -- `Const.STACK_LIMIT`. */
  def overflowLimit: Int = cacheConfig match {
    case Some(cc) if cc.spillWords > 0 => cc.scratchSize + cc.spillWords - cc.overflowHeadroom
    case Some(_)                       => (1 << cacheConfig.get.virtualSpWidth) - 1
    case None                          => stackOverflowThreshold
  }

  /** Initial stack pointer value */
  def initialSP: Int = 128

  /** Effective SP width: the stack cache's, ramWidth without one */
  def spWidth: Int = cacheConfig.map(_.virtualSpWidth).getOrElse(ramWidth)

  /** rmux width: max of (jpcWidth+1, spWidth) to accommodate widened SP/VP */
  def rmuxWidth: Int = (jpcWidth + 1).max(spWidth)

  /** Whether stack cache is enabled */
  def useStackCache: Boolean = cacheConfig.isDefined
}

/**
 * ALU Flags Bundle
 *
 * Contains the flag outputs from the ALU.
 */
case class AluFlags() extends Bundle {
  val zf = Bool()   // Zero flag (A == 0)
  val nf = Bool()   // Negative flag (A[31])
  val eq = Bool()   // Equal flag (A == B)
  val lt = Bool()   // Less-than flag (from 33-bit subtract)
}

/**
 * Stack/Execute Stage
 *
 * Implements the execute stage of the JOP microcode pipeline using SpinalHDL.
 *
 * When stack cache is disabled (cacheConfig = None):
 *   Original single-RAM design with ramWidth-bit SP/VP/AR registers.
 *
 * When stack cache is enabled (cacheConfig = Some(...)):
 *   3-bank rotating stack cache with SP/VP/AR registers of 16 bits or more.
 *   Scratch RAM (64 entries, addresses 0-63) is separate and never rotated.
 *   3 bank RAMs (256 entries each, 192 usable) cover the virtual stack space.
 *   DMA spill/fill to external memory when SP crosses bank boundaries.
 *
 * @param config Stack stage configuration
 */
case class StackStage(
  config: StackConfig = StackConfig(),
  ramInit: Option[Seq[BigInt]] = None
) extends Component {

  val spWidth = config.spWidth
  val useCache = config.useStackCache

  val io = new Bundle {
    // Data Inputs
    val din    = in Bits(config.width bits)
    val dirAddr = in UInt(config.ramWidth bits)       // Direct RAM address from decode (scratch only)
    val opd = in Bits(16 bits)
    val jpc = in UInt(config.jpcWidth + 1 bits)

    // ALU Control Inputs (from decode stage)
    val selSub  = in Bool()
    val selAmux = in Bool()
    val enaA    = in Bool()
    val selBmux = in Bool()
    val selLog  = in Bits(2 bits)
    val selShf  = in Bits(2 bits)
    val selLmux = in Bits(3 bits)
    val selImux = in Bits(2 bits)
    val selRmux = in Bits(2 bits)
    val selSmux = in Bits(2 bits)

    val selMmux = in Bool()
    val selRda  = in Bits(3 bits)
    val selWra  = in Bits(3 bits)

    val wrEna   = in Bool()
    val enaB    = in Bool()
    val enaVp   = in Bool()
    val enaAr   = in Bool()

    // Debug: direct RAM read port for verification (scratch only)
    val debugRamAddr = in UInt(config.ramWidth bits)
    val debugRamData = out Bits(config.width bits)

    // Debug: direct RAM write port for simulation initialization
    val debugRamWrAddr = in UInt(config.ramWidth bits)
    val debugRamWrData = in Bits(config.width bits)
    val debugRamWrEn = in Bool()

    // Debug: stack pointer and write address for tracking (spWidth)
    val debugSp = out UInt(spWidth bits)
    val debugVp = out UInt(spWidth bits)
    val debugAr = out UInt(spWidth bits)
    val debugWrAddr = out UInt(spWidth bits)
    val debugWrEn = out Bool()
    val debugRdAddrReg = out UInt(spWidth bits)
    val debugRamDout = out Bits(config.width bits)

    // Outputs
    val spOv    = out Bool()
    /** A stop-the-world is in force: write every dirty bank out, so this core's
      * whole stack is readable from main memory by the collector. Status item
      * 133 -- the cross-core root port can only answer for scratch. */
    val gcFlushReq  = in Bool()
    /** No bank holds data that main memory does not. True immediately when the
      * cache is idle or clean, so a core with nothing to flush does not delay
      * the collector. */
    val gcFlushDone = out Bool()
    /** No stack write in flight: the instruction the decode stage has handed
      * over writes nothing, and no delayed write is pending. A write lands a
      * cycle after decode, and the bank it dirties shows a cycle after that,
      * so a core whose fetch has just frozen can still mark a bank dirty --
      * after `gcFlushDone` already read true (item 165). */
    val writesQuiet = out Bool()
    val zf      = out Bool()
    val nf      = out Bool()
    val eq      = out Bool()
    val lt      = out Bool()
    val aout    = out Bits(config.width bits)
    val bout    = out Bits(config.width bits)
    /** A's next value and its load enable: `a` takes `aNext` at the edge
      * where `aLoad` is high, and at no other. For state that must change
      * exactly when A does -- JopCore's registered decodes of A (item 41). */
    val aNext   = out Bits(config.width bits)
    val aLoad   = out Bool()

    // === Stack Cache Ports (only when enabled) ===
    val rotationBusy = if (useCache) Some(out Bool()) else None

    // DMA bank RAM access (from StackCacheDma)
    val dmaBankRdAddr  = if (useCache) Some(in UInt(8 bits)) else None
    val dmaBankRdData  = if (useCache) Some(out Bits(config.width bits)) else None
    val dmaBankWrAddr  = if (useCache) Some(in UInt(8 bits)) else None
    val dmaBankWrData  = if (useCache) Some(in Bits(config.width bits)) else None
    val dmaBankWrEn    = if (useCache) Some(in Bool()) else None
    val dmaBankSelect  = if (useCache) Some(in UInt(2 bits)) else None

    // DMA control (to StackCacheDma)
    val dmaStart     = if (useCache) Some(out Bool()) else None
    val dmaIsSpill   = if (useCache) Some(out Bool()) else None
    val dmaExtAddr   = if (useCache) Some(out UInt((config.cacheConfig.get.wordAddrWidth + 2) bits)) else None
    val dmaWordCount = if (useCache) Some(out UInt(8 bits)) else None
    val dmaBank      = if (useCache) Some(out UInt(2 bits)) else None
    // One word to or from the spill region, for an AR access the window does
    // not cover (item 133; see the AR controller below)
    val dmaSingle       = if (useCache) Some(out Bool()) else None
    val dmaSingleWrData = if (useCache) Some(out Bits(config.width bits)) else None
    val dmaSingleRdData = if (useCache) Some(in Bits(config.width bits)) else None

    // DMA status (from StackCacheDma)
    val dmaBusy = if (useCache) Some(in Bool()) else None
    val dmaDone = if (useCache) Some(in Bool()) else None

    // Stack cache debug outputs (for simulation)
    val scDebugRotState     = if (useCache) Some(out UInt(4 bits)) else None
    val scDebugActiveBankIdx = if (useCache) Some(out UInt(2 bits)) else None
    val scDebugBankBase     = if (useCache) Some(out Vec(UInt(spWidth bits), 3)) else None
    val scDebugBankResident = if (useCache) Some(out Bits(3 bits)) else None
    val scDebugBankDirty    = if (useCache) Some(out Bits(3 bits)) else None
    val scDebugNeedsRot     = if (useCache) Some(out Bool()) else None
    // The shadow registers match what they shadow (item 163; see `shadowsAgree`)
    val scDebugShadowsOk    = if (useCache) Some(out Bool()) else None

    // Write-snoop debug: observe every bank write (for debugging stack cache issues)
    val scDebugPipeWrAddr = if (useCache) Some(out UInt(spWidth bits)) else None
    val scDebugPipeWrData = if (useCache) Some(out Bits(config.width bits)) else None
    val scDebugPipeWrEn   = if (useCache) Some(out Bool()) else None

    // VP+0 value readback: reads bank RAM at virtual address vp0 every cycle
    val scDebugVp0Data = if (useCache) Some(out Bits(config.width bits)) else None

    // Pipeline decode debug (for tracing A/B source during corruption)
    val debugEnaA     = out Bool()
    val debugSelLmux  = out Bits(3 bits)
    val debugEnaB     = out Bool()
    val debugSelBmux  = out Bool()
    val debugRamDoutVal = out Bits(config.width bits)
    val debugLmuxVal    = out Bits(config.width bits)

    /** The debugger's way to a word of the stack, wherever it is: the RAM, a bank, or
      * the spill region. Only while the core is on a `wait`, where the pipeline itself
      * asks for nothing. `dbgRead` is held until `dbgDone`, a cycle in which `dbgWord` is
      * the word; `dbgWrite` until `dbgDone` too, and what it writes has landed once
      * `writesQuiet` and not `rotationBusy`. */
    val dbgAt    = config.debug generate in(UInt(spWidth bits))
    val dbgRead  = config.debug generate in(Bool())
    val dbgWrite = config.debug generate in(Bool())
    val dbgData  = config.debug generate in(Bits(config.width bits))
    val dbgWord  = config.debug generate out(Bits(config.width bits))
    val dbgDone  = config.debug generate out(Bool())

    // DSP multiply trigger (only when useDspMul enabled)
    val dspMulTrigger = if (config.useDspMul) Some(in Bool()) else None
  }

  // ==========================================================================
  // Internal Registers (widened to spWidth for stack cache)
  // ==========================================================================

  val a = Reg(Bits(config.width bits)) init(0)
  val b = Reg(Bits(config.width bits)) init(0)

  val sp  = Reg(UInt(spWidth bits)) init(config.initialSP)
  val spp = Reg(UInt(spWidth bits)) init(config.initialSP + 1)
  val spm = Reg(UInt(spWidth bits)) init(config.initialSP - 1)

  val vp0 = Reg(UInt(spWidth bits)) init(0)
  val vp1 = Reg(UInt(spWidth bits)) init(0)
  val vp2 = Reg(UInt(spWidth bits)) init(0)
  val vp3 = Reg(UInt(spWidth bits)) init(0)

  val ar = Reg(UInt(spWidth bits)) init(0)

  // Mark key signals for waveform visibility (prevent Verilator pruning)
  Seq(a, b).foreach(_.simPublic())
  Seq(sp, spp, spm, vp0, vp1, vp2, vp3, ar).foreach(_.simPublic())
  val vpadd = Reg(UInt(spWidth bits)) init(0)

  val opddly = Reg(Bits(16 bits)) init(0)
  val immval = Reg(Bits(config.width bits)) init(0)

  val spOvReg = Reg(Bool()) init(False)

  // Rotation busy signal (False when cache disabled)
  val rotBusy = if (useCache) Bool() else False
  // Delayed rotBusy: registered decode effects (A/B/VP/AR/vpadd/pipeWrEn) are from
  // I_{T-1}, one cycle behind the combinational rotBusy which fires from I_T.
  // Using rotBusyDly allows I_{T-1}'s registered effects to complete on the first
  // stall cycle before gating kicks in.
  val rotBusyDly = RegNext(rotBusy) init(False)
  rotBusyDly.simPublic()

  // An AR access past this core's spill region (item 133): raised as EXC_SPOV
  // through `spOv`. Only the cached design has a region edge.
  val arFault = if (useCache) Some(Bool()) else None
  // How many AR accesses were served from the spill region: proof for the
  // simulations that the path ran, not only that results came out right.
  // Members (not block-local) so a testbench can read them; no loads, so
  // synthesis drops them. Absent without a cache, so a non-cache build's
  // Verilog is unchanged.
  val aroundReads  = if (useCache) Some(Reg(UInt(32 bits)) init(0)) else None
  val aroundWrites = if (useCache) Some(Reg(UInt(32 bits)) init(0)) else None
  aroundReads.foreach(_.simPublic())
  aroundWrites.foreach(_.simPublic())

  // ==========================================================================
  // Barrel Shifter Instance
  // ==========================================================================

  val shifter = Shift(config.width)
  shifter.io.din := b.asUInt
  shifter.io.off := a(4 downto 0).asUInt
  shifter.io.shtyp := io.selShf
  val sout = shifter.io.dout.asBits

  // ==========================================================================
  // DSP Multiplier (only when useDspMul enabled)
  // ==========================================================================
  // Registered 32x32→64 multiply. On dspMulTrigger, latches a*b into result
  // register using pre-edge operand values. Result is stable next cycle for
  // lddsp/lddsph to read via lmux slots 110/111.
  val dspMulResult = if (config.useDspMul) {
    val result = Reg(UInt(64 bits)) init(0)
    when(io.dspMulTrigger.get) {
      result := (a.asSInt * b.asSInt).resize(64).asUInt
    }
    Some(result)
  } else None

  // ==========================================================================
  // Stack Pointer Mux (smux) — computed early for rotation controller
  // ==========================================================================

  val smuxSignal = UInt(spWidth bits)
  switch(io.selSmux) {
    is(B"2'b00") { smuxSignal := sp }
    is(B"2'b01") { smuxSignal := spm }
    is(B"2'b10") { smuxSignal := spp }
    is(B"2'b11") { smuxSignal := a(spWidth - 1 downto 0).asUInt }
  }

  // ==========================================================================
  // Read/Write Address Signals (spWidth)
  // ==========================================================================

  val rdaddr = UInt(spWidth bits)
  val wraddr = UInt(spWidth bits)
  rdaddr.simPublic()
  wraddr.simPublic()

  // Memory data mux
  val mmux = Bits(config.width bits)
  mmux.simPublic()
  when(io.selMmux === False) {
    mmux := a
  } otherwise {
    mmux := b
  }

  // The debugger's accesses take the program's own way, a cycle after they are asked for:
  // a read is one by AR, a write one by `stmi`, whose data comes a cycle after its address.
  // Nothing is asked for in the cycle of `dbgDone` and the next, by when it is known that
  // there is no more to do: a word off the chip would be fetched again, for the next read.
  val dbgOver   = config.debug generate (io.dbgDone || RegNext(io.dbgDone).init(False))
  val dbgReads  = config.debug generate (io.dbgRead && RegNext(io.dbgRead).init(False) && !dbgOver)
  val dbgWrites = config.debug generate (io.dbgWrite && !rotBusy && !dbgOver)
  if (config.debug) {
    val read = RegNext(dbgReads && !rotBusy) init(False)
    val written = RegNext(dbgWrites) init(False)
    io.dbgDone := read || written
    when(written) { mmux := io.dbgData }
  }
  val wrEna = if (config.debug) io.wrEna || dbgWrites else io.wrEna

  // Write delay (1 cycle, matching VHDL aram.vhd)
  // Gate during rotation to preserve the in-flight write from the previous
  // instruction.  Without gating, wrEnaDly advances during the stall,
  // permanently losing the previous instruction's write (suppressed by
  // pipeWrEn = wrEnaDly && !rotBusy).  On un-stall the preserved write fires.
  val wrEnaDly = Reg(Bool()) init(False)
  val wrAddrDly = Reg(UInt(spWidth bits)) init(0)
  wrEnaDly.simPublic()
  wrAddrDly.simPublic()
  when(!rotBusy) {
    wrEnaDly := wrEna
    wrAddrDly := wraddr
  }
  io.writesQuiet := !wrEna && !wrEnaDly

  // ==========================================================================
  // Stack RAM Subsystem (conditional: single-RAM or multi-bank)
  // ==========================================================================

  val ramDout = Bits(config.width bits)
  ramDout.simPublic()
  if (config.debug) io.dbgWord := ramDout
  val ramRdaddrReg = Reg(UInt(spWidth bits)) init(0)
  ramRdaddrReg.simPublic()
  // Gate during rotation: keeps registered read address aligned with the gated
  // registered decode (both from the pre-stall instruction).  Without gating,
  // ramRdaddrReg advances to the stall-trigger instruction's address while the
  // registered decode stays at the previous instruction's values — causing A to
  // load data from the wrong stack address.
  when(!rotBusy) {
    ramRdaddrReg := rdaddr
  }

  if (!useCache) {
    // ------------------------------------------------------------------
    // Original Single-RAM Design
    // ------------------------------------------------------------------

    val (ramOut, debugOut) = config.memoryStyle.createRam(
      width = config.width, addrWidth = config.ramWidth,
      spWidth = spWidth, useSyncRam = config.useSyncRam,
      wrAddr = wraddr, wrEna = wrEna,
      wrAddrDly = wrAddrDly, wrEnaDly = wrEnaDly,
      wrData = mmux,
      rdAddr = rdaddr, rdAddrReg = ramRdaddrReg,
      debugAddr = io.debugRamAddr, debugWrEn = io.debugRamWrEn,
      debugWrAddr = io.debugRamWrAddr, debugWrData = io.debugRamWrData,
      initData = ramInit
    )
    ramDout := ramOut
    io.debugRamData := debugOut
    // No cache: the stack IS the RAM, and the root port reads it directly.
    io.gcFlushDone := True

  } else {
    // ------------------------------------------------------------------
    // Multi-Bank Stack Cache Design
    // ------------------------------------------------------------------

    val cc = config.cacheConfig.get

    // Scratch RAM: 64 entries, addresses 0-63 (never rotated)
    val scratchRam = Mem(Bits(config.width bits), cc.scratchSize)

    // Initialize scratch from ramInit (entries 0-63)
    ramInit.foreach { initData =>
      val scratchInit = initData.take(cc.scratchSize).padTo(cc.scratchSize, BigInt(0))
      scratchRam.init(scratchInit.map { v =>
        val unsigned = if (v < 0) v + (BigInt(1) << config.width) else v
        B(unsigned.toLong, config.width bits)
      })
    }

    // 3 Bank RAMs: 256 entries each (192 usable)
    val bankRams = Seq.fill(cc.numBanks)(Mem(Bits(config.width bits), cc.bankPhysicalSize))

    // Bank descriptor registers
    val bankBaseVAddr = Vec(Reg(UInt(spWidth bits)), cc.numBanks)
    val bankResident  = Vec(Reg(Bool()), cc.numBanks)
    val bankDirty     = Vec(Reg(Bool()), cc.numBanks)
    val activeBankIdx = Reg(UInt(2 bits)) init(0)
    bankBaseVAddr.foreach(_.simPublic())
    bankResident.foreach(_.simPublic())
    activeBankIdx.simPublic()

    // Initial bank layout: bank[i] covers [64 + i*192, 64 + (i+1)*192)
    for (i <- 0 until cc.numBanks) {
      bankBaseVAddr(i).init(cc.scratchSize + i * cc.bankSize)
      bankResident(i).init(True)
      bankDirty(i).init(False)
    }

    // SHADOW REGISTERS -- status item 163 step 1 (family B).
    //
    // Every decision the stack cache takes in the cycle it is needed compares
    // against a bank's END (`base + bankSize`) and the ACTIVE bank's base and
    // end (`bankBaseVAddr(activeBankIdx)`). Computed there, each compare sat
    // behind an adder and, for the active bank, a 3:1 mux of 16-bit registers,
    // on the way to rotBusy and the freeze. They are registers instead, written
    // on the same edge as the value they shadow, so they are never stale:
    //   bankEndVAddr(i) = bankBaseVAddr(i) + bankSize   (wraps as the sum did)
    //   activeBase      = bankBaseVAddr(activeBankIdx)
    //   activeEnd       = activeBase + bankSize
    // `shadowsAgree` checks all three every cycle; the stack-cache sims fail on
    // the first cycle it is false (JopStackCacheTestHarness).
    val bankEndVAddr = Vec(Reg(UInt(spWidth bits)), cc.numBanks)
    for (i <- 0 until cc.numBanks)
      bankEndVAddr(i).init(cc.scratchSize + (i + 1) * cc.bankSize)
    val activeBase = Reg(UInt(spWidth bits)) init(cc.scratchSize)
    val activeEnd  = Reg(UInt(spWidth bits)) init(cc.scratchSize + cc.bankSize)
    def setBankBase(idx: UInt, base: UInt): Unit = {
      bankBaseVAddr(idx) := base
      bankEndVAddr(idx)  := base + cc.bankSize
    }
    def setActive(idx: UInt, base: UInt, end: UInt): Unit = {
      activeBankIdx := idx
      activeBase    := base
      activeEnd     := end
    }
    val shadowsAgree = Bool()
    shadowsAgree := activeBase === bankBaseVAddr(activeBankIdx) &&
                    activeEnd === activeBase + cc.bankSize &&
                    (0 until cc.numBanks).map(i =>
                      bankEndVAddr(i) === bankBaseVAddr(i) + cc.bankSize).reduce(_ && _)
    shadowsAgree.simPublic()

    // Rotation controller state and registers (declared early for bank write MUX)
    object RotState extends SpinalEnum {
      // ROT_START last, so the other states keep their encodings (the sims
      // name states by number).
      val IDLE, SPILL_START, SPILL_WAIT, FILL_START, FILL_WAIT, ZERO_FILL,
          FLUSH_START, FLUSH_WAIT, ROT_START = newElement()
    }

    val rotState = Reg(RotState()) init(RotState.IDLE)
    rotState.simPublic()
    val rotVictimIdx = Reg(UInt(2 bits)) init(0)
    val flushIdx = Reg(UInt(2 bits)) init(0)
    val rotTargetBase = Reg(UInt(spWidth bits)) init(0)
    val rotNeedFill = Reg(Bool()) init(False)
    val zeroFillCnt = Reg(UInt(8 bits)) init(0)

    // AR controller state (item 133), declared here because the read MUX
    // below returns `rdAroundData`. Explained at the controller.
    object ArState extends SpinalEnum {
      val IDLE, RD_START, RD_WAIT, WR_START, WR_WAIT = newElement()
    }
    val arState = Reg(ArState()) init(ArState.IDLE)
    arState.simPublic()
    val rdAroundValid   = Reg(Bool()) init(False)
    val rdAroundData    = Reg(Bits(config.width bits)) init(0)
    val rdAroundAddr    = Reg(UInt(spWidth bits)) init(0)
    val wrAroundPending = Reg(Bool()) init(False)
    val wrAroundAddr    = Reg(UInt(spWidth bits)) init(0)
    val wrAroundData    = Reg(Bits(config.width bits)) init(0)

    // Zero-fill write signal (asserted during ZERO_FILL state, see rotation controller)
    val zeroFillActive = Bool()
    zeroFillActive := False

    // ------------------------------------------------------------------
    // Read Path: parallel read all RAMs, MUX by address translation
    // ------------------------------------------------------------------
    //
    // Address translation (subtract + range check) is computed from rdaddr
    // (pre-register) and registered before the RAM read + MUX.  This splits
    // the critical path that previously caused a -5.5 ns setup violation on
    // Cyclone IV at 80 MHz: the subtract/compare now settles before the
    // register edge, and only readAsync/readSync + MUX runs after it.
    //
    // Total latency is unchanged — one register stage between rdaddr and
    // ramDout in both sync and async modes.
    // ------------------------------------------------------------------

    val bankRdDout = Vec(Bits(config.width bits), cc.numBanks)

    // Pre-register: address translation from rdaddr (combinational, shared
    // by sync read path, async read path, and sync write-through bypass)
    val rdIsScratchComb = rdaddr < cc.scratchSize
    val scratchAddrComb = rdaddr.resize(log2Up(cc.scratchSize))
    val bankRdPhysAddrComb = Vec(UInt(8 bits), cc.numBanks)
    val bankRdHitComb = Vec(Bool(), cc.numBanks)
    for (i <- 0 until cc.numBanks) {
      bankRdPhysAddrComb(i) := (rdaddr - bankBaseVAddr(i)).resize(8)
      bankRdHitComb(i) := rdaddr >= bankBaseVAddr(i) &&
                           rdaddr < bankEndVAddr(i) &&
                           bankResident(i)
    }

    if (config.useSyncRam) {
      // ---- SYNC READ PATH ----
      // readSync internal register captures the pre-computed physical address.
      // Pipeline and DMA reads share one readSync port per bank (mutually exclusive).

      val dmaRdAddr = io.dmaBankRdAddr.get

      // Shared readSync port: MUX pipeline vs DMA address (mutually exclusive)
      for (i <- 0 until cc.numBanks) {
        val bankAddr = Mux(rotBusy, dmaRdAddr, bankRdPhysAddrComb(i))
        bankRdDout(i) := bankRams(i).readSync(bankAddr)
      }
      val scratchDout = scratchRam.readSync(scratchAddrComb)

      // Register hit signals to align with 1-cycle readSync output latency.
      // During rotBusy, rdaddr is driven from frozen registers (decode gated),
      // so bankRdHitComb stays stable — RegNext naturally holds correct values.
      val rdIsScratch = RegNext(rdIsScratchComb) init(True)
      val bankRdHit = Vec(Bool(), cc.numBanks)
      for (i <- 0 until cc.numBanks) {
        bankRdHit(i) := RegNext(bankRdHitComb(i)) init(False)
      }

      // MUX: scratch takes priority, then banks.
      // Write-through bypass is applied later (after pipeWr* variables are defined).
      // No RAM hit: the word the AR controller fetched from the spill region
      // (item 133), which is 0 except on the read it was fetched for.
      ramDout := rdAroundData
      when(rdIsScratch) {
        ramDout := scratchDout
      }.elsewhen(bankRdHit(0)) {
        ramDout := bankRdDout(0)
      }.elsewhen(bankRdHit(1)) {
        ramDout := bankRdDout(1)
      }.elsewhen(bankRdHit(2)) {
        ramDout := bankRdDout(2)
      }

    } else {
      // ---- ASYNC READ PATH (pipelined address translation) ----
      // Register the pre-computed bank selection, then readAsync + MUX from
      // registered signals.  Post-register path is just RAM LUT lookup + MUX.

      // Register bank selection (gated by !rotBusy, matching ramRdaddrReg)
      val rdIsScratch = Reg(Bool()) init(True)
      val scratchAddrReg = Reg(UInt(log2Up(cc.scratchSize) bits)) init(0)
      val bankRdPhysAddrReg = Vec(Reg(UInt(8 bits)) init(0), cc.numBanks)
      val bankRdHit = Vec(Reg(Bool()) init(False), cc.numBanks)
      when(!rotBusy) {
        rdIsScratch := rdIsScratchComb
        scratchAddrReg := scratchAddrComb
        for (i <- 0 until cc.numBanks) {
          bankRdPhysAddrReg(i) := bankRdPhysAddrComb(i)
          bankRdHit(i) := bankRdHitComb(i)
        }
      }

      // Post-register: readAsync + MUX (fast path — only RAM lookup + mux)
      val scratchDout = scratchRam.readAsync(scratchAddrReg)
      for (i <- 0 until cc.numBanks) {
        bankRdDout(i) := bankRams(i).readAsync(bankRdPhysAddrReg(i))
      }

      ramDout := rdAroundData   // no RAM hit: see the sync path
      when(rdIsScratch) {
        ramDout := scratchDout
      }.elsewhen(bankRdHit(0)) {
        ramDout := bankRdDout(0)
      }.elsewhen(bankRdHit(1)) {
        ramDout := bankRdDout(1)
      }.elsewhen(bankRdHit(2)) {
        ramDout := bankRdDout(2)
      }
    }

    // ------------------------------------------------------------------
    // Write Path: route to correct RAM
    // ------------------------------------------------------------------
    //
    // Address translation is pre-computed from wraddr (pre-register) and
    // registered alongside wrAddrDly, same pattern as the read path fix.
    // This eliminates the subtract from the post-register critical path
    // to the bank RAM write address input (-1.7ns violation at 80 MHz).
    // ------------------------------------------------------------------

    // Pipeline write (delayed by 1 cycle)
    val pipeWrAddr = wrAddrDly
    val pipeWrData = mmux
    // Gate pipeline writes during rotation (use rotBusyDly: wrEnaDly is from I_{T-1})
    val pipeWrEn = wrEnaDly && !rotBusyDly
    pipeWrAddr.simPublic()
    pipeWrData.simPublic()
    pipeWrEn.simPublic()

    // Pre-compute write bank translation from wraddr (before wrAddrDly register)
    val wrIsScratchComb = wraddr < cc.scratchSize
    val wrBankPhysComb = Vec(UInt(8 bits), cc.numBanks)
    val wrBankHitComb = Vec(Bool(), cc.numBanks)
    for (i <- 0 until cc.numBanks) {
      wrBankPhysComb(i) := (wraddr - bankBaseVAddr(i)).resize(8)
      wrBankHitComb(i) := wraddr >= bankBaseVAddr(i) &&
                           wraddr < bankEndVAddr(i) &&
                           bankResident(i)
    }

    // Register write bank translation (gated by !rotBusy, matching wrAddrDly)
    val pipeWrIsScratch = Reg(Bool()) init(True)
    val pipeWrBankHit = Vec(Reg(Bool()) init(False), cc.numBanks)
    val pipeWrBankPhys = Vec(Reg(UInt(8 bits)) init(0), cc.numBanks)
    // Was the delayed write addressed by a local (vp0..3, vpadd: st0..3, st)
    // or by AR (stmi)? selWra < 6; SP-relative and direct writes are not.
    // Registered with wrAddrDly, for the AR controller (item 133).
    val pipeWrLocalOrAr = Reg(Bool()) init(False)
    when(!rotBusy) {
      pipeWrIsScratch := wrIsScratchComb
      pipeWrLocalOrAr := (if (config.debug) io.selWra.asUInt < 6 || dbgWrites else io.selWra.asUInt < 6)
      for (i <- 0 until cc.numBanks) {
        pipeWrBankPhys(i) := wrBankPhysComb(i)
        pipeWrBankHit(i) := wrBankHitComb(i)
      }
    }

    // Debug write port (scratch only)
    val debugWrEn = io.debugRamWrEn
    val debugWrAddr = io.debugRamWrAddr
    val debugWrData = io.debugRamWrData

    // Scratch RAM write: pipeline or debug
    scratchRam.write(
      address = Mux(debugWrEn, debugWrAddr.resize(log2Up(cc.scratchSize)),
                     pipeWrAddr.resize(log2Up(cc.scratchSize))),
      data    = Mux(debugWrEn, debugWrData, pipeWrData),
      enable  = (debugWrEn && debugWrAddr < cc.scratchSize) ||
                (pipeWrEn && pipeWrIsScratch)
    )

    // Bank RAM writes: pipeline, DMA, or zero-fill (mutually exclusive per bank)
    val dmaWrEn = io.dmaBankWrEn.get
    val dmaWrAddr = io.dmaBankWrAddr.get
    val dmaWrData = io.dmaBankWrData.get
    val dmaBankSel = io.dmaBankSelect.get

    for (i <- 0 until cc.numBanks) {
      val isZeroFillTarget = zeroFillActive && rotVictimIdx === U(i, 2 bits)
      val isDmaTarget = dmaWrEn && dmaBankSel === i
      val isPipeTarget = pipeWrEn && !pipeWrIsScratch && pipeWrBankHit(i)
      bankRams(i).write(
        address = Mux(isZeroFillTarget, zeroFillCnt,
                  Mux(isDmaTarget, dmaWrAddr, pipeWrBankPhys(i))),
        data    = Mux(isZeroFillTarget, B(0, config.width bits),
                  Mux(isDmaTarget, dmaWrData, pipeWrData)),
        enable  = isZeroFillTarget || isDmaTarget || isPipeTarget
      )
      // Mark bank dirty on pipeline write
      when(isPipeTarget) {
        bankDirty(i) := True
      }
    }

    // Write-through bypass for readSync path.
    //
    // readSync captures address at the clock edge and outputs data next cycle.
    // A write at the same edge to the same address produces stale output (READ_FIRST).
    // The original readAsync path evaluated combinationally AFTER the edge, seeing
    // post-write values. We restore that behavior by detecting same-edge address
    // collisions and forwarding the write data (RegNext'd to align with readSync
    // output latency).
    //
    // Only pipeline writes need bypass — DMA/zero-fill writes happen during
    // rotation when A/B updates are gated by rotBusyDly.
    if (config.useSyncRam) {
      // Uses shared rdIsScratchComb / bankRdPhysAddrComb / bankRdHitComb
      // computed in the read path above.

      // Scratch bypass
      val scratchBypass = RegNext(
        pipeWrEn && pipeWrIsScratch && rdIsScratchComb &&
        pipeWrAddr.resize(log2Up(cc.scratchSize)) === rdaddr.resize(log2Up(cc.scratchSize))
      ) init(False)

      // Bank bypass
      val bankBypass = Vec(Bool(), cc.numBanks)
      for (i <- 0 until cc.numBanks) {
        bankBypass(i) := RegNext(
          pipeWrEn && !pipeWrIsScratch && pipeWrBankHit(i) &&
          bankRdHitComb(i) && !rotBusy &&
          pipeWrBankPhys(i) === bankRdPhysAddrComb(i)
        ) init(False)
      }
      val bypassData = RegNext(pipeWrData) init(0)

      // Override ramDout when bypass is active
      when(scratchBypass || bankBypass.reduce(_ || _)) {
        ramDout := bypassData
      }
    }

    // Debug read (scratch only)
    if (config.useSyncRam) {
      io.debugRamData := scratchRam.readSync(io.debugRamAddr.resize(log2Up(cc.scratchSize)))
    } else {
      io.debugRamData := scratchRam.readAsync(io.debugRamAddr.resize(log2Up(cc.scratchSize)))
    }

    // DMA read port
    if (config.useSyncRam) {
      // DMA reads share the bank readSync port (MUXed in read path above)
      val dmaBankRdSel = io.dmaBankSelect.get
      io.dmaBankRdData.get := bankRdDout(dmaBankRdSel)
    } else {
      // Separate readAsync ports for DMA
      val dmaRdAddr = io.dmaBankRdAddr.get
      val dmaBankRdSel = io.dmaBankSelect.get
      val dmaBankDouts = Vec(Bits(config.width bits), cc.numBanks)
      for (i <- 0 until cc.numBanks) {
        dmaBankDouts(i) := bankRams(i).readAsync(dmaRdAddr)
      }
      // A cycle after the address, as the readSync banks answer.
      io.dmaBankRdData.get := RegNext(dmaBankDouts(dmaBankRdSel))
    }

    // ------------------------------------------------------------------
    // Rotation Controller
    // ------------------------------------------------------------------

    // Is smuxSignal in the active bank? (`activeBase`/`activeEnd` are the
    // shadow registers declared with the bank descriptors.)
    //
    // COMPARE EACH SOURCE, THEN SELECT -- status item 163 step 2.
    //
    // smuxSignal is selSmux's choice of four REGISTERS (sp, spm, spp, A), and
    // selSmux is decoded from the instruction in this cycle. Comparing
    // smuxSignal put the whole compare -- the CARRY4 chains against the active
    // bank and each bank's base -- AFTER the decode, on the path IR -> rotBusy
    // -> the freeze that every stack-cache Artix-7 build fails or nearly fails
    // on (families A and C). Each source is compared on its own register
    // instead, and selSmux picks among one-bit answers at the end. The same
    // function exactly: a compare of a mux is the mux of the compares.
    val smuxSrcs = Seq(sp, spm, spp, a(spWidth - 1 downto 0).asUInt)
    val smuxSel = io.selSmux.asUInt
    def pick(bits: Seq[Bool]): Bool = Vec(bits)(smuxSel)
    val smuxInScratch = pick(smuxSrcs.map(_ < cc.scratchSize))
    val smuxInActiveBank = pick(smuxSrcs.map(s => s >= activeBase && s < activeEnd))

    // Check all banks for coverage
    val bankCoversSmux = Vec(Bool(), cc.numBanks)
    for (i <- 0 until cc.numBanks) {
      bankCoversSmux(i) := pick(smuxSrcs.map(s =>
                              s >= bankBaseVAddr(i) &&
                              s < bankEndVAddr(i))) &&
                            bankResident(i)
    }
    val anyBankCoversSmux = bankCoversSmux.reduce(_ || _)
    // Priority encoder for covering bank
    val coveringBankIdx = UInt(2 bits)
    coveringBankIdx := 0
    when(bankCoversSmux(2)) { coveringBankIdx := 2 }
    when(bankCoversSmux(1)) { coveringBankIdx := 1 }
    when(bankCoversSmux(0)) { coveringBankIdx := 0 }

    // VP IS A ROTATION INPUT TOO — status item 133.
    //
    // Rotation used to be driven by smuxSignal alone, which is SP-derived
    // (sp/spm/spp/A). But the read and write address MUXes also take `vpadd =
    // vp0 + opd` (:990, :1005, :1085) -- a JVM LOCAL -- and nothing checked
    // whether that address was resident. A miss there is silent: the read MUX
    // falls through to `ramDout := 0`.
    //
    // Measured on DeepRecursion: vp=1403 sp=1415 with banks 1408/1600/1792.
    // SP sits SEVEN words above the window base, so the window reaches 568
    // words above SP and none below, and VP -- only twelve words behind SP --
    // falls off the bottom. 9181 cycles with VP outside every bank; every
    // local read in them returned 0, which is why deepSum's locals "do not
    // survive".
    //
    // NOT fixable by victim selection: at the moment of eviction VP was inside
    // the ACTIVE bank, so there was nothing to protect. VP moved down into the
    // evicted range afterwards, and a VP decrease triggered no rotation. Tried
    // and measured to have no effect.
    //
    // The window must cover [VP, SP] -- WHILE VP <= SP. That is the normal
    // state and the case this was built for: a frame straddling the window
    // base, so the rotation is always DOWNWARD and always a fill.
    //
    // VP > SP HAPPENS, and rotating for it destroys data. `f_athrow` ends
    // with `setSP(fp+4); unlock(0); return t` -- SP drops to the handler's
    // frame while the method still runs in its own, far above. Rotating for
    // that VP moves the window UP, and an upward rotation ZERO-fills (above
    // the active bank is assumed dead), so f_athrow's own locals came back as
    // 0 and `return t` returned garbage: DeepThrow failing at d60, where
    // f_athrow's frame first sits past the initial window. With VP and SP
    // more than a window apart the two would also livelock.
    //
    // So VP is a rotation input only while VP <= smuxSignal (the SP this
    // instruction is moving to: during `stsp` the old `sp` register still
    // reads high). A VP the window does not cover above SP is not rotated
    // for; its locals are served from the spill region like an AR access
    // (the AR controller below).
    //
    // AND ONLY WITHIN ONE BANK OF SP. The rotation's target is one bank below
    // the ACTIVE bank (SP's), so it reaches VP in one step exactly when
    // SP - VP < bankSize -- the straddling frame this was built for. Further
    // away it cannot arrive: SP's bank snaps back to active between rotations
    // and the window thrashes, a 192-word fill per instruction. The RT
    // scheduler does exactly that on every switch away from a deep thread
    // (`setVP(newSP + 2)` while still on the old stack): measured 769 DMA reads
    // to serve one local. Such a local is served from the spill region instead.
    val vpInScratch = vp0 < cc.scratchSize
    val bankCoversVp = Vec(Bool(), cc.numBanks)
    for (i <- 0 until cc.numBanks) {
      bankCoversVp(i) := vp0 >= bankBaseVAddr(i) &&
                          vp0 < bankEndVAddr(i) &&
                          bankResident(i)
    }
    val vpResident = vpInScratch || bankCoversVp.reduce(_ || _)

    // SP has priority -- it is where execution is. VP is fetched once SP is
    // satisfied; an instant switch for SP leaves VP resident, so the VP case
    // simply comes round again on the next cycle.
    val rotNeedSmux = !smuxInScratch && !smuxInActiveBank
    // Per source, as above (item 163 step 2).
    val rotNeedVp = !vpResident &&
                    pick(smuxSrcs.map(s => vp0 <= s && (s - vp0) < cc.bankSize))
    val rotAddr = Mux(rotNeedSmux, smuxSignal, vp0)
    val needsRotation = (rotNeedSmux || rotNeedVp) && rotState === RotState.IDLE
    val canInstantSwitch = rotNeedSmux && anyBankCoversSmux && rotState === RotState.IDLE

    // VICTIM SELECTION BY ADDRESS, not by index — status item 133.
    //
    // THE POINT OF THREE BANKS is that when SP sits near a bank boundary, the
    // banks either side of it are both resident, and the third is the one being
    // spilled or filled. That only holds if the resident set stays CONTIGUOUS.
    //
    // `(activeBankIdx + 2) % 3` is "farthest from active" in INDEX space, which
    // has nothing to do with where the banks actually are. Measured: with
    // SP=637 and banks 0[64] 1[256] *2[448], it evicts bank 1 -- the bank
    // ADJACENT to the active one -- and keeps bank 0 at 64-255, the farthest
    // away. The resident set becomes 64-255 | HOLE 256-447 | 448-831.
    //
    // Nothing detects a read into that hole: a non-resident read falls through
    // to `ramDout := 0` (see the read MUX above). A JVM local addressed
    // VP-relative lands there whenever VP trails SP across the evicted range,
    // reads 0, and DeepRecursion's `deepSum` returns -1 for locals that did not
    // survive. Note VP is CLOSE to SP here, not far -- contiguity is what the
    // locals path actually depends on.
    //
    // Choosing by distance from the active base keeps the window contiguous:
    // the bank we drop is the one furthest from where execution is.
    val victimChoice = UInt(2 bits)
    // Distance of each bank's base from the active base. The stack is
    // monotonic, so this is just |base - activeBase|.
    def bankDist(i: Int): UInt =
      Mux(bankBaseVAddr(i) >= activeBase,
          bankBaseVAddr(i) - activeBase,
          activeBase - bankBaseVAddr(i))
    // Choose between the TWO NON-ACTIVE banks only. Selecting over all three
    // and then correcting -- `when(victimChoice === activeBankIdx) {
    // victimChoice := ... }` -- reads and writes the same signal, which
    // SpinalHDL correctly rejects as a COMBINATORIAL LOOP.
    def farther(a: Int, b: Int): UInt =
      Mux(bankDist(a) >= bankDist(b), U(a, 2 bits), U(b, 2 bits))
    switch(activeBankIdx) {
      is(0)   { victimChoice := farther(1, 2) }
      is(1)   { victimChoice := farther(0, 2) }
      default { victimChoice := farther(0, 1) }
    }
    // REGISTERED, and used one cycle later, in ROT_START -- status item 163
    // step 1. victimChoice is a function of the bank bases and activeBankIdx
    // alone, and IDLE's rotation start writes neither, so the value registered
    // at the end of that IDLE cycle is exactly the choice IDLE would have made.
    val victimReg = RegNext(victimChoice) init(0)

    // Dirty-bank bookkeeping for the stop-the-world flush (item 133).
    val anyDirty = bankDirty.reduce(_ || _)
    val firstDirty = UInt(2 bits)
    firstDirty := 0
    when(bankDirty(2)) { firstDirty := 2 }
    when(bankDirty(1)) { firstDirty := 1 }
    when(bankDirty(0)) { firstDirty := 0 }
    // `gcFlushDone` (nothing dirty, no transfer in flight) is assigned after
    // the AR controller, whose parked write is data memory does not yet have.

    // Is this an underflow (need data from ext mem) or overflow (new range)?
    // Keyed on rotAddr, so a VP-driven rotation fetches real data rather than
    // zero-filling over the caller's locals.
    val isUnderflow = rotAddr < activeBase && !(rotAddr < cc.scratchSize)

    // DMA control defaults
    io.dmaStart.get := False
    io.dmaIsSpill.get := False
    io.dmaExtAddr.get := 0
    io.dmaWordCount.get := cc.bankSize
    io.dmaBank.get := 0

    // Helper: compute external byte address for a bank's virtual base
    // spillBaseAddr is a word address, wider than spWidth
    val wordW = cc.wordAddrWidth  // word address width (addressWidth - 2 type bits)
    val byteW = wordW + 2        // byte address width
    def extByteAddr(bankBase: UInt): UInt = {
      val spillBase = U(cc.spillBaseAddr, wordW bits)
      val bankOffset = bankBase.resize(wordW) - cc.scratchSize
      ((spillBase + bankOffset) << 2).resize(byteW)
    }

    // ------------------------------------------------------------------
    // AR-addressed access outside the window — status item 133
    // ------------------------------------------------------------------
    //
    // `ldmi`/`stmi` take their address from AR (`Native.rdIntMem`/`wrIntMem`
    // are `star / nop / ldmi|stmi`, asm/src/jvm.asm), and AR reaches nothing
    // above: the window follows SP and VP only. So an AR address the window
    // did not cover read as the MUX default, 0, and a write to it was dropped,
    // with no fault. That is every whole-stack walker -- f_athrow, both of the
    // collector's own-stack root scans, JVMHelp.trace, the RT context switch --
    // measured by jvm.DeepIntMem / DeepGc / DeepThrow.
    //
    // ROTATION CANNOT SERVE IT; two attempts were measured worse and reverted.
    // The target is `activeBase -/+ bankSize`, ONE bank from the active one,
    // so a word several banks down is never reached; and an overflow
    // ZERO-fills, which is right only while everything above the active bank
    // is dead -- false once the window has been dragged below SP for a walker.
    //
    // So the word is served where it lives and the window does not move: one
    // DMA word to or from the spill region (StackCacheDma `single`). Coherent
    // because a word no bank holds has its current value in the spill region
    // -- a bank is spilled whenever it is evicted dirty -- and a word a bank
    // DOES hold is never served this way.
    //
    //   READ (ldmi): detected in its decode cycle and stalled there, like a
    //     rotation, so the instruction retries once the word is in
    //     `rdAroundData`, which the read MUX returns when no RAM hits.
    //   WRITE (stmi): the write happens a cycle after decode (wrEnaDly), which
    //     is when its data exists, so it is caught THERE and parked. The stall
    //     that raises freezes the NEXT instruction, exactly as a rotation that
    //     instruction triggered would.
    //
    // ORDER. A parked write goes first -- before any rotation, flush or read
    // -- because a later fill or read of that address must see it. A read
    // yields to a rotation, and a flush to a read.
    //
    // THE EDGE. An AR address past this core's region is not served: a
    // write-around there would land in the next core's stack. It raises
    // EXC_SPOV through `spOv` instead -- the exception for running off the end
    // with SP. (spillWords = 0 means the extent is unknown; no edge then.)
    val regionEnd = cc.scratchSize + cc.spillWords
    def outsideRegion(addr: UInt): Bool =
      if (cc.spillWords > 0 && regionEnd <= cc.maxVirtualAddr) addr >= U(regionEnd, spWidth bits)
      else False

    // NOT ONLY AR. The same holds for a LOCAL whenever VP is above SP and
    // outside the window (see "VP IS A ROTATION INPUT TOO"): `ld0..3`/`ld`
    // read through vp0..3/vpadd, `st0..3`/`st` write through them. So the
    // controller serves every read and write that is addressed by a local or
    // by AR -- selRda/selWra < 6 -- and misses. SP-relative accesses never
    // miss: the window follows SP.
    //
    // The read is keyed on `rdaddr`, using the read path's own translation
    // (`bankRdHitComb`); `ld0..3`, `ld` and `ldmi` are the only instructions
    // that select it, and all of them load A from the RAM.
    val rdLocalOrAr = io.selRda.asUInt < 6
    // PER SOURCE, THEN SELECTED -- status item 163 step 3, as for selSmux
    // above. rdaddr is selRda's choice of registers, and selRda comes from the
    // instruction this cycle, so `rdaddr` -> bank compare put the compare after
    // the decode on the way to rotBusy. Both uses (here and arFault) are gated
    // by rdLocalOrAr, i.e. selRda < 6: vp0..vp3, vpadd, AR. Selectors 6 and 7
    // (SP, a direct address) never reach them; their slots are don't-cares.
    val rdSrcs = Seq(vp0, vp1, vp2, vp3, vpadd, ar)
    def resident(addr: UInt): Bool = addr < cc.scratchSize ||
      (0 until cc.numBanks).map(i => addr >= bankBaseVAddr(i) &&
        addr < bankEndVAddr(i) && bankResident(i)).reduce(_ || _)
    val rdSel = io.selRda.asUInt
    val rdResident = Vec(rdSrcs.map(resident) ++ Seq(True, True))(rdSel)
    val rdOutside = Vec(rdSrcs.map(outsideRegion) ++ Seq(False, False))(rdSel)
    val rdAroundNeed =
      if (config.debug) (rdLocalOrAr && !rdResident && !rdOutside ||
        dbgReads && RegNext(!resident(io.dbgAt)).init(False)) && !rdAroundValid
      else rdLocalOrAr && !rdResident && !rdOutside && !rdAroundValid

    val pipeWrLocalOrArNow = pipeWrEn && pipeWrLocalOrAr
    val pipeWrOutside = outsideRegion(pipeWrAddr)
    val wrAroundNow = pipeWrLocalOrArNow && !pipeWrIsScratch &&
                      !pipeWrBankHit.reduce(_ || _) && !pipeWrOutside
    when(wrAroundNow) {
      wrAroundPending := True
      wrAroundAddr := pipeWrAddr
      wrAroundData := pipeWrData
    }

    // THE BANKS RESPECT THE EDGE TOO. Banks sit at 64 + 192k; the region is
    // `spillWords` long, and when 192 does not divide it -- 8192 on every
    // hardware config -- the last bank STRADDLES the region's end ([8128,
    // 8320) against 8256). A whole-bank spill then wrote the part past the
    // edge into the next core's stack, or, for core 0 at the top of memory,
    // wrapped to the bottom. No overflow was needed: SP anywhere in
    // [8128, 8240) is legal and below the spOv limit. So every bank transfer
    // is clipped at the edge -- a straddling bank moves only its in-region
    // words -- and a bank wholly past it moves none (only an SP overshoot past
    // the spOv limit can put one there, and its contents are dead once the
    // overflow is taken). StackCacheArAccessTest's straddle case.
    val hasEdge = cc.spillWords > 0 && regionEnd <= cc.maxVirtualAddr
    def bankWords(base: UInt): UInt =
      if (!hasEdge) U(cc.bankSize, 8 bits)
      else {
        val end = U(regionEnd, spWidth + 1 bits)
        val b = base.resize(spWidth + 1)
        Mux(b + cc.bankSize <= end, U(cc.bankSize, 8 bits),
          Mux(b < end, (end - b).resize(8), U(0, 8 bits)))
      }
    // A transfer of zero words is skipped, not started: StackCacheDma counts
    // to `wordCount - 1` and would wrap to 256.
    val dmaSkip = Reg(Bool()) init(False)

    // The rotation controller defers while this one has work (see ORDER).
    val arBusy = arState =/= ArState.IDLE || wrAroundPending || wrAroundNow
    val rotationStarts = needsRotation && !canInstantSwitch

    switch(rotState) {
      is(RotState.IDLE) {
        when(arBusy) {
          // An AR access is being served from the spill region. Wait: a
          // parked write must reach memory before any fill reads it.
        }.elsewhen(needsRotation && !canInstantSwitch) {
          // Need DMA. Record WHERE the new bank goes and whether it is filled
          // from memory; WHICH bank is evicted, and every write to its
          // descriptor, waits for ROT_START -- status item 163 step 1.
          //
          // Those writes used to happen here, so the victim choice (bank
          // bases -> distance subtract/compare -> 3:1 select) and the
          // rotation decision (IR -> SP mux -> bank compares) met on the
          // bank-base registers' enables in one cycle: family B, the path
          // that binds once families A and C are taken off rotBusy. The
          // pipeline is frozen through both cycles (rotBusy), so the extra
          // cycle per DMA rotation is its only cost.
          rotNeedFill := isUnderflow
          when(rotAddr >= activeEnd) {
            rotTargetBase := activeEnd                 // Overflow: bank above active
          }.otherwise {
            rotTargetBase := activeBase - cc.bankSize  // Underflow: bank below active
          }
          rotState := RotState.ROT_START
        }.elsewhen(canInstantSwitch) {
          setActive(coveringBankIdx, bankBaseVAddr(coveringBankIdx),
                    bankEndVAddr(coveringBankIdx))
        }.elsewhen(io.gcFlushReq && anyDirty && !rdAroundNeed) {
          // FLUSH FOR A STOP-THE-WORLD — status item 133.
          //
          // The collector cannot read this core's stack: the cross-core root
          // port answers only from scratch. Writing every dirty bank out makes
          // the whole stack readable from main memory with ordinary loads, so
          // the collector needs no root port for stack words at all.
          //
          // Lowest dirty bank first; one per pass, re-entering IDLE between
          // each so a rotation would still win if one were somehow needed.
          //
          // A halted core CAN dirty a bank meanwhile -- status item 165.
          // `halted` stops it only at its next microcode wait or bytecode
          // boundary (`sys_gcstop`), so it may push on the way there, and then
          // the next pass writes that bank too. The collector is not told the
          // stack is readable until the core is STOPPED as well as flushed
          // (CmpSync/Ihlu `othersHalted`), and a stopped core writes nothing.
          //
          // Unlike a rotation spill this does NOT rebase or evict: the bank
          // stays exactly where it is and stays resident. Only `dirty` clears,
          // because memory now matches it.
          flushIdx := firstDirty
          rotState := RotState.FLUSH_START
        }
      }

      is(RotState.ROT_START) {
        // The victim, chosen in the IDLE cycle that started the rotation
        // (`victimReg`), and the writes IDLE used to make. `rotTargetBase` is
        // what IDLE wrote for both clean cases: an underflow's target, and an
        // overflow's `activeEnd` (a rotation is never needed for an address
        // in scratch or in the active bank, so not-underflow IS overflow).
        //
        // `bankDirty` is read a cycle later than it was, so a pipeline write
        // to the victim that landed in the IDLE cycle is now seen and spilled
        // rather than dropped by the clean path's `bankDirty := False`.
        val victim = victimReg
        rotVictimIdx := victim
        when(bankDirty(victim)) {
          rotState := RotState.SPILL_START
        }.elsewhen(rotNeedFill) {
          // Clean victim, underflow: reassign and fill
          setBankBase(victim, rotTargetBase)
          bankResident(victim) := False
          rotState := RotState.FILL_START
        }.otherwise {
          // Clean victim, overflow: reassign and zero-fill to prevent stale reads
          setBankBase(victim, rotTargetBase)
          bankResident(victim) := False  // Not resident until zero-filled
          bankDirty(victim) := False
          zeroFillCnt := 0
          rotState := RotState.ZERO_FILL
        }
      }

      is(RotState.FLUSH_START) {
        val n = bankWords(bankBaseVAddr(flushIdx))
        io.dmaStart.get := n =/= 0
        io.dmaIsSpill.get := True
        io.dmaBank.get := flushIdx
        io.dmaExtAddr.get := extByteAddr(bankBaseVAddr(flushIdx))
        io.dmaWordCount.get := n
        dmaSkip := n === 0
        rotState := RotState.FLUSH_WAIT
      }

      is(RotState.FLUSH_WAIT) {
        when(io.dmaDone.get || dmaSkip) {
          bankDirty(flushIdx) := False   // resident and unchanged; just no longer dirty
          rotState := RotState.IDLE
        }
      }

      is(RotState.SPILL_START) {
        // Assert DMA start for 1 cycle (DMA is in IDLE)
        val n = bankWords(bankBaseVAddr(rotVictimIdx))
        io.dmaStart.get := n =/= 0
        io.dmaIsSpill.get := True
        io.dmaBank.get := rotVictimIdx
        io.dmaExtAddr.get := extByteAddr(bankBaseVAddr(rotVictimIdx))
        io.dmaWordCount.get := n
        dmaSkip := n === 0
        rotState := RotState.SPILL_WAIT
      }

      is(RotState.SPILL_WAIT) {
        when(io.dmaDone.get || dmaSkip) {
          bankDirty(rotVictimIdx) := False
          bankResident(rotVictimIdx) := False
          setBankBase(rotVictimIdx, rotTargetBase)
          when(rotNeedFill) {
            rotState := RotState.FILL_START
          }.otherwise {
            // Overflow: bank assigned to new range, zero-fill to prevent stale reads
            bankResident(rotVictimIdx) := False  // Not resident until zero-filled
            bankDirty(rotVictimIdx) := False
            zeroFillCnt := 0
            rotState := RotState.ZERO_FILL
          }
        }
      }

      is(RotState.FILL_START) {
        // Assert DMA start for fill (DMA returned to IDLE after spill DONE)
        val n = bankWords(rotTargetBase)
        io.dmaStart.get := n =/= 0
        io.dmaIsSpill.get := False
        io.dmaBank.get := rotVictimIdx
        io.dmaExtAddr.get := extByteAddr(rotTargetBase)
        io.dmaWordCount.get := n
        dmaSkip := n === 0
        rotState := RotState.FILL_WAIT
      }

      is(RotState.FILL_WAIT) {
        when(io.dmaDone.get || dmaSkip) {
          bankResident(rotVictimIdx) := True
          setActive(rotVictimIdx, rotTargetBase, rotTargetBase + cc.bankSize)
          rotState := RotState.IDLE
        }
      }

      is(RotState.ZERO_FILL) {
        // Write zeros to bank[rotVictimIdx] at physical address zeroFillCnt.
        // This prevents stale data reads after overflow bank reassignment:
        // the invoke sequence's pop instructions after stsp read from the
        // newly-assigned bank before the pipeline has written to it.
        zeroFillActive := True
        zeroFillCnt := zeroFillCnt + 1
        when(zeroFillCnt === (cc.bankSize - 1)) {
          // Zero-fill complete: bank is now safe to use
          bankResident(rotVictimIdx) := True
          bankDirty(rotVictimIdx) := False
          setActive(rotVictimIdx, rotTargetBase, rotTargetBase + cc.bankSize)
          rotState := RotState.IDLE
        }
      }
    }

    // ---- AR controller (item 133; explained above the rotation controller) ----
    io.dmaSingle.get := False
    io.dmaSingleWrData.get := wrAroundData

    switch(arState) {
      is(ArState.IDLE) {
        when(wrAroundNow || wrAroundPending) {
          when(rotState === RotState.IDLE) { arState := ArState.WR_START }
        }.elsewhen(rdAroundNeed && rotState === RotState.IDLE && !rotationStarts) {
          rdAroundAddr := rdaddr
          arState := ArState.RD_START
        }
      }
      is(ArState.RD_START) {
        io.dmaStart.get := True
        io.dmaIsSpill.get := False
        io.dmaSingle.get := True
        io.dmaExtAddr.get := extByteAddr(rdAroundAddr)
        io.dmaWordCount.get := 1
        arState := ArState.RD_WAIT
      }
      is(ArState.RD_WAIT) {
        when(io.dmaDone.get) {
          rdAroundData := io.dmaSingleRdData.get
          rdAroundValid := True
          arState := ArState.IDLE
        }
      }
      is(ArState.WR_START) {
        io.dmaStart.get := True
        io.dmaIsSpill.get := True
        io.dmaSingle.get := True
        io.dmaExtAddr.get := extByteAddr(wrAroundAddr)
        io.dmaWordCount.get := 1
        arState := ArState.WR_WAIT
      }
      is(ArState.WR_WAIT) {
        when(io.dmaDone.get) {
          wrAroundPending := False
          arState := ArState.IDLE
        }
      }
    }

    // Rotation busy: pipeline stalls during any non-IDLE rotation state
    // Also stall for 1 cycle when rotation is needed but not instant-switchable
    // -- and while the AR controller serves, or is about to serve, an access.
    rotBusy := (rotState =/= RotState.IDLE) ||
               (needsRotation && !canInstantSwitch) ||
               arBusy || rdAroundNeed

    // THE RETRY is the first cycle the stall lets the ldmi through. The read
    // it registers there finds no RAM hit and so returns `rdAroundData`; the
    // cycle after, the word is consumed and the slot emptied, so any later miss
    // reads 0 as it always did rather than a stale word.
    val rdAroundTaken = rdAroundValid && !rotBusy
    when(rdAroundTaken) { rdAroundValid := False }
    when(RegNext(rdAroundTaken) init(False)) { rdAroundData := 0 }

    // Nothing dirty, no transfer in flight, and no AR write still parked.
    io.gcFlushDone := !anyDirty && rotState === RotState.IDLE && !arBusy

    // THE EDGE. One cycle wide, so `Sys` sees a rising edge each time, and
    // raised from the access's DECODE cycle for a write as for a read (item
    // 195). It was raised from the write itself (`pipeWrEn`), a cycle after
    // decode, so it reached `Sys` after the `nxt` of `stmi` had fetched the
    // NEXT bytecode: the exception was taken there, its pc pointed past the
    // faulting write, and a `try` ending at the write (`wrIntMem` its last
    // statement, the `goto` after it outside the range) never matched -- the
    // unwind ran on through the callers and resumed in a wrong frame. The
    // write's address is known at decode: AR is a register, VP too.
    val wrOutsideAtDecode = io.wrEna && io.selWra.asUInt < 6 && outsideRegion(wraddr)
    arFault.get := RegNext((rdLocalOrAr && rdOutside && !rotBusy) ||
                           (wrOutsideAtDecode && !rotBusy)) init(False)

    when(arState === ArState.RD_WAIT && io.dmaDone.get) { aroundReads.get := aroundReads.get + 1 }
    when(arState === ArState.WR_WAIT && io.dmaDone.get) { aroundWrites.get := aroundWrites.get + 1 }

    io.rotationBusy.get := rotBusy

    // Debug outputs
    io.scDebugRotState.get := rotState.asBits.asUInt.resize(4)
    io.scDebugActiveBankIdx.get := activeBankIdx
    io.scDebugBankBase.get(0) := bankBaseVAddr(0)
    io.scDebugBankBase.get(1) := bankBaseVAddr(1)
    io.scDebugBankBase.get(2) := bankBaseVAddr(2)
    io.scDebugBankResident.get := bankResident(2) ## bankResident(1) ## bankResident(0)
    io.scDebugBankDirty.get := bankDirty(2) ## bankDirty(1) ## bankDirty(0)
    io.scDebugNeedsRot.get := needsRotation
    io.scDebugShadowsOk.get := shadowsAgree

    // Write-snoop debug — registered to match actual Mem.write timing.
    // At clock edge N, Mem.write captures pre-edge pipeWrEn/pipeWrAddr/pipeWrData.
    // RegNext captures these same pre-edge values, so after edge N the debug
    // outputs show what was ACTUALLY written at edge N (visible one cycle later).
    io.scDebugPipeWrAddr.get := RegNext(pipeWrAddr) init 0
    io.scDebugPipeWrData.get := RegNext(pipeWrData) init 0
    io.scDebugPipeWrEn.get := RegNext(pipeWrEn) init False

    // VP+0 readback
    if (config.useSyncRam) {
      // VP+0 debug not available in sync RAM mode (would require extra BRAM read port)
      io.scDebugVp0Data.get := B(0, config.width bits)
    } else {
      // Async read of bank RAM at virtual address vp0
      val vp0IsScratch = vp0 < cc.scratchSize
      val vp0BankHit = Vec(Bool(), cc.numBanks)
      val vp0BankPhys = Vec(UInt(8 bits), cc.numBanks)
      val vp0BankDout = Vec(Bits(config.width bits), cc.numBanks)
      for (i <- 0 until cc.numBanks) {
        vp0BankPhys(i) := (vp0 - bankBaseVAddr(i)).resize(8)
        vp0BankHit(i) := vp0 >= bankBaseVAddr(i) &&
                          vp0 < bankEndVAddr(i) &&
                          bankResident(i)
        vp0BankDout(i) := bankRams(i).readAsync(vp0BankPhys(i))
      }
      val vp0Data = Bits(config.width bits)
      vp0Data := 0
      when(vp0IsScratch) {
        vp0Data := scratchRam.readAsync(vp0.resize(log2Up(cc.scratchSize)))
      }.elsewhen(vp0BankHit(0)) {
        vp0Data := vp0BankDout(0)
      }.elsewhen(vp0BankHit(1)) {
        vp0Data := vp0BankDout(1)
      }.elsewhen(vp0BankHit(2)) {
        vp0Data := vp0BankDout(2)
      }
      io.scDebugVp0Data.get := vp0Data
    }
  }

  // ==========================================================================
  // 33-bit ALU for Correct Overflow/Comparison
  // ==========================================================================

  val sum = SInt(33 bits)
  val aExt = S(B"1'b0" ## a)
  val bExt = S(B"1'b0" ## b)

  val aSigned = (a(config.width - 1) ## a).asSInt.resize(33 bits)
  val bSigned = (b(config.width - 1) ## b).asSInt.resize(33 bits)

  when(io.selSub) {
    sum := bSigned - aSigned
  } otherwise {
    sum := bSigned + aSigned
  }

  io.lt := sum(32)

  // ==========================================================================
  // Logic Unit
  // ==========================================================================

  val log = Bits(config.width bits)

  switch(io.selLog) {
    is(B"2'b00") { log := b }
    is(B"2'b01") { log := a & b }
    is(B"2'b10") { log := a | b }
    is(B"2'b11") { log := a ^ b }
  }

  // ==========================================================================
  // Register Mux (rmux) — widened for stack cache
  // ==========================================================================

  val rmux = UInt(config.rmuxWidth bits)

  switch(io.selRmux) {
    is(B"2'b00") {
      rmux := sp.resize(config.rmuxWidth)
    }
    is(B"2'b01") {
      rmux := vp0.resize(config.rmuxWidth)
    }
    default {
      rmux := io.jpc.resize(config.rmuxWidth)
    }
  }

  // ==========================================================================
  // Immediate Mux (imux)
  // ==========================================================================

  val imux = Bits(config.width bits)

  switch(io.selImux) {
    is(B"2'b00") { imux := B(0, 24 bits) ## opddly(7 downto 0) }
    is(B"2'b01") { imux := S(opddly(7 downto 0)).resize(config.width).asBits }
    is(B"2'b10") { imux := B(0, 16 bits) ## opddly }
    is(B"2'b11") { imux := S(opddly).resize(config.width).asBits }
  }

  // ==========================================================================
  // Load Mux (lmux)
  // ==========================================================================

  val lmux = Bits(config.width bits)
  lmux.simPublic()

  switch(io.selLmux) {
    is(B"3'b000") { lmux := log }
    is(B"3'b001") { lmux := sout }
    is(B"3'b010") { lmux := ramDout }
    is(B"3'b011") { lmux := immval }
    is(B"3'b100") { lmux := io.din }
    is(B"3'b101") { lmux := rmux.asBits.resized }
    is(B"3'b110") { lmux := dspMulResult.map(r => r(31 downto 0).asBits).getOrElse(B(0, config.width bits)) }
    is(B"3'b111") { lmux := dspMulResult.map(r => r(63 downto 32).asBits).getOrElse(B(0, config.width bits)) }
  }

  // ==========================================================================
  // A Input Mux (amux)
  // ==========================================================================

  val amux = Bits(config.width bits)
  amux.simPublic()

  when(io.selAmux === False) {
    amux := sum(31 downto 0).asBits
  } otherwise {
    amux := lmux
  }

  // ==========================================================================
  // Read Address Mux (sel_rda) — widened for stack cache
  // ==========================================================================

  switch(io.selRda) {
    is(B"3'b000") { rdaddr := vp0 }
    is(B"3'b001") { rdaddr := vp1 }
    is(B"3'b010") { rdaddr := vp2 }
    is(B"3'b011") { rdaddr := vp3 }
    is(B"3'b100") { rdaddr := vpadd }
    is(B"3'b101") { rdaddr := ar }
    is(B"3'b110") { rdaddr := sp }
    default       { rdaddr := io.dirAddr.resize(spWidth) }
  }
  if (config.debug) when(io.dbgRead) { rdaddr := io.dbgAt }

  // ==========================================================================
  // Write Address Mux (sel_wra) — widened for stack cache
  // ==========================================================================

  switch(io.selWra) {
    is(B"3'b000") { wraddr := vp0 }
    is(B"3'b001") { wraddr := vp1 }
    is(B"3'b010") { wraddr := vp2 }
    is(B"3'b011") { wraddr := vp3 }
    is(B"3'b100") { wraddr := vpadd }
    is(B"3'b101") { wraddr := ar }
    is(B"3'b110") { wraddr := spp }
    default       { wraddr := io.dirAddr.resize(spWidth) }
  }
  if (config.debug) when(dbgWrites) { wraddr := io.dbgAt }

  // ==========================================================================
  // Combinational Flag Outputs
  // ==========================================================================

  io.zf := (a === B(0, config.width bits))
  io.nf := a(config.width - 1)
  io.eq := (a === b)

  // ==========================================================================
  // A and B Register Process
  // ==========================================================================
  // Gate A/B updates during rotation to prevent corruption from changing bank
  // layouts. During rotBusy, readAsync returns stale data from reassigned banks;
  // without gating, enaA/enaB (still asserted from frozen decode) would latch
  // that wrong data into A/B, corrupting TOS/NOS.

  val aLoad = io.enaA && !rotBusyDly
  when(aLoad) {
    a := amux
  }
  io.aNext := amux
  io.aLoad := aLoad

  when(io.enaB && !rotBusyDly) {
    when(io.selBmux === False) {
      b := a
    } otherwise {
      b := ramDout
    }
  }

  // Debug: capture the values that ACTUALLY drove B at each edge
  // (RegNext captures pre-edge inputs, visible 1 cycle later in sim)
  val bDbgEnaB = RegNext(io.enaB && !rotBusyDly) init(False)
  val bDbgSelBmux = RegNext(io.selBmux) init(False)
  val bDbgRamDout = RegNext(ramDout) init(0)
  val bDbgA = RegNext(a) init(0)
  val bDbgRdAddr = RegNext(ramRdaddrReg) init(0)
  bDbgEnaB.simPublic()
  bDbgSelBmux.simPublic()
  bDbgRamDout.simPublic()
  bDbgA.simPublic()
  bDbgRdAddr.simPublic()

  // ==========================================================================
  // Stack Pointer and VP Register Process
  // ==========================================================================

  // Gate SP updates during rotation (prevents repeated SP increment during stall)
  when(!rotBusy) {
    spp := smuxSignal + 1
    spm := smuxSignal - 1
    sp  := smuxSignal
  }

  // Stack overflow detection.
  //
  // Both modes now have an edge and both raise EXC_SPOV through Sys. Before
  // 2026-09-15 the cached mode had NO limit at all -- `spOv` was computed only
  // in the single-RAM branch -- so a cached stack simply ran out of its spill
  // region and started writing into the next core's.
  //
  // A LEVEL, not a latch -- status item 185. `spOvReg` was set at the limit and
  // never cleared, and Sys raises EXC_SPOV on the RISING edge of
  // `spOv = spOvReg || arFault`: the first overflow of a run raised, every later
  // one raised nothing, and neither did the spill-region fault ORed into it.
  // High only while SP is at or past the limit, it falls when the unwind of a
  // caught StackOverflowError moves SP back down, and the next overflow (or
  // arFault pulse) is a new edge.
  if (!useCache) {
    // No room to recover on 192 words (see overflowHeadroom): here an
    // overflow is reported uncaught and the program ends (JVMHelp.except()).
    spOvReg := sp >= U(config.stackOverflowThreshold, spWidth bits)
  } else {
    val cc = config.cacheConfig.get
    if (cc.spillWords > 0) {
      require(cc.spillWords > 2 * cc.overflowHeadroom,
        s"spill region of ${cc.spillWords} words leaves no room for overflow headroom ${cc.overflowHeadroom}")
      val limit = cc.scratchSize + cc.spillWords - cc.overflowHeadroom
      spOvReg := sp >= U(limit, spWidth bits)
    }
  }

  // VP/AR registers: gate during rotation (use rotBusyDly — enaVp is registered)
  when(io.enaVp && !rotBusyDly) {
    vp0 := a(spWidth - 1 downto 0).asUInt
    vp1 := a(spWidth - 1 downto 0).asUInt + 1
    vp2 := a(spWidth - 1 downto 0).asUInt + 2
    vp3 := a(spWidth - 1 downto 0).asUInt + 3
  }

  // AR register update (use rotBusyDly — enaAr is registered)
  when(io.enaAr && !rotBusyDly) {
    ar := a(spWidth - 1 downto 0).asUInt
  }

  // VP + offset calculation (registered). FROZEN WITH THE FREEZE ITSELF
  // (rotBusy), NOT a cycle late -- status item 193.
  //
  // rotBusyDly is right for the registered effects of the PREVIOUS instruction
  // (A, B, vp0, wrEnaDly): they land in the first stall cycle. vpadd is the
  // opposite: its consumer is the HELD instruction -- `ld`/`st` of iload/istore
  // n, the cycle after `nop opd` -- which replays on release and must find the
  // value it would have used. By the first stall cycle `opd`'s low byte already
  // holds the NEXT bytecode, so one more update made vpadd vp + that opcode.
  // Measured on the stack-cache SMP build: a core halted on `iload 4` with a
  // GC flush freezing it read local 184 (vp 88 + 0x60, iadd) in place of 92
  // and added 0 to its sum. The only `stvp` in jvm.asm is nowhere near an
  // `ld`/`st`, so holding vpadd one cycle earlier changes nothing else.
  when(!rotBusy) {
    vpadd := vp0 + io.opd(6 downto 0).asUInt.resize(spWidth)
  }

  // Operand delay pipeline. opddly HOLDS through the freeze, like vpadd above
  // -- status item 193. bipush/sipush are `nop opd; ld_opd_* nxt`; the held
  // `ld_opd` loads A the cycle after release from immval = imux(opddly), so
  // opddly must still be the operand there. Ungated it shifted on through the
  // freeze to the already-advanced `opd` -- the next opcode -- and a frozen
  // bipush pushed that. immval needs no gate: it is recomputed from the held
  // opddly with the held instruction's selImux on the release edge.
  when(!rotBusy) {
    opddly := io.opd
  }
  immval := imux

  // ==========================================================================
  // Output Assignments
  // ==========================================================================

  io.spOv := arFault.map(spOvReg || _).getOrElse(spOvReg)
  io.aout := a
  io.bout := b

  io.debugSp := sp
  io.debugVp := vp0
  io.debugAr := ar
  io.debugWrAddr := wrAddrDly
  io.debugWrEn := wrEnaDly
  io.debugRdAddrReg := ramRdaddrReg
  io.debugRamDout := ramDout

  // Pipeline decode debug
  io.debugEnaA     := io.enaA
  io.debugSelLmux  := io.selLmux
  io.debugEnaB     := io.enaB
  io.debugSelBmux  := io.selBmux
  io.debugRamDoutVal := ramDout
  io.debugLmuxVal    := lmux
}

/**
 * Generate Verilog for synthesis
 */
object StackStageVerilog extends App {
  val config = SpinalConfig(
    targetDirectory = jop.generate.BuildLayout.default.standaloneDir("StackStage"),
    defaultClockDomainFrequency = FixedFrequency(100 MHz)
  )

  config.generateVerilog(StackStage())
    .printPruned()

  println(s"StackStage Verilog generated at: ${jop.generate.BuildLayout.default.standaloneDir("StackStage")}/StackStage.v")
}
