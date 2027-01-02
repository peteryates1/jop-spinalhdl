// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.formal

import spinal.core._
import spinal.core.formal._

import jop.pipeline.{BytecodeFetchStage, BytecodeFetchConfig, JumpTableInitData}

/**
 * Formal verification for the BytecodeFetchStage component.
 *
 * Source: jop/pipeline/BytecodeFetchStage.scala
 *
 * Note: This component contains a 256-entry JumpTable ROM and 2KB JBC RAM,
 * making deep BMC expensive. We use shallow depths and constrained inputs.
 *
 * Properties verified:
 * - No double-ack (ack_irq && ack_exc never both true)
 * - Exception ack requires jfetch
 * - Interrupt ack requires jfetch and ena
 * - IRQ latching regardless of ena
 */
class BytecodeFetchStageFormal extends SpinalFormalFunSuite {

  // 900, not 300. The stall property below takes 2m47s locally and CI's runner
  // is roughly twice as slow, so at 300 it failed as a TIMEOUT ("SymbiYosys
  // failure" after 5m02s, having reached BMC step 5) on some pushes and passed
  // on others — including on commits that touched no RTL at all. That is runner
  // variance against a wall, not a regression, and chasing it as one wasted a
  // CI cycle. The headroom is deliberate: a formal timeout should mean "this
  // property has become intractable", not "the runner was busy".
  val formalConfig = FormalConfig
    .addEngin(SmtBmc(solver = SmtBmcSolver.Z3))
    .withTimeout(2400)   // "stall freezes" takes nine minutes, and was cut off at 15 on a busy computer

  /** Helper to drive all inputs with anyseq */
  def setupAllInputs(dut: BytecodeFetchStage): Unit = {
    anyseq(dut.io.jpc_wr)
    anyseq(dut.io.din)
    anyseq(dut.io.jfetch)
    anyseq(dut.io.jopdfetch)
    anyseq(dut.io.jbr)
    anyseq(dut.io.zf)
    anyseq(dut.io.nf)
    anyseq(dut.io.eq)
    anyseq(dut.io.lt)
    anyseq(dut.io.jbcWrAddr)
    anyseq(dut.io.jbcWrData)
    anyseq(dut.io.jbcWrEn)
    anyseq(dut.io.stall)
    anyseq(dut.io.irq)
    anyseq(dut.io.exc)
    anyseq(dut.io.ena)
    anyseq(dut.io.irqPending)
    anyseq(dut.io.gcStop)
    if (dut.config.debug) {
      anyseq(dut.io.dbgStop)
      anyseq(dut.io.dbgFirst)
    }
  }

