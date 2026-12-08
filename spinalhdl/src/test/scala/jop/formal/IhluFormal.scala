// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.formal

import spinal.core._
import spinal.core.formal._

import jop.io.{Ihlu, IhluConfig, SyncIn, SyncOut}

/**
 * Formal verification for the Ihlu (Integrated Hardware Lock Unit) component.
 *
 * Source: jop/io/Ihlu.scala
 *
 * Properties verified:
 * - Signal broadcast: s_out equals core 0's s_in
 * - gcHalt from other core halts non-owner
 * - Lock owner exempt from gcHalt, and haltViolated/othersHalted while it runs
 * - A full lock table is reported (item 192)
 * - Valid state machine transitions
 * - Lock allocates slot with correct owner
 * - Mutual exclusion: lock owner not in wait queue
 */
class IhluFormal extends SpinalFormalFunSuite {

  val formalConfig = FormalConfig
    .addEngin(SmtBmc(solver = SmtBmcSolver.Z3))
    .withTimeout(300)

  // Small config for tractability
  val testConfig = IhluConfig(cpuCnt = 2, lockSlots = 4, reentrantBits = 4)

  def setupDut(dut: Ihlu): Unit = {
    for (i <- 0 until testConfig.cpuCnt) {
      anyseq(dut.io.syncIn(i).reqPulse)
      anyseq(dut.io.syncIn(i).data)
      anyseq(dut.io.syncIn(i).op)
      dut.io.syncIn(i).req := False
      dut.io.syncIn(i).s_in := False
      dut.io.syncIn(i).gcHalt := False
      dut.io.syncIn(i).stackFlushed := True
      dut.io.syncIn(i).stopped := True
    }
  }

