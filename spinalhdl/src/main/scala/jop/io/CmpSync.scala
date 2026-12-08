// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * Sync input from a core to CmpSync/IHLU (lock request).
 *
 * For CmpSync: only req, s_in, gcHalt are used. data, op, reqPulse are ignored.
 * For IHLU: reqPulse is a one-cycle pulse triggering lock/unlock, data is the
 *           lock identifier (object handle), and op selects lock (False) vs
 *           unlock (True). req is unused by IHLU.
 */
case class SyncIn() extends Bundle {
  val req      = Bool()    // Lock request held high (CmpSync only)
  val reqPulse = Bool()    // Lock request one-cycle pulse (IHLU only)
  val s_in     = Bool()    // Boot synchronization signal
  val gcHalt   = Bool()    // GC halt request (halts all OTHER cores)
  val data     = Bits(32 bits)  // Lock identifier (IHLU only: object handle address)
  val op       = Bool()         // Lock operation (IHLU only: False=lock, True=unlock)
  /** This core's stack cache holds nothing main memory does not, so the
    * collector can read its stack with ordinary loads. ANDed into othersHalted,
    * so "the world has stopped" means stopped AND readable. Status item 133. */
  val stackFlushed = Bool()
  /** This core is STOPPED: held on a microcode wait with nothing in flight.
    * `halted` alone only means it will stop at its next wait, and code that
    * touches no memory never reaches one; ANDed into othersHalted, so the
    * collector never scans a core that is still executing. Status item 165. */
  val stopped = Bool()
}

/**
 * Sync output from CmpSync/IHLU to a core (lock status).
 *
 * For CmpSync: only halted and s_out are used. status is always False.
 * For IHLU: status indicates lock table full error (read via IO_LOCK).
 */
case class SyncOut() extends Bundle {
  val halted = Bool()  // Core is halted (waiting for lock or GC halt)
  val s_out  = Bool()  // Boot synchronization broadcast
  val status = Bool()  // Lock table full error (IHLU only)
  // A stop-the-world is in force and some core is neither the requester nor
  // halted -- i.e. the halt is not being honoured (status item 157). GLOBAL:
  // the same value is broadcast to every core, because only the collector
  // reads it and it is asking about the cluster, not about itself.
  val haltViolated = Bool()
  /**
   * Every OTHER core is halted — i.e. the world really has stopped, from this
   * core's point of view (status item 158). PER CORE, unlike haltViolated: the
   * collector is asking "is everyone but me stopped?", and the answer differs
   * per asker.
   *
   * IO_GC_HALT has always been a request with no acknowledgement: the collector
   * sets it and marks, moves and rewrites handles in the next statement, never
   * learning whether anyone stopped. This is the missing acknowledgement.
   */
  val othersHalted = Bool()
  /** A stop-the-world is in force and this core is not the one that asked for
    * it — so it should flush its stack cache, making its stack readable from
    * main memory by the collector (status item 133). Distinct from `halted`,
    * which is also true for an ordinary lock wait; flushing on those would cost
    * a DMA per contention. */
  val gcHaltActive = Bool()
}

object SyncOut {
  /**
   * Tie a core's `syncIn` off for a harness with no lock manager.
   *
   * WHY THIS EXISTS. Every single-core sim drives these fields one by one, and
   * there are nineteen of them. Adding `haltViolated` (status item 157) broke
   * all nineteen with `NO DRIVER`, and `sbt compile` CANNOT SEE IT -- SpinalHDL
   * only checks drivers during elaboration, so the failure appears in the sim
   * jobs and nowhere earlier. Adding a field to SyncOut should not be a
   * nineteen-file change discovered in CI.
   *
   * Use this rather than assigning the fields individually; then the next field
   * is one edit here.
   */
  def tieOff(s: SyncOut): Unit = {
    s.halted       := False
    s.s_out        := False
    s.status       := False
    s.haltViolated := False
    s.othersHalted := True    // nobody else exists to be running
    s.gcHaltActive := False   // single core: nothing to flush for
  }
}

/**
 * Global lock synchronization for CMP (Chip Multi-Processor).
 *
 * Direct translation of VHDL cmpsync.vhd by Christof Pitter.
 * Provides mutual exclusion: when any core holds the lock, all other
 * cores are halted. Uses round-robin fairness for lock arbitration.
 *
 * Protocol:
 *   - Core sets req=1 to request lock (via Sys IO_LOCK write)
 *   - CmpSync grants to one core (halted=0), halts all others (halted=1)
 *   - Owner clears req=0 to release (via Sys IO_UNLOCK write)
 *   - Next requester gets lock immediately (no idle gap)
 *
 * @param cpuCnt Number of CPU cores
 */
