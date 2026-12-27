// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import jop.pipeline._
import jop.config.Implementation
import jop.core.{ComputeUnitTop, IntegerComputeUnitConfig, FloatComputeUnitConfig, LongComputeUnitConfig, DoubleComputeUnitConfig}
import jop.memory.MemCtrlInput

/**
 * JOP Pipeline - All Pipeline Stages Integrated
 *
 * Builds all pipeline stages internally:
 *   BytecodeFetch -> Fetch -> Decode -> Stack + ComputeUnitTop
 *
 * Exposes a clean interface for connection to a memory controller.
 * The din mux and busy logic live inside the pipeline for proper encapsulation.
 *
 * @param config    System configuration
 * @param romInit   Optional microcode ROM initialization
 * @param ramInit   Optional stack RAM initialization
 * @param jbcInit   Optional JBC RAM initialization
 */
case class JopPipeline(
  config: jop.config.JopCoreConfig,
  romInit: Option[Seq[BigInt]] = None,
  ramInit: Option[Seq[BigInt]] = None,
  jbcInit: Option[Seq[BigInt]] = None
) extends Component {

  val io = new Bundle {
    // === Memory data inputs (from memory controller) ===
    val memRdData  = in Bits(32 bits)
    val memBcStart = in UInt(config.jpcWidth bits)
    val memBusy    = in Bool()

    // === JBC write (from memory controller for bytecode cache fill) ===
    val jbcWrAddr  = in UInt((config.jpcWidth - 2) bits)
    val jbcWrData  = in Bits(32 bits)
    val jbcWrEn    = in Bool()

    // === Memory control outputs (to memory controller) ===
    val memCtrl    = out(MemCtrlInput())
    val aout       = out Bits(config.dataWidth bits)
    val bout       = out Bits(config.dataWidth bits)
    /** A's next value and load enable (StackStage.io.aNext/aLoad). */
    val aNext      = out Bits(config.dataWidth bits)
    val aLoad      = out Bool()
    val bcopd      = out Bits(16 bits)

    // === Interrupt / Exception ===
    val irq        = in Bool()
    val irqEna     = in Bool()
    val irqPending = in Bool()   // Sys: a source is pending now (item 188)
    val exc        = in Bool()   // Exception signal from I/O subsystem
    val ackIrq     = out Bool()  // Interrupt acknowledged (from bcfetch)
    val ackExc     = out Bool()  // Exception acknowledged (from bcfetch)

    // === Hardware compute unit busy (feeds into memBusy in JopCore) ===
    val hwBusy     = out Bool()

    // === Pipeline status ===
    val pc         = out UInt(config.pcWidth bits)
    /** Stack overflow, level. StackStage drives it and until 2026-09-15 NOTHING
      * read it outside JopPipelineTestRom, so EXC_SPOV was never raised in any
      * configuration and JVMHelp's recovery was dead code. A non-cache board
      * overflowing its 192-word stack did not fault -- it wedged. Item 133. */
    val spOv       = out Bool()
    /** Stop-the-world stack-cache flush, item 133. */
    val gcFlushReq  = in Bool()
    val gcFlushDone = out Bool()
    /** Another core's GC halt holds this one: at the next bytecode boundary,
      * dispatch `sys_gcstop` instead of the bytecode (item 165). */
    val gcStop      = in Bool()
    /** Held on a `wait` with nothing of the pipeline's own in flight. JopCore
      * adds the memory controller and the devices to make `stopped`. */
    val waitHeld    = out Bool()
    /** The debugger's hold on this core (jop.debug.DebugStop). */
    val dbg         = config.debug.isDefined generate slave(jop.debug.DebugPipelinePort(config.stackConfig.spWidth))
    val jpc        = out UInt((config.jpcWidth + 1) bits)
    val instr      = out Bits(config.instrWidth bits)
    val jfetch     = out Bool()
    val jopdfetch  = out Bool()

    // === Memory controller status ===
    val memBusyOut = out Bool()

    // === I/O passthrough from decode ===
    val debugBcRd           = out Bool()
    val debugAddrWr         = out Bool()
    val debugRdc            = out Bool()
    val debugRd             = out Bool()

    // === Debug: RAM slot read ===
    val debugRamAddr = in UInt(config.ramWidth bits)
    val debugRamData = out Bits(config.dataWidth bits)

    // === Debug: register values for debug controller ===
    val debugSp      = out UInt(config.stackConfig.spWidth bits)
    val debugVp      = out UInt(config.stackConfig.spWidth bits)
    val debugAr      = out UInt(config.stackConfig.spWidth bits)
    val debugFlags   = out Bits(4 bits)   // zf##nf##eq##lt
    val debugMulResult = out Bits(config.dataWidth bits)

    // === Stack Cache DMA Passthrough (only when stack cache enabled) ===
    // Bank RAM access (from StackCacheDma via JopCore)
    val dmaBankRdAddr  = if (config.stackConfig.useStackCache) Some(in UInt(8 bits)) else None
    val dmaBankRdData  = if (config.stackConfig.useStackCache) Some(out Bits(config.dataWidth bits)) else None
    val dmaBankWrAddr  = if (config.stackConfig.useStackCache) Some(in UInt(8 bits)) else None
    val dmaBankWrData  = if (config.stackConfig.useStackCache) Some(in Bits(config.dataWidth bits)) else None
    val dmaBankWrEn    = if (config.stackConfig.useStackCache) Some(in Bool()) else None
    val dmaBankSelect  = if (config.stackConfig.useStackCache) Some(in UInt(2 bits)) else None
    // DMA control (from stack stage rotation controller)
    val dmaStart     = if (config.stackConfig.useStackCache) Some(out Bool()) else None
    val dmaIsSpill   = if (config.stackConfig.useStackCache) Some(out Bool()) else None
    val dmaExtAddr   = if (config.stackConfig.useStackCache) Some(out UInt((config.stackConfig.cacheConfig.get.wordAddrWidth + 2) bits)) else None
    val dmaWordCount = if (config.stackConfig.useStackCache) Some(out UInt(8 bits)) else None
    val dmaBank      = if (config.stackConfig.useStackCache) Some(out UInt(2 bits)) else None
    // Single-word access for an AR address the window does not cover (item 133)
    val dmaSingle       = if (config.stackConfig.useStackCache) Some(out Bool()) else None
    val dmaSingleWrData = if (config.stackConfig.useStackCache) Some(out Bits(config.dataWidth bits)) else None
    val dmaSingleRdData = if (config.stackConfig.useStackCache) Some(in Bits(config.dataWidth bits)) else None
    // DMA status (from StackCacheDma via JopCore)
    val dmaBusy = if (config.stackConfig.useStackCache) Some(in Bool()) else None
    val dmaDone = if (config.stackConfig.useStackCache) Some(in Bool()) else None

    // Stack cache debug (passthrough from StackStage)
    val scDebugRotState     = if (config.stackConfig.useStackCache) Some(out UInt(4 bits)) else None
    val scDebugActiveBankIdx = if (config.stackConfig.useStackCache) Some(out UInt(2 bits)) else None
    val scDebugBankBase     = if (config.stackConfig.useStackCache) Some(out Vec(UInt(config.stackConfig.spWidth bits), 3)) else None
    val scDebugBankResident = if (config.stackConfig.useStackCache) Some(out Bits(3 bits)) else None
    val scDebugBankDirty    = if (config.stackConfig.useStackCache) Some(out Bits(3 bits)) else None
    val scDebugNeedsRot     = if (config.stackConfig.useStackCache) Some(out Bool()) else None
    val scDebugShadowsOk    = if (config.stackConfig.useStackCache) Some(out Bool()) else None

    // Write-snoop debug (passthrough from StackStage)
    val scDebugPipeWrAddr = if (config.stackConfig.useStackCache) Some(out UInt(config.stackConfig.spWidth bits)) else None
    val scDebugPipeWrData = if (config.stackConfig.useStackCache) Some(out Bits(config.dataWidth bits)) else None
    val scDebugPipeWrEn   = if (config.stackConfig.useStackCache) Some(out Bool()) else None

    // VP+0 value readback (passthrough from StackStage)
    val scDebugVp0Data = if (config.stackConfig.useStackCache) Some(out Bits(config.dataWidth bits)) else None
  }

  // ==========================================================================
  // Pipeline Stages
  // ==========================================================================

  val bcfetch = BytecodeFetchStage(config.bcfetchConfig, jbcInit)
  val fetch   = FetchStage(config.fetchConfig, romInit)
  val decode  = new DecodeStage(config.decodeConfig, useDspMul = config.useDspMul)
  val stack   = new StackStage(config.stackConfig, ramInit = ramInit).setName("stackStg")

  // ==========================================================================
  // Compute Unit Top (replaces separate IntCU + FloatCU)
  // ==========================================================================
  val cu = ComputeUnitTop(
    icuConfig = IntegerComputeUnitConfig(
      withMul = config.needsIntMul, withDiv = config.needsIntDiv, withRem = config.needsIntDiv),
    fcuConfig = FloatComputeUnitConfig(
      withAdd = config.needsFloatCompute, withMul = config.needsFloatCompute,
      withDiv = config.needsFloatCompute,
      withI2F = config.impl("i2f") == Implementation.Hardware,
      withF2I = config.impl("f2i") == Implementation.Hardware,
      withFcmp = Seq("fcmpl", "fcmpg").exists(config.impl(_) == Implementation.Hardware)),
    lcuConfig = LongComputeUnitConfig(
      withAdd = config.needsLongAdd, withLcmp = config.needsLongCmp,
      withMul = config.needsLongMul, withDiv = false, withRem = false,
      withShift = config.needsLongShift),
    dcuConfig = DoubleComputeUnitConfig(
      withAdd = config.needsDoubleAdd, withMul = config.needsDoubleMul,
      withDiv = config.needsDoubleDiv,
      withI2D = config.impl("i2d") == Implementation.Hardware,
      withD2I = config.impl("d2i") == Implementation.Hardware,
      withL2D = config.impl("l2d") == Implementation.Hardware,
      withD2L = config.impl("d2l") == Implementation.Hardware,
      withF2D = config.impl("f2d") == Implementation.Hardware,
      withD2F = config.impl("d2f") == Implementation.Hardware,
      withDcmp = config.needsDoubleCmp)
  )

  // ==========================================================================
  // Pipeline Connections
  // ==========================================================================

  // BytecodeFetch connections
  bcfetch.io.jfetch := fetch.io.nxt
  bcfetch.io.jopdfetch := fetch.io.opd
  bcfetch.io.jbr := decode.io.jbr
  bcfetch.io.zf := stack.io.zf
  bcfetch.io.nf := stack.io.nf
  bcfetch.io.eq := stack.io.eq
  bcfetch.io.lt := stack.io.lt
  bcfetch.io.jpc_wr := decode.io.enaJpc
  bcfetch.io.din := stack.io.aout

  // JBC write from memory controller (for bytecode cache fill)
  bcfetch.io.jbcWrAddr := io.jbcWrAddr
  bcfetch.io.jbcWrData := io.jbcWrData
  bcfetch.io.jbcWrEn := io.jbcWrEn

  // Interrupt/exception
  bcfetch.io.irq := io.irq
  bcfetch.io.exc := io.exc
  bcfetch.io.ena := io.irqEna
  bcfetch.io.irqPending := io.irqPending
  bcfetch.io.gcStop := io.gcStop
  if (config.debug.isDefined) {
    bcfetch.io.dbgStop := io.dbg.stop
    bcfetch.io.dbgFirst := io.dbg.first
    io.dbg.stopped := bcfetch.io.dbgStopped
    io.dbg.bytecode := bcfetch.io.dbgBytecode
    stack.io.dbgAt := io.dbg.at
    stack.io.dbgRead := io.dbg.read
    stack.io.dbgWrite := io.dbg.write
    stack.io.dbgData := io.dbg.data
    io.dbg.word := stack.io.dbgWord
    io.dbg.done := stack.io.dbgDone
  }
  io.ackIrq := bcfetch.io.ack_irq
  io.ackExc := bcfetch.io.ack_exc

  // Fetch stage connections
  fetch.io.jpaddr := bcfetch.io.jpaddr
  fetch.io.br := decode.io.br
  fetch.io.jmp := decode.io.jmp
  // rotationBusy stalls the pipeline during stack cache bank rotation (DMA).
  // extStall unconditionally freezes the fetch stage PC/IR — needed because
  // rotation can trigger on any instruction, not just 'wait' instructions.
  val stackRotBusy = stack.io.rotationBusy.getOrElse(False)
  // CU busy is wired to bsy so that microcode 'wait' instructions check it.
  // This avoids the need for extStall/stall from CU (which would corrupt the
  // stack because combinational decode outputs like selSmux/wrEna aren't gated).
  fetch.io.bsy := decode.io.wrDly || io.memBusy || stackRotBusy || cu.io.busy
  fetch.io.extStall := stackRotBusy
  decode.io.stall := stackRotBusy
  // Freeze the bytecode fetch for the WHOLE fetch-stage freeze, not just stack
  // cache rotation. This holds jpc, jinstr AND jbcAddr together — all three are
  // gated by io.stall, and freezing fewer than all three desynchronises them
  // (4ba87fc froze two and skipped a dispatch). See docs/current-status.md.
  bcfetch.io.stall := fetch.io.frozen

  // Decode stage connections
  decode.io.instr := fetch.io.dout
  decode.io.zf := stack.io.zf
  decode.io.nf := stack.io.nf
  decode.io.eq := stack.io.eq
  decode.io.lt := stack.io.lt
  decode.io.bcopd := bcfetch.io.opd

  // ==========================================================================
  // Stack Stage Connections
  // ==========================================================================

  // din mux: ir(1:0) selects between ldmrd, ldop (CU result), ldbcstart, (freed slot)
  val dinMuxSel = RegNext(fetch.io.ir_out(1 downto 0)) init(0)
  dinMuxSel.simPublic()
  stack.io.din := dinMuxSel.mux(
    0 -> io.memRdData,
    1 -> cu.io.dout.asBits,
    2 -> io.memBcStart.asBits.resized,
    3 -> B(0, 32 bits)  // freed (was ldmulh)
  )

  stack.io.dirAddr := decode.io.dirAddr.asUInt
  stack.io.opd := bcfetch.io.opd
  stack.io.jpc := bcfetch.io.jpc_out

  // Control signals from decode
  stack.io.selSub := decode.io.selSub
  stack.io.selAmux := decode.io.selAmux
  stack.io.enaA := decode.io.enaA
  stack.io.selBmux := decode.io.selBmux
  stack.io.selLog := decode.io.selLog
  stack.io.selShf := decode.io.selShf
  stack.io.selLmux := decode.io.selLmux
  stack.io.selImux := decode.io.selImux
  stack.io.selRmux := decode.io.selRmux
  stack.io.selSmux := decode.io.selSmux
  stack.io.selMmux := decode.io.selMmux
  stack.io.selRda := decode.io.selRda
  stack.io.selWra := decode.io.selWra
  stack.io.wrEna := decode.io.wrEna
  stack.io.enaB := decode.io.enaB
  stack.io.enaVp := decode.io.enaVp
  stack.io.enaAr := decode.io.enaAr

  // DSP multiply trigger wiring
  if (config.useDspMul) {
    stack.io.dspMulTrigger.get := decode.io.dspMulTrigger.get
  }

  // Debug ports
  stack.io.debugRamAddr := io.debugRamAddr
  stack.io.debugRamWrAddr := 0
  stack.io.debugRamWrData := 0
  stack.io.debugRamWrEn := False
  io.debugRamData := stack.io.debugRamData

  // ==========================================================================
  // Compute Unit Top Wiring
  // ==========================================================================

  cu.io.din := stack.io.aout.asUInt
  cu.io.push := decode.io.cuPush
  cu.io.opcode := decode.io.cuOpcode
  cu.io.start := decode.io.cuStart
  cu.io.pop := decode.io.cuPop

  io.hwBusy := cu.io.busy

  // ==========================================================================
  // Output Connections
  // ==========================================================================

  // Memory control signals from decode (wire field-by-field: MemoryControl -> MemCtrlInput)
  io.memCtrl.rd := decode.io.memIn.rd
  io.memCtrl.rdc := decode.io.memIn.rdc
  io.memCtrl.rdf := decode.io.memIn.rdf
  io.memCtrl.wr := decode.io.memIn.wr
  io.memCtrl.wrf := decode.io.memIn.wrf
  io.memCtrl.addrWr := decode.io.memIn.addrWr
  io.memCtrl.bcRd := decode.io.memIn.bcRd
  io.memCtrl.stidx := decode.io.memIn.stidx
  io.memCtrl.iaload := decode.io.memIn.iaload
  io.memCtrl.iastore := decode.io.memIn.iastore
  io.memCtrl.getfield := decode.io.memIn.getfield
  io.memCtrl.putfield := decode.io.memIn.putfield
  io.memCtrl.putref := decode.io.memIn.putref
  io.memCtrl.getstatic := decode.io.memIn.getstatic
  io.memCtrl.putstatic := decode.io.memIn.putstatic
  io.memCtrl.copy := decode.io.memIn.copy
  io.memCtrl.cinval := decode.io.memIn.cinval
  io.memCtrl.bcopd := decode.io.memIn.bcopd

  // Stack outputs
  io.aout := stack.io.aout
  io.bout := stack.io.bout
  io.aNext := stack.io.aNext
  io.aLoad := stack.io.aLoad

  // Bytecode operand
  io.bcopd := bcfetch.io.opd

  // Pipeline status
  io.pc := fetch.io.pc_out
  io.spOv := stack.io.spOv
  stack.io.gcFlushReq := io.gcFlushReq
  io.gcFlushDone := stack.io.gcFlushDone
  // Every term of bsy that is the pipeline's own: a store still being written,
  // a compute unit running, a stack-cache transfer. With none of them, a core
  // whose bsy is held high by a GC halt cannot move until the halt is released.
  //
  // And no STACK write in flight: the last instruction before the wait lands
  // its write a cycle after decode and dirties its bank a cycle after that.
  // Without this the acknowledgement rose for a cycle with the stack still
  // "flushed", then fell as that write dirtied a bank -- measured twice in 8
  // collections by JopSmpStackLoopCacheSim.
  io.waitHeld := fetch.io.atWait && !decode.io.wrDly && !cu.io.busy && !stackRotBusy &&
    stack.io.writesQuiet
  io.jpc := bcfetch.io.jpc_out
  io.instr := fetch.io.dout
  io.jfetch := fetch.io.nxt
  io.jopdfetch := fetch.io.opd

  // Memory busy (pipeline-level: includes wrDly)
  io.memBusyOut := io.memBusy

  // Debug
  io.debugBcRd := decode.io.memIn.bcRd
  io.debugAddrWr := decode.io.memIn.addrWr
  io.debugRdc := decode.io.memIn.rdc
  io.debugRd := decode.io.memIn.rd

  // Debug registers for debug controller
  io.debugSp := stack.io.debugSp
  io.debugVp := stack.io.debugVp
  io.debugAr := stack.io.debugAr
  io.debugFlags := stack.io.zf ## stack.io.nf ## stack.io.eq ## stack.io.lt
  io.debugMulResult := cu.io.dout.asBits

  // ==========================================================================
  // Stack Cache DMA Passthrough
  // ==========================================================================

  if (config.stackConfig.useStackCache) {
    // Bank RAM access: DMA → stack stage
    stack.io.dmaBankRdAddr.get := io.dmaBankRdAddr.get
    io.dmaBankRdData.get := stack.io.dmaBankRdData.get
    stack.io.dmaBankWrAddr.get := io.dmaBankWrAddr.get
    stack.io.dmaBankWrData.get := io.dmaBankWrData.get
    stack.io.dmaBankWrEn.get := io.dmaBankWrEn.get
    stack.io.dmaBankSelect.get := io.dmaBankSelect.get

    // DMA control: stack stage rotation controller → JopCore
    io.dmaStart.get := stack.io.dmaStart.get
    io.dmaIsSpill.get := stack.io.dmaIsSpill.get
    io.dmaExtAddr.get := stack.io.dmaExtAddr.get
    io.dmaWordCount.get := stack.io.dmaWordCount.get
    io.dmaBank.get := stack.io.dmaBank.get
    io.dmaSingle.get := stack.io.dmaSingle.get
    io.dmaSingleWrData.get := stack.io.dmaSingleWrData.get
    stack.io.dmaSingleRdData.get := io.dmaSingleRdData.get

    // DMA status: JopCore → stack stage
    stack.io.dmaBusy.get := io.dmaBusy.get
    stack.io.dmaDone.get := io.dmaDone.get

    // Debug passthrough
    io.scDebugRotState.get := stack.io.scDebugRotState.get
    io.scDebugActiveBankIdx.get := stack.io.scDebugActiveBankIdx.get
    io.scDebugBankBase.get := stack.io.scDebugBankBase.get
    io.scDebugBankResident.get := stack.io.scDebugBankResident.get
    io.scDebugBankDirty.get := stack.io.scDebugBankDirty.get
    io.scDebugNeedsRot.get := stack.io.scDebugNeedsRot.get
    io.scDebugShadowsOk.get := stack.io.scDebugShadowsOk.get

    // Write-snoop debug passthrough
    io.scDebugPipeWrAddr.get := stack.io.scDebugPipeWrAddr.get
    io.scDebugPipeWrData.get := stack.io.scDebugPipeWrData.get
    io.scDebugPipeWrEn.get := stack.io.scDebugPipeWrEn.get

    // VP+0 readback passthrough
    io.scDebugVp0Data.get := stack.io.scDebugVp0Data.get
  }
}