  /**
   * THE FREEZE INVARIANT. While `stall` is asserted nothing about the bytecode
   * stream may move: not the Java PC, not the latched bytecode, and not the
   * dispatch address derived from the RAM read.
   *
   * This is the property whose absence cost three cascading bugs. `jfetch` and
   * `jopdfetch` come from the microcode IR, and IR is HELD during a memory-wait
   * freeze, so they stay asserted for the whole stall — anything keyed off them
   * as a per-cycle event fires repeatedly. Two separate fixes each froze SOME of
   * the three and desynchronised the rest:
   *
   *   nothing frozen  -> a bytecode is CONSUMED EVERY CYCLE of the stall
   *   jpc+jinstr only -> jbcAddr prefetches on, jpaddr slides to the NEXT byte's
   *                      handler, and on release the pending instruction is
   *                      skipped while its operand executes as an opcode
   *
   * Neither showed up in JopJvmTestsBramSim, JopJvmTestsMcFallbackSim or
   * JopDcuCacheSim — all three passed with the pipeline skipping a dispatch.
   * A whole-system suite cannot see this: it needs a memory stall to land on an
   * instruction with jfetch set AND something downstream to notice. `stall` is
   * driven by anyseq here, so this covers every jfetch/jopdfetch/jmp
   * combination, which is precisely the space the bug lived in.
   *
   * Note every EXISTING unit test in BytecodeFetchStageTest sets stall = false,
   * so before this the stall path had no behavioural coverage at all.
   */
  test("stall freezes jpc, jinstr and the dispatch address") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)

        // A bytecode-cache FILL legitimately rewrites the RAM under the read,
        // which moves jbcData and hence jpaddr. That is a method being replaced,
        // not the stream advancing, so exclude it rather than weaken the
        // property: with a fill in flight the core is being redirected anyway.
        assume(!dut.io.jbcWrEn)
        // Pinning jbcWrAddr/jbcWrData as well was tried, on the reasoning that
        // with writes disabled they cannot reach anything and so are 19 free
        // bits the BMC need not carry. It made the property SLOWER, 2m47s ->
        // 3m42s: the extra assumes change the solver's search and, here, for the
        // worse. Not re-adding it — the timeout is the real fix.
        // An exception or interrupt arriving during the stall legitimately
        // REDIRECTS the dispatch: JumpTable muxes jpaddr to sysExcAddr/sysIntAddr
        // ahead of the decoded bytecode. That is the trap being taken, not the
        // stream advancing, so exclude it too. Both are latched (excPend/intPend
        // are registers), hence excluding the inputs from reset suffices.
        assume(!dut.io.exc)
        assume(!dut.io.irq)
        // A GC stop (item 165) redirects the dispatch the same way, and it is a
        // LEVEL from another core's halt, so it can rise mid-stall. Excluded
        // like the traps; its own property below.
        assume(!dut.io.gcStop)

        // jpaddr needs ONE cycle to settle, and the formal engine found it.
        // Entering a stall from a jfetch cycle, jbcAddr moves from jpc+1 back to
        // jpc; the JBC RAM is synchronous, so jpaddr reflects that a cycle later.
        // That settling is CORRECT — on the release cycle jpaddr is the pending
        // byte's handler either way — but it is a change, so the invariant is
        // "held for two cycles => stable", not "held => stable".
        val stallD  = RegNext(dut.io.stall) init (False)
        val stallD2 = RegNext(stallD) init (False)

        // EXCEPT A JPC WRITE (item 160). `stjpc`'s write is the registered
        // effect of the PREVIOUS instruction and lands in its own cycle even if
        // the next instruction froze the pipeline in that cycle -- gated by the
        // freeze it was dropped, then re-applied with the wrong A. It is a
        // REDIRECT, like a fill or a trap, not the stream advancing: jpc takes
        // exactly the written value, and the read and jpaddr re-settle on it.
        // That is invisible to the pipeline because the instruction waiting in
        // decode after a `stjpc` is never a dispatch or an operand fetch --
        // pinned over every assembled ROM by StjpcFollowerTest.
        val wroteThisStall = Reg(Bool()) init (False)
        when(!dut.io.stall) { wroteThisStall := False }
        when(dut.io.stall && dut.io.jpc_wr) { wroteThisStall := True }

        when(pastValidAfterReset() && past(dut.io.stall)) {
          when(past(dut.io.jpc_wr)) {
            assert(dut.io.jpc_out === past(dut.io.din(dut.io.jpc_out.getWidth - 1 downto 0).asUInt))
          }.otherwise {
            assert(stable(dut.io.jpc_out))
          }
          assert(stable(dut.io.jinstr_out))
        }
        when(pastValidAfterReset() && stallD && stallD2 && !wroteThisStall && !past(wroteThisStall)) {
          // FetchStage does `pcMux := io.jpaddr` when jfetch, so a jpaddr that
          // slides during the stall sends the microcode to the WRONG handler on
          // release — the pending instruction is skipped and its operand byte
          // executes as an opcode. That was the 4ba87fc failure exactly.
          assert(stable(dut.io.jpaddr))
        }
      })
  }

  // THE BRANCH TARGET IS FROZEN TOO -- status item 193. `jbr` is held by the
  // freeze like jfetch, so a freeze that begins on the branch cycle takes the
  // branch on release, from `jmp_addr`. Recomputed while frozen (the RAM then
  // reads the byte at jpc, not the operand) it sent a halted core 11,549 bytes
  // past its goto. `jmp_addr` has no port, so it is pulled up to assert on.
  // DEPTH 8, not 4: at 4 it passed WITHOUT the fix (seen 2026-12-04) -- the
  // RAM byte under the read must first be made to differ, which takes a write
  // through jbcWrEn and the read latency. Red at 8 without the hold.
  //
  // ON A 256-BYTE RAM (jpcWidth 8, the least `branchOffset` allows), not the
  // default 2 KB: at 2 KB depth 8 took 14m01s on CI against the 900 s wall and
  // timed out on the next run (2026-12-06). The hold does not depend on the
  // RAM's size; the solver's work does.
  test("stall holds the branch target") {
    formalConfig
      .withBMC(8)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage(BytecodeFetchConfig(jpcWidth = 8)))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)
        val jmpAddr = dut.jmp_addr.pull()
        when(pastValidAfterReset() && past(dut.io.stall)) {
          assert(stable(jmpAddr))
        }
      })
  }

  test("no double acknowledge") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)

        when(pastValidAfterReset()) {
          assert(!(dut.io.ack_irq && dut.io.ack_exc))
        }
      })
  }

  test("exception acknowledge requires jfetch") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)

        when(pastValidAfterReset()) {
          when(dut.io.ack_exc) {
            assert(dut.io.jfetch)
          }
        }
      })
  }

  test("interrupt acknowledge requires jfetch and ena") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)

        when(pastValidAfterReset()) {
          when(dut.io.ack_irq) {
            assert(dut.io.jfetch)
            assert(dut.io.ena)
          }
        }
      })
  }

  test("interrupt latched even when disabled") {
    formalConfig
      .withBMC(6)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)

        // Constrain unused inputs to reduce state space
        dut.io.jpc_wr := False
        dut.io.din := B(0, 32 bits)
        dut.io.jopdfetch := False
        dut.io.jbr := False
        dut.io.zf := False
        dut.io.nf := False
        dut.io.eq := False
        dut.io.lt := False
        dut.io.jbcWrAddr := U(0)
        dut.io.jbcWrData := B(0)
        dut.io.jbcWrEn := False
        dut.io.stall := False
        dut.io.gcStop := False

        // Scenario: IRQ arrives while ena=0, then ena goes high with jfetch
        dut.io.ena := False
        dut.io.exc := False
        dut.io.jfetch := False
        dut.io.irq := False
        dut.io.irqPending := True   // the request is still pending when taken

        val cycle = Reg(UInt(4 bits)) init (0)
        when(cycle < 7) { cycle := cycle + 1 }

        // Cycle 1: send IRQ while disabled
        when(cycle === 1) { dut.io.irq := True }

        // Cycle 4: enable interrupts and jfetch
        when(cycle === 4) {
          dut.io.ena := True
          dut.io.jfetch := True
        }

        // By cycle 4, the latched interrupt should fire ack_irq
        when(cycle === 4) {
          assert(dut.io.ack_irq)
        }
      })
  }

  /**
   * THE GC STOP (item 165). While another core's GC halt holds this one, every
   * dispatch goes to `sys_gcstop`, which waits until the release and then ends
   * in `nxt` -- so the bytecode it stood in for must still be at jpc. And an
   * interrupt must not be acknowledged on a dispatch the stop took: its handler
   * address was never selected, so the acknowledgement would lose it.
   */
  test("a GC stop dispatches sys_gcstop, leaves jpc on the bytecode, takes no interrupt") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)
        // An exception outranks the stop (JumpTable). excPend is a register set
        // only by `exc`, so excluding the input from reset keeps it clear.
        assume(!dut.io.exc)
        // A taken branch or a jpc write REDIRECTS jpc whatever the dispatch.
        assume(!dut.io.jbr)
        assume(!dut.io.jpc_wr)

        when(pastValidAfterReset()) {
          when(dut.io.gcStop) {
            assert(dut.io.jpaddr === U(JumpTableInitData.simulation.sysGcStopAddr, dut.io.jpaddr.getWidth bits))
            assert(!dut.io.ack_irq)
          }
          when(past(dut.io.gcStop && dut.io.jfetch && !dut.io.stall)) {
            assert(stable(dut.io.jpc_out))
          }
        }
      })
  }

  /**
   * NO INTERRUPT IS TAKEN WITH NOTHING PENDING -- status item 188. The pending
   * latch holds Sys's `irq` pulse until a fetch with interrupts enabled; if the
   * request is cleared in between (IO_INTCLEARALL, a mask write), the latch
   * used to fire anyway: sys_int with nothing pending, Sys acknowledging
   * nothing, intNr reading 0, the scheduler running uninvited.
   */
  test("an interrupt is acknowledged only while Sys reports one pending") {
    formalConfig
      .withBMC(4)   // same-cycle implication; 4 is the least depth that checks one (item 180)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)
        when(pastValidAfterReset()) {
          when(dut.io.ack_irq) { assert(dut.io.irqPending) }
        }
      })
  }

  /**
   * AN INTERRUPT RAISED DURING A GC STOP IS TAKEN AFTER IT -- status item 192.
   * The property above proves only that the stop takes no interrupt; nothing
   * said the interrupt survives the stop and is taken at the first dispatch
   * after the release. Interrupts are enabled throughout and every cycle is a
   * fetch, so the stop is the only thing holding it back.
   */
  test("an interrupt raised during a GC stop is taken at the first fetch after it") {
    formalConfig
      .withBMC(10)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        dut.io.jpc_wr := False
        dut.io.din := B(0, 32 bits)
        dut.io.jopdfetch := False
        dut.io.jbr := False
        dut.io.zf := False
        dut.io.nf := False
        dut.io.eq := False
        dut.io.lt := False
        dut.io.jbcWrAddr := U(0)
        dut.io.jbcWrData := B(0)
        dut.io.jbcWrEn := False
        dut.io.stall := False
        dut.io.exc := False
        dut.io.ena := True
        dut.io.jfetch := True
        dut.io.irqPending := True

        val cycle = Reg(UInt(4 bits)) init (0)
        when(cycle =/= cycle.maxValue) { cycle := cycle + 1 }
        dut.io.gcStop := cycle >= 1 && cycle <= 5   // the stop
        dut.io.irq := cycle === 3                   // Sys's one-cycle pulse, inside it

        when(cycle >= 1 && cycle <= 5) { assert(!dut.io.ack_irq) }
        when(cycle === 6) { assert(dut.io.ack_irq) }
      })
  }

  /**
   * A TRAP PENDING AT A FROZEN FETCH IS TAKEN AT THE RELEASE -- status item 230.
   * `jfetch` is held through a freeze, and the acknowledgement was keyed on it
   * alone: a trap that met a freeze on a fetch was acknowledged in the first
   * frozen cycle, its latch cleared, and the fetch that then went ahead took the
   * ordinary bytecode. An exception was lost; an interrupt was lost with
   * interrupts left OFF, since Sys clears the enable on the acknowledgement.
   * `owed` is the trap as the core outside sees it: raised, and not yet dispatched.
   */
  test("an exception or interrupt that meets a freeze on a fetch is taken when it ends") {
    formalConfig
      .withBMC(5)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage())
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)
        def at(a: BigInt) = U(a, dut.io.jpaddr.getWidth bits)
        val table = JumpTableInitData.simulation

        val fetches = dut.io.jfetch && !dut.io.stall
        val owedExc = Reg(Bool()) init (False)
        when(fetches && dut.io.jpaddr === at(table.sysExcAddr)) { owedExc := False }
          .elsewhen(dut.io.exc) { owedExc := True }
        val owedIrq = Reg(Bool()) init (False)
        when(!dut.io.irqPending || fetches && dut.io.jpaddr === at(table.sysIntAddr)) { owedIrq := False }
          .elsewhen(dut.io.irq) { owedIrq := True }

        when(pastValidAfterReset()) {
          when(dut.io.stall) { assert(!dut.io.ack_exc && !dut.io.ack_irq) }
          when(fetches && owedExc) { assert(dut.io.ack_exc && dut.io.jpaddr === at(table.sysExcAddr)) }
          when(fetches && owedIrq && dut.io.irqPending && dut.io.ena && !dut.io.gcStop && !owedExc && !dut.io.exc) {
            assert(dut.io.ack_irq && dut.io.jpaddr === at(table.sysIntAddr))
          }
        }
      })
  }

  /**
   * THE DEBUGGER'S STOP (status item 224, step 5.6) is the collector's: a fetch that it
   * stops dispatches `sys_gcstop` and leaves jpc on the bytecode, whose turn comes when the
   * core is let go. And it says what became of a fetch, since DebugStop counts by that.
   */
  test("a stop of the debugger's dispatches sys_gcstop, leaves jpc on the bytecode, and is told") {
    formalConfig
      .withBMC(4)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage(BytecodeFetchConfig(debug = true)))
        assumeInitial(ClockDomain.current.isResetActive)
        setupAllInputs(dut)
        assume(!dut.io.jbr)
        assume(!dut.io.jpc_wr)
        val table = JumpTableInitData.simulation
        def goesTo(a: BigInt) = dut.io.jpaddr === U(a, dut.io.jpaddr.getWidth bits)
        val fetches = dut.io.jfetch && !dut.io.stall

        when(pastValidAfterReset()) {
          when(fetches && dut.io.dbgStop && !dut.io.ack_exc) {
            assert(goesTo(table.sysGcStopAddr) && dut.io.dbgStopped && !dut.io.ack_irq && !dut.io.dbgBytecode)
          }
          // Of a fetch exactly one thing becomes; without one, none.
          val became = dut.io.dbgStopped ## dut.io.dbgBytecode ## dut.io.ack_irq ## dut.io.ack_exc
          assert(became === 0 || became === 1 || became === 2 || became === 4 || became === 8)
          assert((became =/= 0) === fetches)
          when(past(dut.io.dbgStopped)) { assert(stable(dut.io.jpc_out)) }
          when(past(dut.io.dbgBytecode)) { assert(dut.io.jpc_out === past(dut.io.jpc_out) + 1) }
        }
      })
  }

  /**
   * A CORE THAT WAS LET GO DOES ITS BYTECODE FIRST. An interrupt before it would come back
   * to the same bytecode, and to the breakpoint on it. It is not lost: it is next.
   */
  test("no interrupt comes between a core that was let go and its bytecode, and it comes after") {
    formalConfig
      .withBMC(8)
      .doVerify(new Component {
        val dut = FormalDut(BytecodeFetchStage(BytecodeFetchConfig(debug = true)))
        assumeInitial(ClockDomain.current.isResetActive)
        dut.io.jpc_wr := False
        dut.io.din := B(0, 32 bits)
        dut.io.jopdfetch := False
        dut.io.jbr := False
        dut.io.zf := False
        dut.io.nf := False
        dut.io.eq := False
        dut.io.lt := False
        dut.io.jbcWrAddr := U(0)
        dut.io.jbcWrData := B(0)
        dut.io.jbcWrEn := False
        dut.io.stall := False
        dut.io.exc := False
        dut.io.ena := True
        dut.io.jfetch := True
        dut.io.irqPending := True
        dut.io.gcStop := False
        dut.io.dbgStop := False

        val cycle = Reg(UInt(4 bits)) init (0)
        when(cycle =/= cycle.maxValue) { cycle := cycle + 1 }
        dut.io.dbgFirst := cycle <= 4
        dut.io.irq := cycle === 2                   // Sys's one-cycle pulse, before it

        val sysInt = U(JumpTableInitData.simulation.sysIntAddr, dut.io.jpaddr.getWidth bits)
        when(cycle >= 1 && cycle <= 4) { assert(!dut.io.ack_irq && dut.io.dbgBytecode && dut.io.jpaddr =/= sysInt) }
        when(cycle === 5) { assert(dut.io.ack_irq && dut.io.jpaddr === sysInt) }
      })
  }
}
