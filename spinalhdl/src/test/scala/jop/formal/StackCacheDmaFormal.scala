// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.formal

import spinal.core._
import spinal.core.formal._
import spinal.lib.bus.bmb._

import jop.memory.StackCacheDma
import jop.pipeline.StackCacheConfig

/**
 * Formal verification for the StackCacheDma component.
 *
 * Source: jop/memory/StackCacheDma.scala
 *
 * Properties verified:
 * - busy reflects non-IDLE state
 * - done pulse only in DONE state
 * - wordsDone never exceeds totalWords
 * - spill issues WRITE opcode
 * - fill issues READ opcode
 * - responsive slave completes transfer (no deadlock)
 * - a single-word transfer never writes a bank
 * - a burst has as many beats as its length says, one address, and one answer
 * - a fill writes each word of the page once, in order, and what the bus gave
 *
 * Each for a word at a time and for bursts of four (status item 228).
 */
class StackCacheDmaFormal extends SpinalFormalFunSuite {

  val formalConfig = FormalConfig
    .addEngin(SmtBmc(solver = SmtBmcSolver.Z3))
    .withTimeout(300)

  // Small config for tractability: small bank
  def cacheConfig(burst: Int) = StackCacheConfig(
    burstLen = burst,
    bankSize = 8,
    spillBaseAddr = 0,
    wordAddrWidth = 8
  )

  def bmbParam(burst: Int) = BmbParameter(
    access = BmbAccessParameter(
      addressWidth = 10,
      dataWidth = 32
    ).addSources(1, BmbSourceParameter(
      contextWidth = 0,
      lengthWidth = if (burst > 0) log2Up(burst * 4) else 2,
      canRead = true,
      canWrite = true
    )),
    invalidation = BmbInvalidationParameter()
  )

  def setupDut(dut: StackCacheDma): Unit = {
    anyseq(dut.io.start)
    anyseq(dut.io.isSpill)
    anyseq(dut.io.extAddr)
    anyseq(dut.io.wordCount)
    anyseq(dut.io.bank)
    anyseq(dut.io.bankRdData)
    anyseq(dut.io.single)
    anyseq(dut.io.singleWrData)

    // BMB slave responses
    anyseq(dut.io.bmb.cmd.ready)
    anyseq(dut.io.bmb.rsp.valid)
    anyseq(dut.io.bmb.rsp.fragment.data)
    dut.io.bmb.rsp.last := True
    dut.io.bmb.rsp.fragment.opcode := Bmb.Rsp.Opcode.SUCCESS
    dut.io.bmb.rsp.fragment.source := 0
    dut.io.bmb.rsp.fragment.context := 0
  }

