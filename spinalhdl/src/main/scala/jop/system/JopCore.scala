// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.config._
import jop.debug.DebugStop
import jop.pipeline._
import jop.memory._
import jop.io._
import spinal.lib.com.eth._
import jop.JopPipeline
import hw.memory.MemFill

/**
 * JOP Core - Complete JOP Processor with BMB Memory Interface and Internal I/O
 *
 * Integrates:
 * - JopPipeline: All pipeline stages (BytecodeFetch, Fetch, Decode, Stack, Mul)
 * - Memory controller with BMB controller interface
 * - Sys: System I/O (clock counter, watchdog, CmpSync lock, etc.)
 * - Uart (optional): UART TX/RX with FIFOs
 *
 * The BMB controller interface connects to external memory (BmbOnChipRam, BmbSdramCtrl, etc.)
 *
 * @param config System configuration
 * @param romInit Optional microcode ROM initialization
 * @param ramInit Optional stack RAM initialization
 * @param jbcInit Optional JBC RAM initialization
 */
case class JopCore(
  config: JopCoreConfig = JopCoreConfig(),
  romInit: Option[Seq[BigInt]] = None,
  ramInit: Option[Seq[BigInt]] = None,
  jbcInit: Option[Seq[BigInt]] = None,
  ethTxCd: Option[ClockDomain] = None,
  ethRxCd: Option[ClockDomain] = None,
  vgaCd:   Option[ClockDomain] = None
) extends Component {

  val io = new Bundle {
    // BMB controller interface to external memory
    val bmb = master(Bmb(config.memConfig.bmbParameter))

    // Stack cache DMA BMB master (optional, only when useStackCache)
    val stackDmaBmb = if (config.useStackCache) Some(master(Bmb(config.memConfig.bmbParameter))) else None

    // Block-fill sideband to a fill-capable backend (optional, e.g. SDR)
    val fill = if (config.memConfig.hasBackendFill) Some(master(MemFill(config.memConfig.addressWidth))) else None

    // Control port to the CLUSTER-level card table (see the card-table section
    // below). The table is not per core: that is item 1's bug.
    val card = if (config.memConfig.hasCardTable) Some(master(CardCtrlPort())) else None

    // CmpSync interface
    val syncIn  = in(SyncOut())    // From CmpSync: halted + signal
    val syncOut = out(SyncIn())    // To CmpSync: lock request + signal

    // Watchdog from Sys
    val wd = out Bits(32 bits)

    // DMA BMB master ports (for devices with hasDma, e.g. VGA framebuffer reads)
    val dmaBmbCount = DeviceTypes.dmaCount(config.effectiveDevices)
    val dmaBmb = Vec(master(Bmb(config.memConfig.bmbParameter)), dmaBmbCount)

    // Pipeline status
    val pc        = out UInt(config.pcWidth bits)
    val jpc       = out UInt((config.jpcWidth + 1) bits)
    val instr     = out Bits(config.instrWidth bits)
    val jfetch    = out Bool()
    val jopdfetch = out Bool()

    // Stack outputs
    val aout      = out Bits(config.dataWidth bits)
    val bout      = out Bits(config.dataWidth bits)

    // Memory controller status
    val memBusy   = out Bool()

    // Debug: UART TX snoop (captures I/O write to UART data register)
    val uartTxData  = out Bits(8 bits)
    val uartTxValid = out Bool()

    // Debug: exception fired (from internal Sys)
    val debugExc = out Bool()
    // ...and which one. Lets a cluster-level probe distinguish a core that
    // derailed into a null-pointer trap from one that took a legitimate trap.
    val debugExcType = out Bits(8 bits)
    // The array-bounds fault's operands, straight from the memory controller.
    val debugAbFire   = out Bool()
    val debugAbIndex  = out UInt(config.memConfig.addressWidth bits)
    val debugAbLength = out UInt(config.memConfig.addressWidth bits)
    val debugAbHandle = out UInt(config.memConfig.addressWidth bits)

    // Debug: bytecode cache fill
    val debugBcRd = out Bool()

    // Debug: memory controller state
    val debugMemState = out UInt(5 bits)
    val debugMemHandleActive = out Bool()
    val debugBcFillAddr = out UInt(config.memConfig.addressWidth bits)
    val debugBcFillLen = out UInt(10 bits)
    val debugBcFillCount = out UInt(10 bits)
    val debugBcRdCapture = out Bits(32 bits)
    val debugAddrWr = out Bool()  // Decode stage addrWr signal
    val debugRdc = out Bool()     // Memory read combined (stmrac)
    val debugRd = out Bool()      // Memory read (stmra)

    // Debug: RAM slot read
    val debugRamAddr = in UInt(config.ramWidth bits)
    val debugRamData = out Bits(32 bits)

    // Debug: I/O activity counters
    val debugIoRdCount = out UInt(16 bits)
    val debugIoWrCount = out UInt(16 bits)

    // Halted by the LOCK MANAGER (Sys.io.halted <- syncIn.halted: Ihlu or
    // CmpSync, plus gcHalt during a stop-the-world). Distinct from the
    // debugger's hold (DebugStop).
    //
    // Exposed because the cluster cannot read a grandchild's port — reaching for
    // `cores(i).sys.io.halted` there is a HIERARCHY VIOLATION. An OUTPUT is safe
    // to add unconditionally: parents need not drive it, unlike the rootData
    // INPUT whose unconditional addition broke every single-core harness with
    // NO DRIVER.
    val debugSyncHalted = out Bool()

    /** The debugger's hold on this core, and the console it shares (core 0's). */
    val dbg       = config.debug.isDefined generate slave(jop.debug.DebugCorePort(config.stackConfig.spWidth))
    val debugLink = config.sharesConsole generate master(jop.debug.DebugLink())

    val debugSp   = out UInt(config.stackConfig.spWidth bits)

    // Cross-core GC root access (see Sys.io.rootSel). `rootSel` is this core's
    // request; `rootData` is the answer the cluster muxes back from the target.
    // Only exist on a multi-core build: with one core there is no other core's
    // stack to read, and making them unconditional forced every single-core
    // harness to tie them off. Fifteen of them already tie off debugRamAddr;
    // adding a second such obligation broke all three CI sims at ELABORATION
    // time, which `compile Test/compile` does not catch.
    val rootSel   = (config.cpuCnt > 1) generate (out Bits(22 bits))
    val rootData  = (config.cpuCnt > 1) generate (in Bits(32 bits))
    // Top-of-stack registers of THIS core, readable by a collector on another
    // core. Not in stack RAM, so a root scan that ignores them loses objects.
    val stackA    = (config.cpuCnt > 1) generate (out Bits(config.dataWidth bits))
    val stackB    = (config.cpuCnt > 1) generate (out Bits(config.dataWidth bits))
    val debugVp   = out UInt(config.stackConfig.spWidth bits)
    val debugAr   = out UInt(config.stackConfig.spWidth bits)
    val debugFlags = out Bits(4 bits)
    val debugMulResult = out Bits(config.dataWidth bits)
    val debugAddrReg   = out UInt(config.memConfig.addressWidth bits)
    val debugRdDataReg = out Bits(config.dataWidth bits)
    val debugInstr     = out Bits(config.instrWidth bits)
    val debugBcopd     = out Bits(16 bits)

    // Stack cache debug (optional)
    val scDebugRotState     = if (config.useStackCache) Some(out UInt(4 bits)) else None
    val scDebugActiveBankIdx = if (config.useStackCache) Some(out UInt(2 bits)) else None
    val scDebugBankBase     = if (config.useStackCache) Some(out Vec(UInt(config.stackConfig.spWidth bits), 3)) else None
    val scDebugBankResident = if (config.useStackCache) Some(out Bits(3 bits)) else None
    val scDebugBankDirty    = if (config.useStackCache) Some(out Bits(3 bits)) else None
    val scDebugNeedsRot     = if (config.useStackCache) Some(out Bool()) else None
    val scDebugShadowsOk    = if (config.useStackCache) Some(out Bool()) else None

    // Write-snoop debug (passthrough from StackStage via JopPipeline)
    val scDebugPipeWrAddr = if (config.useStackCache) Some(out UInt(config.stackConfig.spWidth bits)) else None
    val scDebugPipeWrData = if (config.useStackCache) Some(out Bits(config.dataWidth bits)) else None
    val scDebugPipeWrEn   = if (config.useStackCache) Some(out Bool()) else None
    val scDebugVp0Data    = if (config.useStackCache) Some(out Bits(config.dataWidth bits)) else None

    // Snoop bus for cross-core cache invalidation
    val snoopOut = if (config.memConfig.hasSnoopOut) {
      val maxIdxBits = config.memConfig.acacheMaxIndexBits.max(config.memConfig.ocacheMaxIndexBits)
      Some(out(CacheSnoopOut(config.memConfig.addressWidth, maxIdxBits)))
    } else None
    val snoopIn = if (config.memConfig.useAcache || config.memConfig.useOcache) {
      val maxIdxBits = config.memConfig.acacheMaxIndexBits.max(config.memConfig.ocacheMaxIndexBits)
      Some(in(CacheSnoopIn(config.memConfig.addressWidth, maxIdxBits)))
    } else None
  }

  // ==========================================================================
  // Pipeline
  // ==========================================================================

  val pipeline = JopPipeline(config, romInit, ramInit, jbcInit)

  // ==========================================================================
  // Memory Controller
  // ==========================================================================

  val memCtrl = BmbMemoryController(config.memConfig, config.jpcWidth, config.blockBits, aoutDecodeIn = true,
    ioAddrBits = config.ioAddrBits)

  // Connect BMB controller to external interface
  io.bmb <> memCtrl.io.bmb
  io.fill.foreach { f => f <> memCtrl.io.fill.get }

  // ==========================================================================
  // Pipeline <-> Memory Controller Wiring
  // ==========================================================================

  // Pipeline -> MemCtrl
  memCtrl.io.memIn := pipeline.io.memCtrl
  memCtrl.io.aout := pipeline.io.aout
  // The read path's decodes of TOS, registered beside the stack's A (item 41).
  memCtrl.io.aoutDecode.get := AoutDecode.registered(pipeline.io.aNext, pipeline.io.aLoad,
    config.memConfig.addressWidth)
  memCtrl.io.bout := pipeline.io.bout
  memCtrl.io.bcopd := pipeline.io.bcopd

  // MemCtrl -> Pipeline
  pipeline.io.memRdData := memCtrl.io.memOut.rdData
  pipeline.io.memBcStart := memCtrl.io.memOut.bcStart
  pipeline.io.jbcWrAddr := memCtrl.io.jbcWrite.addr
  pipeline.io.jbcWrData := memCtrl.io.jbcWrite.data
  pipeline.io.jbcWrEn := memCtrl.io.jbcWrite.enable

  // ==========================================================================
  // Snoop Bus Wiring
  // ==========================================================================

  io.snoopOut.foreach { so =>
    memCtrl.io.snoopOut.foreach { mso =>
      so := mso
    }
  }
  io.snoopIn.foreach { si =>
    memCtrl.io.snoopIn.foreach { msi =>
      msi := si
    }
  }

  // ==========================================================================
  // Stack Cache DMA (optional, only when useStackCache)
  // ==========================================================================

  if (config.useStackCache) {
    val cc = config.stackConfig.cacheConfig.get
    val dma = StackCacheDma(cc, config.memConfig.bmbParameter)

    // BMB master → external port (arbitrated at JopCluster level)
    // Pipeline the response path to break timing from BmbSdramCtrl32 through
    // the BMB arbiter response routing to the DMA's spillData capture register.
    io.stackDmaBmb.get <> dma.io.bmb.pipelined(rspValid = true)

    // DMA bank RAM access → pipeline stack cache
    pipeline.io.dmaBankRdAddr.get := dma.io.bankRdAddr
    dma.io.bankRdData := pipeline.io.dmaBankRdData.get
    pipeline.io.dmaBankWrAddr.get := dma.io.bankWrAddr
    pipeline.io.dmaBankWrData.get := dma.io.bankWrData
    pipeline.io.dmaBankWrEn.get := dma.io.bankWrEn
    pipeline.io.dmaBankSelect.get := dma.io.bankSelect

    // Control: stack stage rotation controller → DMA
    dma.io.start := pipeline.io.dmaStart.get
    dma.io.isSpill := pipeline.io.dmaIsSpill.get
    dma.io.extAddr := pipeline.io.dmaExtAddr.get.resized
    dma.io.wordCount := pipeline.io.dmaWordCount.get
    dma.io.bank := pipeline.io.dmaBank.get
    dma.io.single := pipeline.io.dmaSingle.get
    dma.io.singleWrData := pipeline.io.dmaSingleWrData.get
    pipeline.io.dmaSingleRdData.get := dma.io.singleRdData

    // Status: DMA → stack stage
    pipeline.io.dmaBusy.get := dma.io.busy
    pipeline.io.dmaDone.get := dma.io.done

    // Debug passthrough
    io.scDebugRotState.get := pipeline.io.scDebugRotState.get
    io.scDebugActiveBankIdx.get := pipeline.io.scDebugActiveBankIdx.get
    io.scDebugBankBase.get := pipeline.io.scDebugBankBase.get
    io.scDebugBankResident.get := pipeline.io.scDebugBankResident.get
    io.scDebugBankDirty.get := pipeline.io.scDebugBankDirty.get
    io.scDebugNeedsRot.get := pipeline.io.scDebugNeedsRot.get
    io.scDebugShadowsOk.get := pipeline.io.scDebugShadowsOk.get

    // Write-snoop debug passthrough
    io.scDebugPipeWrAddr.get := pipeline.io.scDebugPipeWrAddr.get
    io.scDebugPipeWrData.get := pipeline.io.scDebugPipeWrData.get
    io.scDebugPipeWrEn.get := pipeline.io.scDebugPipeWrEn.get
    io.scDebugVp0Data.get := pipeline.io.scDebugVp0Data.get
  }

  // ==========================================================================
  // Internal I/O Subsystem
  // ==========================================================================

  // I/O address (8 or 16 bits, decoded by JopIoSpace match predicates)
  val ioAddr = memCtrl.io.ioAddr

  // Number of I/O interrupt sources
  val numIoInt = config.effectiveNumIoInt

  // System I/O (0xF0-0xFF, always present, manually wired)
  val sys = Sys(clkFreq = config.clkFreq, cpuId = config.cpuId, cpuCnt = config.cpuCnt, numIoInt = numIoInt,
    perfCounters = config.memConfig.hasPerfCounters,
    memEndWords = config.memConfig.usableMemWords(config.cpuCnt),
    fpuCapability = if (config.needsFloatCompute) 1 else 0)
  // Stall profiling taps: the same two signals the simulations use, so the
  // hardware table is directly comparable with MemProfile's.
  sys.io.spOv := pipeline.io.spOv
  pipeline.io.gcFlushReq := sys.io.gcFlushReq
  sys.io.gcFlushDone := pipeline.io.gcFlushDone
  // The condition that requests the flush also STOPS the core, at its next
  // bytecode boundary (item 165): a GC halt from another core, and not a lock
  // owner, which is exempt from the halt so that it can drain.
  //
  // REGISTERED: `halted` is the lock manager's cross-core arbitration, and
  // unregistered it would run on into the jump table's mux and the microcode
  // address. A cycle late costs at most one more bytecode before the stop,
  // and the acknowledgement waits for `coreStopped` regardless.
  pipeline.io.gcStop := RegNext(sys.io.gcFlushReq) init (False)
  sys.io.memState := memCtrl.io.debug.state
  sys.io.memBusy  := memCtrl.io.memOut.busy

  sys.io.addr   := JopIoSpace.sysAddr(ioAddr)
  sys.io.rd     := memCtrl.io.ioRd && JopIoSpace.isSys(ioAddr)
  sys.io.wr     := memCtrl.io.ioWr && JopIoSpace.isSys(ioAddr)
  sys.io.wrData := memCtrl.io.ioWrData

  // CmpSync interface
  sys.io.syncIn := io.syncIn
  io.syncOut := sys.io.syncOut

  // Exception from Sys
  pipeline.io.exc := sys.io.exc

  // Interrupts: now generated internally by Sys
  pipeline.io.irq := sys.io.irq
  pipeline.io.irqEna := sys.io.irqEna
  pipeline.io.irqPending := sys.io.irqPending
  sys.io.ackIrq := pipeline.io.ackIrq
  sys.io.ackExc := pipeline.io.ackExc

  // ---------- Pluggable I/O: allocate addresses and instantiate devices ----------
  val ctx = DeviceContext(vgaCd, ethTxCd, ethRxCd)
  val allDescriptors = config.effectiveDeviceDescriptors(ctx)
  // Placed by the build's one allocation, the one Const.java is written from
  // (status item 122). This core used to allocate over its own devices alone.
  val ioBases = IoAddressAllocator.placement(config)
  val allocatedDevices = allDescriptors.map(d => AllocatedDevice(d, ioBases(d.name)))
  IoAddressAllocator.printAllocation(allocatedDevices)

  // Instantiate all devices and wire HasBusIo interface
  val ioDevices: Map[String, Component with HasBusIo] =
    allocatedDevices.map { ad =>
      val dev = ad.descriptor.factory(config)
      dev.busAddr   := ad.subAddr(ioAddr)
      dev.busRd     := memCtrl.io.ioRd && ad.isSelected(ioAddr)
      dev.busWr     := memCtrl.io.ioWr && ad.isSelected(ioAddr)
      dev.busWrData := memCtrl.io.ioWrData
      dev.busBoutSink.foreach(_ := pipeline.io.bout)
      ad.descriptor.name -> dev
    }.toMap

  // Pipeline busy: memory busy OR halted OR debug halt OR HW compute OR ext device busy
  val extBusy = ioDevices.values.flatMap(_.busBusy).foldLeft(False: Bool)(_ || _)
  // The card-table clear-all sweep stalls the pipeline for its duration, so
  // `Native.wr(-1, IO_CARD_CLEAR)` returns only once the table is clear. Same
  // treatment the zero-fill DMA gets via notBusy. Status item 131.
  val cardBusy = io.card.map(_.busy).getOrElse(False)
  val dbgHold = config.debug.isDefined generate Bool()
  pipeline.io.memBusy := (if (config.debug.isDefined) memCtrl.io.memOut.busy || sys.io.halted || dbgHold || pipeline.io.hwBusy || extBusy || cardBusy
    else memCtrl.io.memOut.busy || sys.io.halted || pipeline.io.hwBusy || extBusy || cardBusy)
  // STOPPED, for the collector's acknowledgement (item 165): held on a wait
  // with nothing of THIS core's in flight. A core can be halted and still
  // running toward its next wait; only a stopped one can be scanned.
  //
  // Not `cardBusy`: the card table's clear sweep is the COLLECTOR's, and the
  // cluster drives its busy into every core (JopCluster, `ports.foreach(_.busy
  // := ct.io.clrBusy)`). With it here the acknowledgement dropped during each
  // collection's own card clear while the halted core sat frozen -- measured,
  // once per collection in JopSmpStackLoopSim.
  //
  // The memory controller IDLE, not merely `!busy`: busy drops in the cycle a
  // response arrives, while the transaction is still finishing.
  sys.io.coreStopped := pipeline.io.waitHeld && memCtrl.io.debug.idle && !pipeline.io.hwBusy && !extBusy

  // Interrupts: each device's from its first number up (DeviceTypes.
  // interruptNumbers, which Const.java's INT_ constants come from). ioInt(0) is
  // number 1: number 0 is the timer's, inside Sys.
  sys.io.ioInt := 0
  private val interruptNumbers = DeviceTypes.interruptNumbers(config.effectiveDevices)
  allocatedDevices.foreach { ad =>
    val irqs = ioDevices(ad.descriptor.name).busInterrupts
    require(irqs.size == ad.descriptor.interruptCount,
      s"device '${ad.descriptor.name}' has ${irqs.size} interrupts, its type says ${ad.descriptor.interruptCount}")
    irqs.zipWithIndex.foreach { case (irq, i) => sys.io.ioInt(interruptNumbers(ad.descriptor.name) - 1 + i) := irq }
  }

  // ---------- Card table (generational GC card-marking barrier, Stage 1) ----------
  // Passive write snoop marks the covering card for stores into [tenureLo, tenureHi);
  // decoded as an I/O slave (CARD_BASE) for config/read/clear. See CardTable.scala.
  // The table itself is CLUSTER-level, not per core. A per-core table snooping
  // this core's BMB command sits ahead of the arbiter and therefore sees only
  // this core's writes, which makes generational GC unsound on SMP: a
  // tenured->nursery store by another core marks the wrong table and the young
  // object is collected while live (item 1; reproduced by java/apps/SmpGcTest,
  // 192/192 references lost with the guard removed). The core keeps only the
  // I/O decode and forwards it over CardCtrlPort; JopCluster owns the table and
  // snoops the memory-side bus. SHIFT and COUNT are compile-time constants, so
  // they are answered here rather than travelling over the port.
  val cardRdData = Bits(32 bits)
  cardRdData := 0
  if (config.memConfig.hasCardTable) {
    val mc   = config.memConfig
    val port = io.card.get
    val csel = JopIoSpace.cardSel(ioAddr)

    port.wr     := memCtrl.io.ioWr && JopIoSpace.isCard(ioAddr)
    port.sel    := csel
    port.wrData := memCtrl.io.ioWrData

    switch(csel) {
      is(JopIoSpace.CardReg.DATA)  { cardRdData := port.rdData }               // 32 cards at IDX
      is(JopIoSpace.CardReg.SHIFT) { cardRdData := B(mc.cardShift, 32 bits) }
      is(JopIoSpace.CardReg.COUNT) { cardRdData := B(mc.cardWords32, 32 bits) }  // in 32-card words
    }
  }

  // ---------- The debugger (jop.debug.DebugStop) ----------
  for (cfg <- config.debug) {
    val stop = DebugStop(cfg, config.pcWidth, config.jpcWidth, config.stackConfig.spWidth, config.memConfig.addressWidth)
    stop.io.port <> io.dbg
    stop.io.pipe <> pipeline.io.dbg
    stop.io.pc := pipeline.io.pc
    stop.io.jpc := pipeline.io.jpc
    stop.io.sp := pipeline.io.debugSp
    stop.io.vp := pipeline.io.debugVp
    stop.io.a := pipeline.io.aout
    stop.io.b := pipeline.io.bout
    // From the word `stbcrd` was given, start and length: bcFillAddr goes up with the fill.
    stop.io.method := (memCtrl.io.debug.bcRdCapture.asUInt >> 10).resize(config.memConfig.addressWidth)
    stop.io.cached := memCtrl.io.memOut.bcStart
    stop.io.locked := sys.io.halted
    stop.io.collecting := (sys.io.syncOut.gcHalt || io.syncIn.gcHaltActive) && !io.syncIn.haltViolated
    stop.io.stopped := sys.io.coreStopped
    dbgHold := stop.io.hold
    // What is written behind the caches goes the way of an atomic section's start.
    memCtrl.io.memIn.cinval.allowOverride()
    memCtrl.io.memIn.cinval := pipeline.io.memCtrl.cinval || io.dbg.forget
    if (cfg.microcode) stop.io.inner := Vec(
      pipeline.io.debugAr.asBits.resize(32), pipeline.io.debugMulResult.resize(32),
      memCtrl.io.debug.addrReg.asBits.resize(32), memCtrl.io.debug.addrReg.asBits.resize(32),
      memCtrl.io.debug.rdDataReg.resize(32), pipeline.io.aout.resize(32),
      pipeline.io.debugFlags.resize(32), pipeline.io.instr.resize(32), pipeline.io.bcopd.resize(32))
  }
  if (config.sharesConsole) {
    val uarts = ioDevices.values.collect { case u: jop.io.Uart => u }.toSeq
    require(uarts.size == 1, s"the debugger shares the console's UART, and this core has ${uarts.size} UARTs")
    uarts.head.link <> io.debugLink
  }

  // I/O read mux (Sys + all allocated devices + card table)
  val ioRdData = Bits(32 bits)
  ioRdData := 0
  when(JopIoSpace.isSys(ioAddr)) { ioRdData := sys.io.rdData }
  // Null UART: if UART not present, return TDRE=1 so writes silently succeed
  if (!config.hasDevice(DeviceType.Uart)) {
    when(JopIoSpace.isUart(ioAddr)) { ioRdData := B(1, 32 bits) }
  }
  allocatedDevices.foreach { ad =>
    when(ad.isSelected(ioAddr)) { ioRdData := ioDevices(ad.descriptor.name).busRdData }
  }
  if (config.memConfig.hasCardTable) {
    when(JopIoSpace.isCard(ioAddr)) { ioRdData := cardRdData }
  }
  memCtrl.io.ioRdData := ioRdData

  // ---------- Dynamic pin passthrough for all I/O device external pins ----------
  //
  // For each device that declares busExternalIo, create matching passthrough
  // ports on JopCore. This avoids SpinalHDL hierarchy violations when board
  // code needs to access device pins (txd, rxd, spi, vga, etc.).
  //
  // Board code accesses pins via: jopCore.devicePins("deviceName")

  val devicePins: Map[String, Bundle] =
    allocatedDevices.flatMap { ad =>
      val dev = ioDevices(ad.descriptor.name)
      dev.busExternalIo.map { extIo =>
        val pt = cloneOf(extIo).setName(s"io_${ad.descriptor.name}")
        for ((ptSig, devSig) <- pt.flatten.zip(extIo.flatten)) {
          if (devSig.isOutput) {
            out(ptSig)
            ptSig := devSig
          } else {
            in(ptSig)
            devSig := ptSig
          }
        }
        ad.descriptor.name -> pt
      }
    }.toMap

  /** A device's pin by the device's TYPE (status item 106): the preset names
   *  its devices as it likes, and a literal name found nothing, silently. */
  def devicePinOf[T <: Data](dt: DeviceType, pinName: String): T =
    devicePin[T](DeviceTypes.nameOf(config.effectiveDevices, dt).getOrElse(
      throw new NoSuchElementException(s"this core has no $dt")), pinName)

  /** Whether this core has a device of type `dt`. */
  def hasDeviceOf(dt: DeviceType): Boolean = DeviceTypes.nameOf(config.effectiveDevices, dt).isDefined

  /** Typed accessor for individual device pin signals.
   *  Usage: jopCore.devicePinOf[Bool](DeviceType.Uart, "txd")
   */
  def devicePin[T <: Data](deviceName: String, pinName: String): T = {
    val bundle = devicePins.getOrElse(deviceName,
      throw new NoSuchElementException(s"No device pins for '$deviceName'. Available: ${devicePins.keys.mkString(", ")}"))
    bundle.elements.find(_._1 == pinName).getOrElse(
      throw new NoSuchElementException(s"No pin '$pinName' on device '$deviceName'. Available: ${bundle.elements.map(_._1).mkString(", ")}"))
      ._2.asInstanceOf[T]
  }

  // ---------- DMA BMB master wiring (generic for any device with busDmaBmb) ----------
  {
    var dmaIdx = 0
    ioDevices.values.foreach { dev =>
      dev.busDmaBmb.foreach { dmaBmb =>
        io.dmaBmb(dmaIdx) <> dmaBmb
        dmaIdx += 1
      }
    }
  }

  // Watchdog output
  io.wd := sys.io.wd

  // Debug: UART TX snoop — registered to capture the single-cycle ioWr pulse
  // (combinational ioWr goes low before simulation can read it after waitSampling)
  val uartTxFire = memCtrl.io.ioWr && JopIoSpace.isUart(ioAddr) && JopIoSpace.uartAddr(ioAddr) === 1
  val uartTxValidReg = RegNext(uartTxFire) init(False)
  val uartTxDataReg = RegNextWhen(memCtrl.io.ioWrData(7 downto 0), uartTxFire) init(0)
  io.uartTxValid := uartTxValidReg
  io.uartTxData := uartTxDataReg

  // Debug RAM
  pipeline.io.debugRamAddr := io.debugRamAddr
  io.debugRamData := pipeline.io.debugRamData

  // ==========================================================================
  // Output Connections
  // ==========================================================================

  io.pc := pipeline.io.pc
  io.jpc := pipeline.io.jpc
  io.instr := pipeline.io.instr
  io.jfetch := pipeline.io.jfetch
  io.jopdfetch := pipeline.io.jopdfetch

  io.aout := pipeline.io.aout
  io.bout := pipeline.io.bout

  io.memBusy := memCtrl.io.memOut.busy

  io.debugExc := sys.io.exc
  io.debugExcType := sys.io.excType
  io.debugAbFire   := memCtrl.io.debug.abFire
  io.debugAbIndex  := memCtrl.io.debug.abIndex
  io.debugAbLength := memCtrl.io.debug.abLength
  io.debugAbHandle := memCtrl.io.debug.abHandle
  io.debugBcRd := pipeline.io.debugBcRd
  io.debugMemState := memCtrl.io.debug.state
  io.debugBcFillAddr := memCtrl.io.debug.bcFillAddr
  io.debugBcFillLen := memCtrl.io.debug.bcFillLen
  io.debugBcFillCount := memCtrl.io.debug.bcFillCount
  io.debugBcRdCapture := memCtrl.io.debug.bcRdCapture
  io.debugMemHandleActive := memCtrl.io.debug.handleActive
  io.debugAddrWr := pipeline.io.debugAddrWr
  io.debugRdc := pipeline.io.debugRdc
  io.debugRd := pipeline.io.debugRd

  // I/O activity counters
  val ioRdCounter = Reg(UInt(16 bits)) init(0)
  val ioWrCounter = Reg(UInt(16 bits)) init(0)
  when(memCtrl.io.ioRd) { ioRdCounter := ioRdCounter + 1 }
  when(memCtrl.io.ioWr) { ioWrCounter := ioWrCounter + 1 }
  io.debugIoRdCount := ioRdCounter
  io.debugIoWrCount := ioWrCounter

  io.debugSyncHalted := sys.io.halted

  // Debug controller register passthrough
  io.debugSp := pipeline.io.debugSp
  if (config.cpuCnt > 1) {
    io.rootSel := sys.io.rootSel
    sys.io.rootData := io.rootData
    io.stackA := pipeline.io.aout
    io.stackB := pipeline.io.bout
  } else {
    sys.io.rootData := 0
  }
  io.debugVp := pipeline.io.debugVp
  io.debugAr := pipeline.io.debugAr
  io.debugFlags := pipeline.io.debugFlags
  io.debugMulResult := pipeline.io.debugMulResult
  io.debugAddrReg := memCtrl.io.debug.addrReg
  io.debugRdDataReg := memCtrl.io.debug.rdDataReg
  io.debugInstr := pipeline.io.instr
  io.debugBcopd := pipeline.io.bcopd
}

