// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * System I/O device — matches VHDL sc_sys.vhd
 *
 * Provides clock cycle counter, prescaled microsecond counter,
 * watchdog register, CPU ID, signal register, CMP lock interface,
 * and interrupt generation (timer + SW interrupts).
 *
 * Interrupt chain (matching VHDL sc_sys.vhd):
 *   timer_equ -> timer_int -> intstate(0) -> priority encoder -> irq_gate -> irq pulse
 *   SW write addr 2 -> swreq -> intstate -> priority encoder -> irq_gate -> irq pulse
 *   int_ena register gates the final irq output; cleared on ackIrq or ackExc.
 *
 * For multicore (cpuCnt > 1):
 *   - IO_LOCK (addr 5) read: returns halted/status from CmpSync
 *   - IO_LOCK (addr 5) write: acquires lock (sets lockReq)
 *   - IO_UNLOCK (addr 6) write: releases lock (clears lockReq)
 *   - io.halted output: pipeline stall when this core is halted by CmpSync
 *
 * @param clkFreq   System clock frequency (for microsecond prescaler)
 * @param cpuId     CPU identifier (for multi-core; 0 for single-core)
 * @param cpuCnt    Total number of CPUs (1 for single-core)
 * @param numIoInt  Number of external I/O interrupt sources (default 2, matching VHDL)
 */