  for ((burst, mode) <- Seq(0 -> "a word at a time", 4 -> "bursts of four")) {
    test(s"$mode: busy reflects non-IDLE state") {
      formalConfig
        .withBMC(8)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          when(pastValidAfterReset()) {
            assert(dut.io.busy === (dut.state =/= dut.State.IDLE))
          }
        })
    }

    test(s"$mode: done pulse only in DONE state") {
      formalConfig
        .withBMC(8)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          when(pastValidAfterReset()) {
            when(dut.io.done) {
              assert(dut.state === dut.State.DONE)
            }
          }
        })
    }

    test(s"$mode: wordsDone never exceeds totalWords") {
      formalConfig
        .withBMC(10)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          // Constrain wordCount on start to small positive values
          when(dut.io.start && dut.state === dut.State.IDLE) {
            assume(dut.io.wordCount > 0)
            assume(dut.io.wordCount <= 8)
          }
          // Don't start when not idle
          when(dut.state =/= dut.State.IDLE) {
            assume(!dut.io.start)
          }

          when(pastValidAfterReset()) {
            when(dut.state =/= dut.State.IDLE) {
              assert(dut.wordsDone <= dut.totalWords)
            }
          }
        })
    }

    test(s"$mode: spill issues WRITE opcode") {
      formalConfig
        .withBMC(8)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          when(pastValidAfterReset()) {
            when(dut.state === dut.State.SPILL_CMD && dut.io.bmb.cmd.valid) {
              assert(dut.io.bmb.cmd.fragment.opcode === Bmb.Cmd.Opcode.WRITE)
            }
          }
        })
    }

    test(s"$mode: fill issues READ opcode") {
      formalConfig
        .withBMC(8)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          when(pastValidAfterReset()) {
            when(dut.state === dut.State.FILL_CMD && dut.io.bmb.cmd.valid) {
              assert(dut.io.bmb.cmd.fragment.opcode === Bmb.Cmd.Opcode.READ)
            }
          }
        })
    }

    /**
     * A single-word transfer (item 133: an AR or local access the stack cache's
     * window does not cover) moves one word between the bus and a REGISTER. It
     * must never write a bank: the word it serves is by definition one no bank
     * holds, so a bank write there would corrupt whatever the bank does hold.
     */
    test(s"$mode: single-word transfer never writes a bank") {
      formalConfig
        .withBMC(10)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)

          when(pastValidAfterReset()) {
            when(dut.isSingleReg && dut.state =/= dut.State.IDLE) {
              assert(!dut.io.bankWrEn)
            }
          }
        })
    }

    test(s"$mode: responsive slave completes transfer (no deadlock)") {
      formalConfig
        .withBMC(15)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)

          // Manually set up inputs (responsive slave)
          anyseq(dut.io.start)
          anyseq(dut.io.isSpill)
          anyseq(dut.io.extAddr)
          anyseq(dut.io.wordCount)
          anyseq(dut.io.bank)
          anyseq(dut.io.bankRdData)
          anyseq(dut.io.single)
          anyseq(dut.io.singleWrData)

          // Responsive slave: always ready, always responds
          dut.io.bmb.cmd.ready := True
          anyseq(dut.io.bmb.rsp.fragment.data)
          dut.io.bmb.rsp.valid := True
          dut.io.bmb.rsp.last := True
          dut.io.bmb.rsp.fragment.opcode := Bmb.Rsp.Opcode.SUCCESS
          dut.io.bmb.rsp.fragment.source := 0
          dut.io.bmb.rsp.fragment.context := 0

          // Constrain: small wordCount, only start from IDLE
          when(dut.io.start && dut.state === dut.State.IDLE) {
            assume(dut.io.wordCount > 0)
            assume(dut.io.wordCount <= 4)
          }
          when(dut.state =/= dut.State.IDLE) {
            assume(!dut.io.start)
          }

          // Stuck counter: counts cycles spent outside IDLE
          val stuckCounter = Reg(UInt(5 bits)) init(0)
          when(dut.state =/= dut.State.IDLE) {
            stuckCounter := stuckCounter + 1
          } otherwise {
            stuckCounter := 0
          }

          when(pastValidAfterReset()) {
            // With responsive slave and max 4 words, should complete within
            // 4 * 3 cycles (SPILL_READ+SPILL_CMD+SPILL_WAIT per word) + 1 (DONE) = 13
            assert(stuckCounter < 14)
          }
        })
    }

    test(s"$mode: a write burst has the beats its length says, at one address, and then its answer") {
      formalConfig
        .withBMC(14)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)
          when(dut.io.start) { assume(dut.io.wordCount > 0 && dut.io.wordCount <= 8) }

          val cmd = dut.io.bmb.cmd
          val beats = Reg(UInt(4 bits)) init (0)
          val address = Reg(cmd.fragment.address)
          when(cmd.fire) {
            beats := cmd.last ? U(0, 4 bits) | beats + 1
            address := cmd.fragment.address
          }
          when(pastValidAfterReset()) {
            when(cmd.valid && cmd.fragment.isWrite) {
              assert(cmd.last === (((beats +^ 1) << 2) === (cmd.fragment.length +^ 1)))
              when(beats =/= 0) { assert(cmd.fragment.address === address) }
            }
            when(cmd.valid && cmd.fragment.isRead) { assert(cmd.last && beats === 0) }
          }
        })
    }

    test(s"$mode: a fill writes each word once, in order, as the bus gave it") {
      formalConfig
        .withBMC(14)
        .doVerify(new Component {
          val dut = FormalDut(StackCacheDma(cacheConfig(burst), bmbParam(burst)))
          assumeInitial(ClockDomain.current.isResetActive)
          setupDut(dut)
          when(dut.io.start) { assume(dut.io.wordCount > 0 && dut.io.wordCount <= 8) }

          val written = Reg(UInt(8 bits)) init (0)
          val given = RegNext(dut.io.bmb.rsp.fragment.data)
          when(dut.io.bankWrEn) { written := written + 1 }
          when(dut.state === dut.State.IDLE) { written := 0 }
          when(pastValidAfterReset()) {
            when(dut.io.bankWrEn) {
              assert(dut.io.bankWrAddr === written)
              assert(dut.io.bankWrData === given)
              assert(!dut.isSpillReg)
            }
            when(dut.io.done && !dut.isSpillReg && !dut.isSingleReg) { assert(written === dut.totalWords) }
          }
        })
    }
  }
}