/**
 * JOP System with Block RAM Backend
 *
 * Complete JOP core using BmbOnChipRam for memory.
 * Suitable for simulation and small FPGAs.
 */
case class JopCoreWithBram(
  config: JopCoreConfig = JopCoreConfig(),
  romInit: Option[Seq[BigInt]] = None,
  ramInit: Option[Seq[BigInt]] = None,
  jbcInit: Option[Seq[BigInt]] = None,
  mainMemInit: Seq[BigInt] = Seq()
) extends Component {

  val io = new Bundle {
    // CmpSync interface
    val syncIn  = in(SyncOut())
    val syncOut = out(SyncIn())

    // Watchdog from Sys
    val wd = out Bits(32 bits)

    // UART
    val txd = out Bool()
    val rxd = in Bool()

    // Pipeline status
    val pc        = out UInt(config.pcWidth bits)
    val jpc       = out UInt((config.jpcWidth + 1) bits)
    val instr     = out Bits(config.instrWidth bits)
    val jfetch    = out Bool()
    val jopdfetch = out Bool()

    // Stack outputs
    val aout      = out Bits(config.dataWidth bits)
    val bout      = out Bits(config.dataWidth bits)

    // Memory controller status
    val memBusy   = out Bool()

    // Debug: UART TX snoop
    val uartTxData  = out Bits(8 bits)
    val uartTxValid = out Bool()
  }

  // JOP System core
  val jopCore = JopCore(config, romInit, ramInit, jbcInit)

  // Block RAM with BMB interface
  val ram = BmbOnChipRam(
    p = config.memConfig.bmbParameter,
    size = config.memConfig.mainMemSize,
    hexInit = null
  )

  // Initialize RAM if data provided
  if (mainMemInit.nonEmpty) {
    ram.ram.init(mainMemInit.padTo(config.memConfig.mainMemWords.toInt, BigInt(0)).map(v => B(v, 32 bits)))
  }

  // Connect BMB interfaces
  ram.io.bus << jopCore.io.bmb

  // CmpSync passthrough
  jopCore.io.syncIn := io.syncIn
  io.syncOut := jopCore.io.syncOut

  // UART passthrough (via dynamic devicePins)
  if (jopCore.hasDeviceOf(DeviceType.Uart)) {
    io.txd := jopCore.devicePinOf[Bool](DeviceType.Uart, "txd")
    jopCore.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.rxd
  } else {
    io.txd := True  // Idle when no UART
  }

  // Watchdog passthrough
  io.wd := jopCore.io.wd

  // Pipeline outputs
  io.pc := jopCore.io.pc
  io.jpc := jopCore.io.jpc
  io.instr := jopCore.io.instr
  io.jfetch := jopCore.io.jfetch
  io.jopdfetch := jopCore.io.jopdfetch

  io.aout := jopCore.io.aout
  io.bout := jopCore.io.bout

  io.memBusy := jopCore.io.memBusy

  // Debug passthrough
  io.uartTxData := jopCore.io.uartTxData
  io.uartTxValid := jopCore.io.uartTxValid

  // Tie unused debug inputs
  jopCore.io.debugRamAddr := 0

  // Tie off snoop (single-core, no other cores to snoop from)
  jopCore.io.snoopIn.foreach { si =>
    si.valid   := False
    si.isArray := False
    si.handle  := 0
    si.index   := 0
  }
}

/**
 * Generate Verilog for JopCore
 */
object JopCoreVerilog extends App {
  // spinalhdl/generated, matching JopTopVerilog and the rest of the top-level
  // flow, and gitignored. This used to write to a bare "generated" at the repo
  // root, which was not ignored -- so the .v landed in version control and every
  // run of this (including CI's elaboration check) dirtied the working tree with
  // a spurious diff.
  SpinalConfig(
    mode = Verilog,
    targetDirectory = jop.generate.BuildLayout.default.standaloneDir("JopCore")
  ).generate(JopCore())
}