case class CmpSync(cpuCnt: Int) extends Component {
  require(cpuCnt >= 2, "CmpSync requires at least 2 cores")

  val io = new Bundle {
    val syncIn  = in Vec(SyncIn(), cpuCnt)
    val syncOut = out Vec(SyncOut(), cpuCnt)
  }

  object State extends SpinalEnum {
    val IDLE, LOCKED = newElement()
  }

  val state    = Reg(State()) init(State.IDLE)
  val lockedId = Reg(UInt(log2Up(cpuCnt) bits)) init(0)
  val rrIndex  = Reg(UInt(log2Up(cpuCnt) bits)) init(cpuCnt - 1)

  // Combinational next-state logic
  val nextState    = State()
  val nextLockedId = UInt(log2Up(cpuCnt) bits)
  val nextRrIndex  = UInt(log2Up(cpuCnt) bits)

  nextState    := state
  nextLockedId := lockedId
  nextRrIndex  := rrIndex

  /**
   * Round-robin arbiter: find requesting core with priority.
   *
   * VHDL uses two downto loops: first checks i <= rr_index, then i > rr_index.
   * The last assignment wins (in both VHDL and SpinalHDL when blocks).
   * In a downto loop, last match = smallest index.
   * Second loop overrides first, so priority is:
   *   1. Smallest i > rrIndex (if any)
   *   2. Smallest i <= rrIndex (otherwise)
   * This implements fair round-robin rotation.
   */
  def arbitrate(): Unit = {
    // First pass: i <= rrIndex (lower priority, will be overridden)
    for (i <- cpuCnt - 1 to 0 by -1) {
      when(U(i, log2Up(cpuCnt) bits) <= rrIndex && io.syncIn(i).req) {
        nextState    := State.LOCKED
        nextLockedId := U(i, log2Up(cpuCnt) bits)
        nextRrIndex  := U(i, log2Up(cpuCnt) bits)
      }
    }
    // Second pass: i > rrIndex (higher priority, overrides first pass)
    for (i <- cpuCnt - 1 to 0 by -1) {
      when(U(i, log2Up(cpuCnt) bits) > rrIndex && io.syncIn(i).req) {
        nextState    := State.LOCKED
        nextLockedId := U(i, log2Up(cpuCnt) bits)
        nextRrIndex  := U(i, log2Up(cpuCnt) bits)
      }
    }
  }

  switch(state) {
    is(State.IDLE) {
      nextLockedId := cpuCnt - 1  // No valid owner
      arbitrate()
    }
    is(State.LOCKED) {
      // Owner releases lock (req='0')
      when(!io.syncIn(lockedId).req) {
        nextState    := State.IDLE
        nextLockedId := cpuCnt - 1
        // Immediately check for new requesters (no idle gap)
        arbitrate()
      }
    }
  }

  // Register update
  state    := nextState
  lockedId := nextLockedId
  rrIndex  := nextRrIndex

  // Combinational output (based on next_state, matching VHDL)
  for (i <- 0 until cpuCnt) {
    // Boot synchronization: broadcast core 0's s_in to all
    io.syncOut(i).s_out := io.syncIn(0).s_in

    // Status: CmpSync never has table-full errors (always False)
    io.syncOut(i).status := False

    // GC halt: if any OTHER core has gcHalt set, this core is halted
    val gcHaltFromOthers = (0 until cpuCnt).filter(_ != i)
      .map(j => io.syncIn(j).gcHalt).reduce(_ || _)

    // Halted output: lock AND/OR gcHalt from another core.
    // Lock owner is NEVER halted — must complete critical section to avoid deadlock
    // (e.g., GC core sets gcHalt while another core holds the lock; owner must release first).
    io.syncOut(i).halted := gcHaltFromOthers
    when(nextState === State.LOCKED) {
      when(U(i, log2Up(cpuCnt) bits) === nextLockedId) {
        io.syncOut(i).halted := False  // Owner: exempt from everything (including gcHalt)
      } otherwise {
        io.syncOut(i).halted := True   // Non-owner: always halted while lock held
      }
    }
  }

  // ==========================================================================
  // IS THE STOP-THE-WORLD ACTUALLY STOPPING ANYONE? — status item 157.
  //
  // The exemption directly above is deliberate and correct: an owner must
  // finish its critical section or the cluster deadlocks. What was missing was
  // any way to observe that it happened. GC.java brackets its halt window with
  // reads of `mutatorTick` and calls the difference `haltDeltaMax`, commented
  // "Largest mutator advance seen across a stop-the-world. Must stay 0" -- but
  // nothing in the tree ever assigns mutatorTick, so the difference is always
  // 0 and SmpGcTest has printed `haltLeak 0` on every round of every SMP GC
  // soak, including the 1/4/8/12-core validation runs. A published constant
  // reads as evidence.
  //
  // It cannot be fixed cheaply in software: a counter bumped often enough to
  // mean anything is a contended shared-memory write on the allocation path.
  // Here it is free -- this component already computes every core's `halted`.
  //
  // GLOBAL, not per core. The question is about the cluster ("is anyone
  // running?"), and only the collector reads it, so the same value goes to
  // every core rather than each getting its own view.
  val anyGcHalt = (0 until cpuCnt).map(io.syncIn(_).gcHalt).reduce(_ || _)
  // Per core: a halt is in force and this core is not the requester.
  for (i <- 0 until cpuCnt) {
    io.syncOut(i).gcHaltActive := (0 until cpuCnt).filter(_ != i)
      .map(io.syncIn(_).gcHalt).reduce(_ || _)
  }
  // A core is running-when-it-should-not-be if it is neither the core that
  // asked for the halt nor halted AND stopped. The requester is excluded
  // because the collector is legitimately running -- it is the one doing the
  // collecting. A halted core runs on until it reaches a microcode wait and
  // reports `stopped` (item 165); counting only `halted` missed that stretch
  // (status item 192).
  val someoneRunning = (0 until cpuCnt)
    .map(j => !io.syncIn(j).gcHalt && !(io.syncOut(j).halted && io.syncIn(j).stopped)).reduce(_ || _)
  // REGISTERED BEFORE BROADCAST. Combinationally this is
  //   nextState -> halted(j) for every core -> OR reduce -> haltViolated ->
  //   every core's Sys -> 32-bit counter enable
  // which is a cluster-wide fanout ending at cpuCnt adders, and it cost the
  // 8-core build its timing: +0.346 ns without it, -0.790 ns with it.
  // Registering splits the path and costs nothing that matters -- this is a
  // CYCLE COUNT read as a difference across a window thousands of cycles long,
  // so a uniform one-cycle shift is invisible and only the first and last cycle
  // of a window can differ, by one. The same argument the IO_PERFCNT counters
  // already make for registering their category decode.
  val violated = RegNext(anyGcHalt && someoneRunning) init (False)
  for (i <- 0 until cpuCnt) io.syncOut(i).haltViolated := violated
  // THE ACKNOWLEDGEMENT — status item 158. Per core, unlike haltViolated: the
  // collector asks "is everyone BUT ME stopped?", and the answer differs per
  // asker. Registered for the same reason `violated` is; one cycle of latency
  // only makes the collector wait a cycle longer, and it is spinning anyway.
  for (i <- 0 until cpuCnt) {
    // STOPPED **AND READABLE** — status item 133 composed onto item 158.
    //
    // A halted core's stack cache may still hold dirty banks that main memory
    // does not have, and the collector cannot read them: the cross-core root
    // port answers only from scratch. So "the world has stopped" is not enough;
    // it must also be readable. ANDing stackFlushed here means the collector's
    // existing spin on IO_GC_HALTED covers the flush for free -- no second
    // handshake, no new wait in GC.java.
    //
    // AND STOPPED -- status item 165. `halted` only means the core will freeze
    // at its next microcode wait, and until it reaches one it is executing:
    // a loop that touches no memory never reached one at all. `stopped` is that
    // wait reached with nothing in flight, which a halted core cannot leave, so
    // once this goes true it stays true until the halt is released.
    io.syncOut(i).othersHalted := RegNext(
      (0 until cpuCnt).filter(_ != i)
        .map(j => io.syncOut(j).halted && io.syncIn(j).stackFlushed && io.syncIn(j).stopped)
        .fold(True)(_ && _)
    ) init (False)
  }
}