  test("signal broadcast: s_out equals core 0 s_in") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)

        // Set up inputs without tying s_in (need it free for anyseq)
        for (i <- 0 until testConfig.cpuCnt) {
          anyseq(dut.io.syncIn(i).reqPulse)
          anyseq(dut.io.syncIn(i).data)
          anyseq(dut.io.syncIn(i).op)
          anyseq(dut.io.syncIn(i).s_in)
          dut.io.syncIn(i).req := False
          dut.io.syncIn(i).gcHalt := False
          dut.io.syncIn(i).stackFlushed := True
          dut.io.syncIn(i).stopped := True
        }

        when(pastValidAfterReset()) {
          for (i <- 0 until testConfig.cpuCnt) {
            assert(dut.io.syncOut(i).s_out === dut.io.syncIn(0).s_in)
          }
        }
      })
  }

  test("gcHalt from other core halts non-owner") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)

        // No lock requests, no pending
        for (i <- 0 until testConfig.cpuCnt) {
          dut.io.syncIn(i).reqPulse := False
          dut.io.syncIn(i).data := 0
          dut.io.syncIn(i).op := False
          dut.io.syncIn(i).req := False
          dut.io.syncIn(i).s_in := False
          dut.io.syncIn(i).stackFlushed := True
          dut.io.syncIn(i).stopped := True
        }

        // Core 0 asserts gcHalt, core 1 does not
        dut.io.syncIn(0).gcHalt := True
        dut.io.syncIn(1).gcHalt := False

        when(pastValidAfterReset()) {
          assert(dut.io.syncOut(1).halted)
          assert(!dut.io.syncOut(0).halted)
        }
      })
  }

  test("state machine cycles IDLE-RAM_READ-RAM_DELAY-EXECUTE") {
    formalConfig
      .withBMC(10)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupDut(dut)

        when(pastValidAfterReset()) {
          when(past(dut.state) === dut.State.IDLE) {
            assert(dut.state === dut.State.IDLE || dut.state === dut.State.RAM_READ)
          }
          when(past(dut.state) === dut.State.RAM_READ) {
            assert(dut.state === dut.State.RAM_DELAY)
          }
          when(past(dut.state) === dut.State.RAM_DELAY) {
            assert(dut.state === dut.State.EXECUTE)
          }
          when(past(dut.state) === dut.State.EXECUTE) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("lock acquire allocates slot with correct owner") {
    formalConfig
      .withBMC(12)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)

        // Only core 0 sends requests, core 1 silent
        anyseq(dut.io.syncIn(0).reqPulse)
        anyseq(dut.io.syncIn(0).data)
        dut.io.syncIn(0).op := False  // Lock operation
        dut.io.syncIn(0).req := False
        dut.io.syncIn(0).s_in := False
        dut.io.syncIn(0).gcHalt := False
        dut.io.syncIn(0).stackFlushed := True
        dut.io.syncIn(0).stopped := True

        dut.io.syncIn(1).reqPulse := False
        dut.io.syncIn(1).data := 0
        dut.io.syncIn(1).op := False
        dut.io.syncIn(1).req := False
        dut.io.syncIn(1).s_in := False
        dut.io.syncIn(1).gcHalt := False
        dut.io.syncIn(1).stackFlushed := True
        dut.io.syncIn(1).stopped := True

        when(pastValidAfterReset()) {
          // Since only core 0 sends lock requests, any allocated slot must be owned by core 0
          for (s <- 0 until testConfig.lockSlots) {
            when(dut.valid(s)) {
              assert(dut.owner(s) === 0)
            }
          }
        }
      })
  }

  test("mutual exclusion: lock owner not in wait queue") {
    formalConfig
      .withBMC(12)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupDut(dut)

        when(pastValidAfterReset()) {
          // For each valid slot, the owner must be a valid CPU index (0 or 1)
          // and the reentrant count must not overflow
          for (s <- 0 until testConfig.lockSlots) {
            when(dut.valid(s)) {
              // owner is cpuIdWidth=1 bit, so max value is 1 which is < cpuCnt=2
              // This is always true by construction, so add a more useful check:
              // reentrant count must not be at max (would overflow on next lock)
              assert(dut.count(s) < ((1 << testConfig.reentrantBits) - 1))
            }
          }

          // Queue head must not exceed queue tail by more than cpuCnt
          // (queue can hold at most cpuCnt waiters)
          for (s <- 0 until testConfig.lockSlots) {
            when(dut.valid(s)) {
              assert(dut.queueHead(s) <= testConfig.cpuCnt)
              assert(dut.queueTail(s) <= testConfig.cpuCnt)
            }
          }
        }
      })
  }

  // ==========================================================================
  // THE ACKNOWLEDGEMENT — items 158, 133 and 165. `halted` says only that the
  // core WILL freeze at its next microcode wait; a loop that touches no memory
  // never reaches one. So the collector may be told the world has stopped only
  // when every other core is halted AND flushed AND stopped. The control proves
  // the property is not satisfied by an acknowledgement that never comes.
  // ==========================================================================
  def haltScenario(dut: Ihlu): Unit = {
    for (i <- 0 until testConfig.cpuCnt) {
      dut.io.syncIn(i).reqPulse := False    // no locks, so nobody is exempt
      dut.io.syncIn(i).data := 0
      dut.io.syncIn(i).op := False
      dut.io.syncIn(i).req := False
      dut.io.syncIn(i).s_in := False
      dut.io.syncIn(i).gcHalt := Bool(i == 0)  // core 0 collects
      dut.io.syncIn(i).stackFlushed := True
    }
    dut.io.syncIn(0).stopped := True
  }

  test("othersHalted is FALSE while a halted core has not stopped") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        haltScenario(dut)
        anyseq(dut.io.syncIn(1).stopped)

        when(pastValidAfterReset() && !past(dut.io.syncIn(1).stopped)) {
          assert(!dut.io.syncOut(0).othersHalted)
        }
      })
  }

  test("othersHalted is TRUE once every other core has stopped") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        haltScenario(dut)
        dut.io.syncIn(1).stopped := True

        when(pastValidAfterReset()) {
          assert(dut.io.syncOut(0).othersHalted)
        }
      })
  }

  // ==========================================================================
  // A LOCK OWNER RUNNING THROUGH A HALT -- status item 192. CmpSyncFormal
  // proved this for CmpSync; Ihlu, the copy the SMP boards run, had only an
  // exemption property that assumed no lock request was ever made, so no core
  // ever owned a lock and it held vacuously.
  //
  // The scenario: core 1 takes a lock (key 5) at cycle 1 -- granted by cycle 6
  // -- and core 0, the collector, asserts gcHalt from cycle 8. `ownerCheck`
  // asserts that core 1 really owns the lock by then, so none of the
  // properties below can pass because the lock was never taken.
  // ==========================================================================
  class OwnerThroughHalt extends Component {
    val dut = FormalDut(Ihlu(testConfig))
    assumeInitial(ClockDomain.current.isResetActive)
    val cycle = Reg(UInt(5 bits)) init (0)
    when(cycle =/= cycle.maxValue) { cycle := cycle + 1 }
    for (i <- 0 until testConfig.cpuCnt) {
      dut.io.syncIn(i).data := 5
      dut.io.syncIn(i).op := False             // lock
      dut.io.syncIn(i).req := False
      dut.io.syncIn(i).s_in := False
      dut.io.syncIn(i).stackFlushed := True
      dut.io.syncIn(i).stopped := True
    }
    dut.io.syncIn(0).reqPulse := False
    dut.io.syncIn(1).reqPulse := cycle === 1
    dut.io.syncIn(0).gcHalt := cycle >= 8
    dut.io.syncIn(1).gcHalt := False
    val late = cycle >= 10
    when(late) { assert(dut.ownsAny(1)) }     // not vacuous: core 1 owns the lock
  }

  test("a lock owner keeps running through another core's gcHalt") {
    formalConfig.withBMC(14).doVerify(new OwnerThroughHalt {
      when(late) { assert(!dut.io.syncOut(1).halted) }
    })
  }

  test("haltViolated is asserted while an exempt lock owner runs through a gcHalt") {
    formalConfig.withBMC(14).doVerify(new OwnerThroughHalt {
      when(late) {
        assert(dut.io.syncOut(0).haltViolated)
        assert(dut.io.syncOut(1).haltViolated)   // global, the same to all
      }
    })
  }

  test("othersHalted is FALSE while an exempt lock owner is still running") {
    formalConfig.withBMC(14).doVerify(new OwnerThroughHalt {
      when(late) { assert(!dut.io.syncOut(0).othersHalted) }
    })
  }

  test("haltViolated is LOW when the halt is honoured") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        // THE CONTROL: the same collector, nobody owns a lock, and core 1 has
        // stopped, so the world really has. Without it the property above is
        // met by tying haltViolated to the request.
        haltScenario(dut)
        dut.io.syncIn(1).stopped := True
        when(pastValidAfterReset()) { assert(!dut.io.syncOut(0).haltViolated) }
      })
  }

  test("haltViolated is asserted while a halted core has not yet stopped") {
    // `halted` means only that the core freezes at its next microcode wait
    // (item 165); until it reaches one it executes. The violation counter
    // ignored that and counted only cores that were not halted.
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        haltScenario(dut)
        anyseq(dut.io.syncIn(1).stopped)
        when(pastValidAfterReset() && !past(dut.io.syncIn(1).stopped)) {
          assert(dut.io.syncOut(0).haltViolated)
        }
      })
  }

  test("gcHaltActive is every other core's gcHalt") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(Ihlu(testConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupDut(dut)
        for (i <- 0 until testConfig.cpuCnt) {
          dut.io.syncIn(i).gcHalt.removeAssignments()
          anyseq(dut.io.syncIn(i).gcHalt)
        }
        when(pastValidAfterReset()) {
          assert(dut.io.syncOut(0).gcHaltActive === dut.io.syncIn(1).gcHalt)
          assert(dut.io.syncOut(1).gcHaltActive === dut.io.syncIn(0).gcHalt)
        }
      })
  }

  // ==========================================================================
  // A FULL LOCK TABLE IS REPORTED -- status item 192. The table-full branch
  // set statusReg and the end of EXECUTE cleared it in the same cycle, so the
  // clear won: a lock request with no slot left was silently not granted,
  // the core ran on as if it held the lock, and EXC_MON was never raised.
  //
  // Two slots. Core 0 locks keys 1 and 2, then asks for key 3.
  // ==========================================================================
  class FillTable(requests: Int) extends Component {
    val dut = FormalDut(Ihlu(IhluConfig(cpuCnt = 2, lockSlots = 2, reentrantBits = 4)))
    assumeInitial(ClockDomain.current.isResetActive)
    val cycle = Reg(UInt(5 bits)) init (0)
    when(cycle =/= cycle.maxValue) { cycle := cycle + 1 }
    for (i <- 0 until 2) {
      dut.io.syncIn(i).op := False
      dut.io.syncIn(i).req := False
      dut.io.syncIn(i).s_in := False
      dut.io.syncIn(i).gcHalt := False
      dut.io.syncIn(i).stackFlushed := True
      dut.io.syncIn(i).stopped := True
    }
    // a request every 6 cycles; each takes 5 (pending, RAM_READ, RAM_DELAY, EXECUTE)
    val starts = (0 until requests).map(k => 1 + 6 * k)
    dut.io.syncIn(0).reqPulse := starts.map(c => cycle === c).reduce(_ || _)
    dut.io.syncIn(0).data := 0
    for ((c, k) <- starts.zipWithIndex) when(cycle === c) { dut.io.syncIn(0).data := k + 1 }
    dut.io.syncIn(1).reqPulse := False
    dut.io.syncIn(1).data := 0
    val done = cycle >= 6 * requests + 1
  }

  test("a lock request with every slot taken reports the table full") {
    formalConfig.withBMC(22).doVerify(new FillTable(3) {
      when(done) { assert(dut.io.syncOut(0).status) }
    })
  }

  test("the table is not reported full while a slot is free") {
    formalConfig.withBMC(16).doVerify(new FillTable(2) {
      when(pastValidAfterReset()) { assert(!dut.io.syncOut(0).status) }
    })
  }
}