case class Sys(clkFreq: HertzNumber, cpuId: Int = 0, cpuCnt: Int = 1, numIoInt: Int = 2, memEndWords: Int = 0,
                  fpuCapability: Int = 0, perfCounters: Boolean = false) extends Component {
  val io = new Bundle {
    // Memory-stall profiling inputs. Always present (two wires); the COUNTERS
    // are gated on `perfCounters`, so a production build pays nothing. That
    // matters: the XC7A100T closes at +0.001 ns and the DB V5 at +0.010 ns,
    // and eleven 32-bit counters is not free on a marginal fit.
    val memState = in UInt(5 bits)
    val memBusy  = in Bool()

    val addr   = in UInt(4 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
    val wd     = out Bits(32 bits)
    val exc    = out Bool()  // Exception pulse to bcfetch
    // The type that goes with that pulse, so a cluster-level probe can say WHICH
    // exception a derailed core took instead of only that it took one. Valid on
    // the same cycle as `exc` (excTypeReg and excPend are written together).
    val excType = out Bits(8 bits)

    // Interrupt outputs (to pipeline via JopCore)
    val irq    = out Bool()  // Interrupt request pulse
    val irqEna = out Bool()  // Interrupt enable (to bcfetch)
    /** LEVEL: some unmasked source is pending NOW (status item 188). The fetch
      * stage latches the `irq` pulse and must not act on it once the request
      * has gone -- cleared by IO_INTCLEARALL or masked -- or it dispatches
      * sys_int with nothing pending, intNr reads 0 and the scheduler runs. */
    val irqPending = out Bool()

    // Interrupt acknowledge inputs (from bcfetch via JopCore)
    val ackIrq = in Bool()   // Interrupt acknowledged by bcfetch
    val ackExc = in Bool()   // Exception acknowledged by bcfetch
    /** Stack overflow from StackStage, level. Raises EXC_SPOV on its rising
      * edge -- see the note where it is consumed. Item 133. */
    val spOv   = in Bool()
    /** Stop-the-world flush handshake, item 133: the lock manager says a halt
      * is in force, the stack cache says it has written itself out. */
    val gcFlushReq  = out Bool()
    val gcFlushDone = in Bool()
    /** This core is STOPPED: held on a microcode wait with nothing in flight
      * (JopCore). Passed to the lock manager, which ANDs it into the
      * collector's acknowledgement (item 165). */
    val coreStopped = in Bool()

    // External I/O interrupt inputs
    val ioInt  = in Bits(numIoInt bits)

    // CMP sync interface (active when cpuCnt > 1)
    val syncIn  = in(SyncOut())   // From CmpSync: halted status
    val syncOut = out(SyncIn())   // To CmpSync: lock request
    val halted  = out Bool()      // Pipeline stall signal

    // ------------------------------------------------------ CROSS-CORE ROOTS
    //
    // A garbage collector running on one core cannot see another core's roots:
    // stacks live in core-private RAM and `Native.rdIntMem` only ever reaches
    // the calling core's. Objects reachable only from another core's stack were
    // therefore collected while live (current-status item 1). This port lets a
    // collector read the roots of a HALTED core.
    //
    // `rootSel` is written once to choose what to look at, then `rootData`
    // reads it back:
    //   bits  7..0  index bits 7..0 (stack RAM word address)
    //   bits 11..8  target core id
    //   bits 13..12 what: 0 = stack word at index, 1 = SP, 2 = A, 3 = B
    //   bits 21..14 index bits 15..8 -- a stack RAM of 512+ words with no
    //               stack cache (item 197); an 8-bit index read it modulo 256
    //               and the collector lost core 1's deep roots (STACKROOT LOST)
    //
    // A and B matter as much as the stack: JOP keeps top-of-stack in those two
    // registers, so a freshly allocated handle sits in `a` before it ever
    // reaches RAM. Reading only the stack would look correct and still lose it.
    val rootSel  = out Bits(22 bits)
    val rootData = in Bits(32 bits)
  }

  // ==========================================================================
  // Counters
  // ==========================================================================

  // Clock cycle counter (free-running, every cycle)
  val clockCntReg = Reg(UInt(32 bits)) init(0)
  clockCntReg := clockCntReg + 1

  // MICROSECOND COUNTER, exact at any clock -- status item 187.
  //
  // This was the VHDL's divider, `div_val = clk_freq / 1_000_000 - 1` into an
  // 8-bit prescaler: a tick every floor(MHz) cycles. At the Wukong 6-core DDR3
  // profile's 91,675,834 Hz (the MIG ui_clk) that is 91, and every RT period,
  // sleep and IO_US_CNT reading ran 0.74 % fast; above 256 MHz the prescaler
  // had no room at all.
  //
  // Now a RATIONAL accumulator: add 1e6 every cycle, tick and subtract the
  // clock rate whenever the sum reaches it -- both divided by their gcd. The
  // average is exactly 1 MHz for any whole-Hz clock, and the error never
  // accumulates. At a whole number of MHz the gcd is 1e6, so it adds 1 modulo
  // MHz: the same tick on the same cycle as the old divider (SysUsCounterTest
  // holds that), and nothing changes on those designs. (A power-of-two
  // accumulator like UartBaudTick's would drift slightly even there.)
  // A fractional clock rate is rounded to the nearest Hz: under 1e-8.
  val (usInc, usMod) = Sys.usTickRatio(clkFreq)
  val usAccBits = log2Up(usMod + 1)
  val usAcc = Reg(UInt(usAccBits bits)) init(0)
  val usAccNext = usAcc +^ U(usInc, usAccBits bits)
  val usTick = usAccNext >= U(usMod, usAccBits + 1 bits)
  usAcc := Mux(usTick, usAccNext - U(usMod, usAccBits + 1 bits), usAccNext).resized
  val usCntReg = Reg(UInt(32 bits)) init(0)
  when(usTick) {
    usCntReg := usCntReg + 1
  }

  // Timer register (write: set timer value, read: us counter)
  val timerReg = Reg(UInt(32 bits)) init(0)

  // ==========================================================================
  // THE TIMER: ONE SHOT PER WRITE, DUE ON REACHING OR PASSING -- status item 188
  // ==========================================================================
  //
  // The VHDL compared for EQUALITY (`usCnt === timerReg`, an edge of it), so a
  // deadline written already in the past fired when the 32-bit microsecond
  // counter wrapped round to it -- about 71.6 minutes later. RtThreadImpl's
  // startMission writes `startTime = now + 10000` only after waiting for every
  // core, so a slow start-up left that core's scheduler dead for 72 minutes.
  // It also fired at reset (0 == 0) and again every wrap without a new write.
  //
  // Now writing IO_TIMER ARMS it, and it fires once, as soon as the counter
  // has reached the deadline: the signed difference `usCnt - timer >= 0`, so a
  // past deadline fires at once. The window is half the counter: a deadline
  // more than 2^31 us (~35.8 minutes) ahead counts as passed.
  val timerArmed = Reg(Bool()) init(False)
  val timerDue   = (usCntReg - timerReg).asSInt >= 0
  val timerInt   = timerArmed && timerDue

  // ==========================================================================
  // Interrupt state machines (matching VHDL intstate entity)
  // ==========================================================================

  // NUM_INT = numIoInt + 1 (timer interrupt is source 0)
  val NUM_INT = numIoInt + 1

  // Hardware request sources: timer (index 0) + I/O interrupts (indices 1..numIoInt)
  val hwReq = Bits(NUM_INT bits)
  hwReq(0) := timerInt
  if (numIoInt > 0) {
    hwReq(NUM_INT - 1 downto 1) := io.ioInt
  }

  // Software request (one-cycle pulse from addr 2 write)
  val swReq = Reg(Bits(NUM_INT bits)) init(0)

  // Interrupt mask (written at addr 8)
  val mask = Reg(Bits(NUM_INT bits)) init(0)

  // Clear all (one-cycle pulse from addr 9 write)
  val clearAll = Reg(Bool()) init(False)

  // Per-source acknowledge: decode prioint on ackIrq
  val prioInt = Bits(5 bits)  // forward declaration, assigned below
  val ack = Bits(NUM_INT bits)
  for (i <- 0 until NUM_INT) {
    ack(i) := io.ackIrq && (prioInt === B(i, 5 bits))
  }

  // Interrupt request = hardware OR software
  val intReq = hwReq | swReq

  // Instantiate intstate logic inline for each interrupt source
  // (VHDL uses a separate entity; we inline the SR flip-flop)
  val flag = Reg(Bits(NUM_INT bits)) init(0)
  val pending = Bits(NUM_INT bits)
  // A REQUEST WINS over the acknowledge or clear-all in its own cycle
  // (status item 188). The VHDL intstate cleared first (`when(ack || clearAll)
  // clear elsewhen(req) set`), so a request arriving in that cycle -- a device
  // re-asserting as it is serviced, a SWINT beside IO_INTCLEARALL -- was lost.
  // The clear takes what was pending before; the new request stays.
  for (i <- 0 until NUM_INT) {
    flag(i) := (flag(i) && !(ack(i) || clearAll)) || intReq(i)
    pending(i) := flag(i) && mask(i)
  }

  // ==========================================================================
  // Priority encoder: find highest-priority pending interrupt
  // Matching VHDL: scan from NUM_INT-1 downto 0, first (highest index) wins
  // ==========================================================================

  val intPend = Bool()
  intPend := False
  prioInt := B(0, 5 bits)
  for (i <- 0 until NUM_INT) {
    when(pending(i)) {
      intPend := True
      prioInt := B(i, 5 bits)
    }
  }
  // Last assignment wins in SpinalHDL (like VHDL process with loop + exit).
  // The loop above gives priority to the HIGHEST index. VHDL uses downto with
  // exit, which gives priority to the highest index too. Both match.

  // ==========================================================================
  // Interrupt processing (matching VHDL sc_sys.vhd lines 326-349)
  // ==========================================================================

  // THE PROGRAM'S ENABLE AND THE SYSTEM'S HOLD, apart -- status item 196.
  // `intEna` is IO_INT_ENA, the program's alone. The system masks interrupts
  // through two HOLDS instead: `monHold`, set by monitorenter and released by
  // the monitorexit that takes the lock count to 0 (IO_INT_HOLD), and
  // `excHold`, set when an exception is taken and released with it. They used
  // to share one bit: monitorexit wrote IO_INT_ENA = 1, so a program that had
  // turned interrupts off got them back at its next synchronized exit,
  // allocation or caught exception, and nothing could read the bit to restore.
  val intEna  = Reg(Bool()) init(False)
  val monHold = Reg(Bool()) init(False)
  val excHold = Reg(Bool()) init(False)
  val intOn   = intEna && !monHold && !excHold
  val irqGate = intPend && intOn
  val irqDly  = RegNext(irqGate) init(False)
  val intNr   = Reg(Bits(5 bits)) init(0)

  // Save processing interrupt number on acknowledge
  when(io.ackIrq) {
    intNr := prioInt
  }

  // IRQ output: single-cycle pulse on rising edge of irqGate
  io.irq := irqGate && !irqDly
  io.irqPending := intPend

  // IRQ enable output to pipeline (bcfetch uses this to gate interrupt acceptance)
  io.irqEna := intOn

  // A taken interrupt clears the program's enable: the handler runs with
  // interrupts off and JVMHelp.interrupt() turns them on as it returns -- they
  // were on, or it could not have been taken. A taken EXCEPTION holds them
  // instead, leaving the program's enable as it was: f_athrow's unlock(0)
  // releases the hold (it used to turn interrupts on outright, item 186).
  when(io.ackIrq) { intEna := False }
  when(io.ackExc) { excHold := True }

  // ==========================================================================
  // Watchdog register
  // ==========================================================================

  val wdReg = Reg(Bits(32 bits)) init(0)

  // ==========================================================================
  // Exception handling
  // ==========================================================================

  // Exception type register (addr 4, matching VHDL sc_sys exc_type)
  // Written by memory controller on null pointer / array bounds violations.
  // Read by JVMHelp.exception() to determine exception type.
  val excTypeReg = Reg(Bits(8 bits)) init(0)
  val excPend = Reg(Bool()) init(False)
  excPend := False  // default: cleared each cycle (set True on write to addr 4)

  // STACK OVERFLOW RAISES EXC_SPOV — status item 133.
  //
  // `spOv` is driven by StackStage and, until 2026-09-15, was read by nothing
  // outside JopPipelineTestRom. So EXC_SPOV was never raised in any
  // configuration and JVMHelp.java:110-113's recovery could not run. A
  // non-cache board overflowing its 192 usable stack words did not fault, it
  // WEDGED: DeepRecursion printed its name and then produced nothing for 60M
  // cycles, with no exception and no output.
  //
  // Rising edge, because spOvReg is a level (item 185) -- raising on the level
  // would re-raise every cycle until the unwind moves SP back down. The
  // threshold leaves a margin above it (`StackConfig.stackOverflowThreshold`:
  // 16 words in a 256-word RAM, 64 from 512 up -- item 197) that must hold
  // the largest one-step SP jump; raising an exception on a FULL stack would
  // have nowhere to go.
  //
  // Placed after the write decode below so a hardware overflow wins over a
  // simultaneous software write to IO_EXCEPTION: the overflow is the more
  // urgent fact and the software write can be retried.
  val spOvDly = RegNext(io.spOv) init(False)
  val spOvRise = io.spOv && !spOvDly

  // Exception pulse: single-cycle on rising edge of excPend (matching VHDL)
  val excDly = RegNext(excPend) init(False)
  io.exc := excPend && !excDly
  io.excType := excTypeReg

  // ==========================================================================
  // CMP sync registers
  // ==========================================================================

  // Lock request register: set on write to addr 5 (acquire), cleared on write to addr 6 (release).
  // In VHDL, req is held by pipeline stall (wr stays high while halted). In our design,
  // I/O writes are one-cycle pulses, so we use a held register instead.
  // Used by CmpSync (held level signal for lock ownership).
  val lockReqReg = Reg(Bool()) init(False)

  // IHLU request pulse: one-cycle pulse on each IO_LOCK or IO_UNLOCK write.
  // Used by IHLU (pulse-triggered per-object lock operations).
  val lockReqPulseReg = Reg(Bool()) init(False)

  // Lock data register: the write data from IO_LOCK/IO_UNLOCK write.
  // For IHLU, this is the object handle address (lock identifier).
  // For CmpSync, this value is ignored.
  val lockDataReg = Reg(Bits(32 bits)) init(0)

  // Lock operation register: False = lock (addr 5), True = unlock (addr 6).
  val lockOpReg = Reg(Bool()) init(False)

  // Boot signal register: set on write to addr 7 (IO_SIGNAL).
  // VHDL uses a one-cycle pulse (sync_in.s_in defaults to '0' each cycle).
  // We use a held register for robustness — once set, stays high so polling cores
  // always catch it regardless of timing alignment.
  val signalReg = Reg(Bool()) init(False)

  // GC halt register: when set, CmpSync/IHLU halts all OTHER cores.
  // Used for stop-the-world GC: the collecting core sets this before gc(),
  // clears it after gc(). All other cores' pipelines are frozen.
  val gcHaltReg = Reg(Bool()) init(False)

  /** Cross-core root selector; see io.rootSel. */
  val rootSelReg = Reg(Bits(22 bits)) init(0)

  // Clear one-cycle pulse by default
  lockReqPulseReg := False

  // Sync output to CmpSync/IHLU
  io.syncOut.req      := lockReqReg
  io.syncOut.reqPulse := lockReqPulseReg
  io.syncOut.s_in     := signalReg
  io.syncOut.gcHalt   := gcHaltReg
  io.syncOut.stackFlushed := io.gcFlushDone
  io.syncOut.stopped      := io.coreStopped
  // FLUSH ONLY A CORE THAT HAS ACTUALLY STOPPED. This used to be
  // `:= io.syncIn.gcHaltActive` alone, and that deadlocked the cluster.
  //
  // A LOCK OWNER IS EXEMPT FROM gcHalt ON PURPOSE (Ihlu.scala:371,
  // `halted := lockWait || (gcHaltFromOthers && !isLockOwner)`). Status item
  // 158 chose that deliberately: block every grant instead and a nested
  // `synchronized` inside a critical section waits for a grant that never
  // comes. The owner is meant to DRAIN -- finish its critical section, release
  // the lock, and only then halt, which is what makes the halted set monotone.
  //
  // Requesting the stack-cache flush from `gcHaltActive` alone hit that core
  // mid-drain. The flush raises `stackRotBusy`, and `fetch.io.extStall :=
  // stackRotBusy` (JopPipeline.scala:204) freezes the fetch PC outright -- so
  // the one core that MUST keep running to release its lock was frozen before
  // it could. It never released, never halted, never finished flushing, and
  // the collector span forever on `othersHalted` (which since 6249099 means
  // halted AND flushed). Observed in JopSmpStackCacheSdramSim at 9.08M cycles:
  // core 0 gcHaltReg=1 still running, core 1 ROTBUSY=1 with its PC pinned at
  // 0x0207 for 2M cycles and HALTED=0.
  //
  // ANDing in `halted` restores the assumption the flush code states about
  // itself -- "Nothing can dirty a bank meanwhile, the core is halted"
  // (StackStage) -- rather than leaving it aspirational. `halted` covers
  // `lockWait` too, and a core parked on lockWait is genuinely stopped, so
  // flushing it is safe.
  //
  // THAT ASSUMPTION WAS STILL ASPIRATIONAL -- status item 165. `halted` only
  // stops a core at its next microcode `wait`, and code that touches no memory
  // has none, so a halted core went on executing -- and dirtying banks -- after
  // the flush. `gcFlushDone` is live, so `othersHalted` dropped again, but the
  // collector reads it ONCE, in its spin, and a window it sampled was enough
  // to start the collection with that core running. Measured: the
  // acknowledgement withdrawn 189 of 190 times in 8 collections. Two things
  // now make the acknowledgement final: the core is stopped at its next
  // bytecode boundary (`sys_gcstop`, dispatched from `gcFlushReq` below), and
  // the lock manager acknowledges only a core that is also `coreStopped`.
  io.gcFlushReq := io.syncIn.gcHaltActive && io.syncIn.halted
  io.syncOut.data     := lockDataReg
  io.syncOut.op       := lockOpReg

  // Halted output: combinational from CmpSync/IHLU
  io.halted := io.syncIn.halted

  // ==========================================================================
  // STOP-THE-WORLD VIOLATION COUNTER (IO_GC_MUTATOR, SYS_BASE + 3) — item 157.
  //
  // Counts cycles on which a gcHalt was in force and some core was neither the
  // requester nor halted -- i.e. the world was asked to stop and did not.
  // CmpSync/IHLU compute the condition; see the note in either for why it is
  // in hardware rather than a counter the mutators bump.
  //
  // THE PROTOCOL IS A DIFFERENCE, not an absolute. It free-runs, and GC.java
  // brackets its halt window with two reads; the delta is the number of cycles
  // a mutator ran inside THAT window. That is exactly the shape the dead
  // `mutatorTick` had, so the collector's two read sites do not move -- only
  // what they read.
  //
  // Saturating, so a long soak cannot wrap a real violation back to zero and
  // report a clean run. 32 bits at 50 MHz is 86 seconds of CONTINUOUS
  // violation, which no correct system reaches, so saturation is itself a
  // signal rather than a limitation.
  val gcMutatorCnt = Reg(UInt(32 bits)) init(0)
  when(io.syncIn.haltViolated && gcMutatorCnt =/= U(gcMutatorCnt.maxValue)) {
    gcMutatorCnt := gcMutatorCnt + 1
  }

  // ==========================================================================
  // Read mux (combinational, matching VHDL sc_sys.vhd)
  // ==========================================================================

  io.rdData := 0
  // ==========================================================================
  // Memory-stall performance counters (IO_PERFCNT, SYS_BASE + 12)
  //
  // WHY IN HARDWARE. The DoApp stall profile can be simulated for BRAM, SDR and
  // DDR3, but NOT for DDR2: that controller is Ddr2BlackBox, Altera ALTMEMPHY
  // vendor IP with no simulation model, so the A-E115FB can only be measured on
  // the board. The same counters then validate the simulated numbers on every
  // other board, which is the point -- an unvalidated simulation of a memory
  // system is a guess with error bars nobody has measured.
  //
  // The address was already reserved: Const.IO_PERFCNT has existed for a long
  // time and Startup.java writes -1 to it, but nothing implemented it, so the
  // write was a no-op. That write now means "reset all counters", which is
  // exactly what it was presumably intended to do.
  //
  // PROTOCOL. Write n  -> select counter n (n >= 0), or reset all (n < 0).
  //          Read     -> value of the selected counter.
  // Counters are free-running once reset; software brackets a benchmark with a
  // reset and a read.
  //
  // Categories mirror MemProfile.group in the simulations, so hardware and
  // simulation tables are directly comparable. Keep the two in step.
  val perf = perfCounters generate new Area {
    val N = 11
    val IDX_CYCLES = 0   // every cycle, for normalisation
    val IDX_STALL  = 1   // every cycle memBusy is high

    def catOf(st: UInt): UInt = {
      val c = UInt(4 bits)
      c := 10                                  // "other"
      switch(st) {
        is(0, 1, 2)            { c := 2 }      // idle/direct (READ_WAIT/WRITE_WAIT are NOT busy)
        is(14, 15, 16, 17)     { c := 3 }      // bytecode fill
        is(29, 30, 31)         { c := 4 }      // statics (LAST is the second half of every access)
        is(10, 11)             { c := 5 }      // bounds check
        is(5, 6, 7, 4)         { c := 6 }      // handle deref (incl. HANDLE_CALC, PF_WAIT)
        is(8, 9, 3)            { c := 7 }      // element (incl. IAST_WAIT)
        is(18, 19)             { c := 8 }      // A$ line fill
        is(20, 21, 22, 23, 24) { c := 9 }      // GC copy
      }
      c
    }

    val counters = Vec(Reg(UInt(32 bits)) init(0), N)
    val sel = Reg(UInt(4 bits)) init(0)
    val doReset = False

    // PIPELINE THE DECODE. Combinationally it is
    //   memState -> catOf -> 11-way decoder -> counter enable -> 32-bit adder
    // in one cycle, and that cost the A-E115FB its timing: +0.510 ns without
    // the counters, -0.654 ns with them. Registering the category and the busy
    // flag first splits the path and costs nothing that matters -- the counts
    // are aggregates, so a uniform one-cycle shift is invisible, and only the
    // very first and last cycle of a measurement window can differ (by one).
    val busyD = RegNext(io.memBusy) init(False)
    val catD  = RegNext(catOf(io.memState)) init(0)

    counters(IDX_CYCLES) := counters(IDX_CYCLES) + 1
    when(busyD) {
      counters(IDX_STALL) := counters(IDX_STALL) + 1
      when(catD < N) { counters(catD) := counters(catD) + 1 }
    }
    when(doReset) { counters.foreach(_ := 0) }

    val rdData = counters(sel)
  }

  switch(io.addr) {
    is(0)  { io.rdData := clockCntReg.asBits }          // IO_CNT
    is(1)  { io.rdData := usCntReg.asBits }             // IO_US_CNT
    is(2)  {                                              // IO_INT_SRC
      io.rdData(4 downto 0) := intNr
      io.rdData(31 downto 5) := B(0, 27 bits)
    }
    is(3)  { io.rdData := gcMutatorCnt.asBits }         // IO_GC_MUTATOR (item 157)
    is(8)  {                                              // IO_GC_HALTED (item 158)
      // Has the stop-the-world this core asked for actually taken effect?
      // IO_GC_HALT was write-only: the collector set it and marked, moved and
      // rewrote handles in the next statement, with no way to know. Bit 0 is
      // the acknowledgement.
      io.rdData(0) := io.syncIn.othersHalted
      io.rdData(31 downto 1) := B(0, 31 bits)
    }
    is(4)  { io.rdData := excTypeReg.resized }           // IO_EXCEPTION
    is(5)  {                                              // IO_LOCK
      // VHDL: rd_data(0) <= sync_out.halted; rd_data(1) <= sync_out.status
      // bit 0: halted (CmpSync/IHLU stall status)
      // bit 1: status (IHLU lock table full error; always 0 for CmpSync)
      io.rdData(0) := io.syncIn.halted
      io.rdData(1) := io.syncIn.status
      io.rdData(31 downto 2) := B(0, 30 bits)
    }
    is(6)  { io.rdData := B(cpuId, 32 bits) }           // IO_CPU_ID
    is(7)  { io.rdData := io.syncIn.s_out.asBits.resized } // IO_SIGNAL
    is(11) { io.rdData := B(cpuCnt, 32 bits) }          // IO_CPUCNT
    is(12) { if (perfCounters) io.rdData := perf.rdData.asBits }  // IO_PERFCNT
    is(14) { io.rdData := B(memEndWords, 32 bits) }    // IO_MEM_SIZE: usable memory end (words)
    is(15) { io.rdData := B(fpuCapability, 32 bits) }  // IO_FPU_CAP: bit 0 = HW float present
    // Reg 13's READ direction is free — its write side is IO_GC_HALT.
    is(13) { io.rdData := io.rootData }                // IO_ROOT_DATA
  }

  // ==========================================================================
  // Write handling (matching VHDL sc_sys.vhd)
  // ==========================================================================

  // Default: clear one-cycle pulses
  swReq := 0
  clearAll := False
  // The timer fires once per arming; a write in the same cycle re-arms (below).
  when(timerInt) { timerArmed := False }

  when(io.wr) {
    switch(io.addr) {
      is(0)  { intEna := io.wrData(0) }                 // IO_INT_ENA
      is(1)  { timerReg := io.wrData.asUInt; timerArmed := True }  // IO_TIMER: arm
      is(2)  {                                            // IO_SWINT (yield)
        // The WHOLE number selects a source (status item 188). The VHDL used
        // only log2Up(NUM_INT) bits, so with three sources IO_SWINT 4 raised
        // 0, the scheduler; a number past the sources now raises nothing.
        for (i <- 0 until NUM_INT) {
          when(io.wrData.asUInt === i) {
            swReq(i) := True
          }
        }
      }
      is(3)  { wdReg := io.wrData }                      // IO_WD
      is(4)  {
        excTypeReg := io.wrData(7 downto 0); excPend := True   // IO_EXCEPTION
      }
      is(5)  {                                              // IO_LOCK: acquire
        lockReqReg := True
        lockReqPulseReg := True           // One-cycle pulse for IHLU
        lockDataReg := io.wrData          // Lock identifier (objectref) for IHLU
        lockOpReg := False                // op=lock
      }
      is(6)  {                                              // IO_UNLOCK: release
        lockReqReg := False
        lockReqPulseReg := True           // One-cycle pulse for IHLU
        lockDataReg := io.wrData          // Lock identifier (objectref) for IHLU
        lockOpReg := True                 // op=unlock
      }
      is(7)  { signalReg := io.wrData(0) }                 // IO_SIGNAL: boot sync
      is(8)  { mask := io.wrData(NUM_INT - 1 downto 0) } // IO_INTMASK
      is(9)  { clearAll := True }                         // IO_INTCLEARALL
      is(12) { if (perfCounters) {                        // IO_PERFCNT
        when(io.wrData.msb) { perf.doReset := True }        // negative => reset all
          .otherwise        { perf.sel := io.wrData(3 downto 0).asUInt }
      } }
      is(13) { gcHaltReg := io.wrData(0) }                // IO_GC_HALT
      // Reg 14's WRITE direction is free — its read side is IO_MEM_SIZE.
      is(14) { rootSelReg := io.wrData(21 downto 0) }    // IO_ROOT_SEL
      // Reg 15's WRITE direction is free -- its read side is IO_FPU_CAP.
      is(15) {                                            // IO_INT_HOLD (item 196)
        monHold := io.wrData(0)
        // release releases both -- unless an exception is taken this very cycle
        when(!io.wrData(0) && !io.ackExc) { excHold := False }
      }
    }
  }

  // The hardware overflow, raised LAST so it wins a same-cycle software write
  // to IO_EXCEPTION: the overflow is the more urgent fact, and a software write
  // can be retried.
  when(spOvRise) {
    excTypeReg := B(1, 8 bits)   // EXC_SPOV
    excPend := True
  }

  io.wd := wdReg
  io.rootSel := rootSelReg
}

object Sys {
  /**
   * The microsecond tick's increment and modulus (status item 187): the
   * accumulator adds `inc` each cycle and ticks on reaching `mod`, so it ticks
   * `inc / mod` times per cycle -- exactly 1e6 / clkFreq, reduced by the gcd.
   * 100 MHz gives (1, 100); 91,675,834 Hz gives (500000, 45837917).
   */
  def usTickRatio(clkFreq: HertzNumber): (BigInt, BigInt) = {
    val hz = clkFreq.toBigDecimal.setScale(0, scala.math.BigDecimal.RoundingMode.HALF_UP).toBigInt
    require(hz >= 1000000, s"Sys: a ${clkFreq} clock cannot count microseconds (below 1 MHz)")
    val g = hz.gcd(BigInt(1000000))
    (BigInt(1000000) / g, hz / g)
  }
}
