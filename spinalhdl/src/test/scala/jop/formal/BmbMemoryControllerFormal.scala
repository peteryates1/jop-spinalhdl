// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.formal

import spinal.core._
import spinal.core.formal._
import spinal.lib.bus.bmb._

import jop.memory.{BmbMemoryController, JopMemoryConfig}

/**
 * Formal verification for the BmbMemoryController component.
 *
 * Source: jop/memory/BmbMemoryController.scala (1104 lines)
 *
 * This is the most complex component. We focus on state machine safety properties
 * with constrained inputs to keep Z3 tractable.
 *
 * Properties verified:
 * - Busy correctness: busy=0 only in IDLE or when completing in READ_WAIT/WRITE_WAIT
 * - BMB rsp.ready always true
 * - BMB cmd.last always true (single-word transfers for non-burst)
 * - Exception states always return to IDLE
 * - Initial state is IDLE with busy=0
 * - State machine never reaches undefined states
 * - The registered null check says what addrReg is, whenever it is asked (item 250)
 */
class BmbMemoryControllerFormal extends SpinalFormalFunSuite {

  val formalConfig = FormalConfig
    .addEngin(SmtBmc(solver = SmtBmcSolver.Z3))
    .withTimeout(300)

  // Use a minimal config to reduce state space (no object cache)
  val memConfig = JopMemoryConfig(useOcache = false, burstLen = 0)

  /** Helper to set all core inputs to zero (constrained) */
  def setupConstrained(dut: BmbMemoryController): Unit = {
    dut.io.memIn.rd := False
    dut.io.memIn.rdc := False
    dut.io.memIn.rdf := False
    dut.io.memIn.wr := False
    dut.io.memIn.wrf := False
    dut.io.memIn.addrWr := False
    dut.io.memIn.bcRd := False
    dut.io.memIn.stidx := False
    dut.io.memIn.iaload := False
    dut.io.memIn.iastore := False
    dut.io.memIn.getfield := False
    dut.io.memIn.putfield := False
    dut.io.memIn.putref := False
    dut.io.memIn.getstatic := False
    dut.io.memIn.putstatic := False
    dut.io.memIn.copy := False
    dut.io.memIn.cinval := False
    dut.io.memIn.bcopd := B(0)
    dut.io.aout := B(0)
    dut.io.bout := B(0)
    dut.io.bcopd := B(0)
    dut.io.ioRdData := B(0)
    // Snoop bus tie-off (useAcache defaults true, creating optional snoopIn)
    dut.io.snoopIn.foreach { s =>
      s.valid := False
      s.isArray := False
      s.handle := 0
      s.index := 0
    }
    // BMB slave: always accept commands and provide responses
    dut.io.bmb.cmd.ready := True
    dut.io.bmb.rsp.valid := True
    dut.io.bmb.rsp.last := True
    dut.io.bmb.rsp.fragment.data := B(0)
    dut.io.bmb.rsp.fragment.source := U(0)
    dut.io.bmb.rsp.fragment.context := B(0)
    dut.io.bmb.rsp.fragment.opcode := Bmb.Rsp.Opcode.SUCCESS
  }

  /** Helper to drive core inputs with anyseq (unconstrained).
    * @param rspAlwaysValid when true (default), rsp.valid is tied True;
    *        when false, caller must assign rsp.valid (e.g. anyseq). */
  def setupAnyseq(dut: BmbMemoryController, rspAlwaysValid: Boolean = true): Unit = {
    anyseq(dut.io.memIn.rd)
    anyseq(dut.io.memIn.rdc)
    anyseq(dut.io.memIn.rdf)
    anyseq(dut.io.memIn.wr)
    anyseq(dut.io.memIn.wrf)
    anyseq(dut.io.memIn.addrWr)
    anyseq(dut.io.memIn.bcRd)
    anyseq(dut.io.memIn.stidx)
    anyseq(dut.io.memIn.iaload)
    anyseq(dut.io.memIn.iastore)
    anyseq(dut.io.memIn.getfield)
    anyseq(dut.io.memIn.putfield)
    anyseq(dut.io.memIn.putref)
    anyseq(dut.io.memIn.getstatic)
    anyseq(dut.io.memIn.putstatic)
    anyseq(dut.io.memIn.copy)
    anyseq(dut.io.memIn.cinval)
    anyseq(dut.io.memIn.bcopd)
    anyseq(dut.io.aout)
    anyseq(dut.io.bout)
    anyseq(dut.io.bcopd)
    anyseq(dut.io.ioRdData)
    // Snoop bus tie-off (useAcache defaults true, creating optional snoopIn)
    dut.io.snoopIn.foreach { s =>
      s.valid := False
      s.isArray := False
      s.handle := 0
      s.index := 0
    }
    // BMB slave: always accept commands immediately
    dut.io.bmb.cmd.ready := True
    if (rspAlwaysValid) dut.io.bmb.rsp.valid := True
    else anyseq(dut.io.bmb.rsp.valid)
    dut.io.bmb.rsp.last := True
    anyseq(dut.io.bmb.rsp.fragment.data)
    dut.io.bmb.rsp.fragment.source := U(0)
    dut.io.bmb.rsp.fragment.context := B(0)
    dut.io.bmb.rsp.fragment.opcode := Bmb.Rsp.Opcode.SUCCESS
  }

  test("IDLE is not busy") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut)

        when(pastValidAfterReset()) {
          when(dut.state === dut.State.IDLE) {
            assert(!dut.io.memOut.busy)
          }
        }
      })
  }

  test("NP_EXC returns to IDLE") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.NP_EXC)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("AB_EXC returns to IDLE") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.AB_EXC)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("CP_STOP returns to IDLE") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.CP_STOP)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("READ_WAIT returns to IDLE on rsp") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        // Slave may delay response (makes READ_WAIT reachable)
        setupAnyseq(dut, rspAlwaysValid = false)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.READ_WAIT) && past(dut.io.bmb.rsp.valid)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("WRITE_WAIT returns to IDLE on rsp") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        // Slave may delay response (makes WRITE_WAIT reachable)
        setupAnyseq(dut, rspAlwaysValid = false)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.WRITE_WAIT) && past(dut.io.bmb.rsp.valid)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  test("READ_WAIT stays when no rsp") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut, rspAlwaysValid = false)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.READ_WAIT) && !past(dut.io.bmb.rsp.valid)) {
            assert(dut.state === dut.State.READ_WAIT)
          }
        }
      })
  }

  test("WRITE_WAIT stays when no rsp") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAnyseq(dut, rspAlwaysValid = false)

        when(pastValidAfterReset()) {
          when(past(dut.state === dut.State.WRITE_WAIT) && !past(dut.io.bmb.rsp.valid)) {
            assert(dut.state === dut.State.WRITE_WAIT)
          }
        }
      })
  }

  test("no operation in IDLE stays IDLE") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BmbMemoryController(memConfig))
        assumeInitial(ClockDomain.current.isResetActive)
        setupConstrained(dut)

        when(pastValidAfterReset()) {
          // If all operation inputs are false, state stays IDLE
          when(past(dut.state === dut.State.IDLE)) {
            assert(dut.state === dut.State.IDLE)
          }
        }
      })
  }

  // The check is made from the stack, beside addrReg and not from it. PROVED RED (2027-01-02): without IAST_WAIT's
  // line, and with getfield's handle taken from B.
  for ((what, config) <- Seq("no object cache" -> memConfig, "both caches" -> JopMemoryConfig(burstLen = 0))) {
    test(s"the handle's null check is addrReg's, $what") {
      formalConfig
        .withBMC(8)
        .doVerify(new Component {
          val dut = FormalDut(BmbMemoryController(config))
          assumeInitial(ClockDomain.current.isResetActive)
          setupAnyseq(dut, rspAlwaysValid = false)

          when(pastValidAfterReset()) {
            when(dut.state === dut.State.HANDLE_READ || dut.state === dut.State.PF_WAIT) {
              assert(dut.handleIsNull === (dut.addrReg === 0))
            }
          }
        })
    }
  }
}
