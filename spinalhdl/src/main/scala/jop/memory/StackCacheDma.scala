// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._
import jop.pipeline.StackCacheConfig

/**
 * Stack Cache DMA Controller
 *
 * Transfers stack bank contents between bank RAMs and external memory via BMB bus.
 * Used by the 3-bank rotating stack cache to spill (write to ext mem) and fill
 * (read from ext mem) banks as the stack pointer crosses bank boundaries.
 *
 * A transfer goes in bursts of `burstLen` words, both ways, or a word at a time if
 * that is 0 (status item 228). The last burst is shorter if the page is: a page at
 * the end of the stack's region moves only the words inside it. Within a burst a
 * word moves every cycle the bus takes one; the next burst waits for the last one's
 * answer.
 *
 * The DMA has its own BMB master port, arbitrated locally within JopCore against
 * the memory controller's BMB port. Memory controller gets priority.
 *
 * @param cacheConfig Stack cache configuration
 * @param bmbParam    BMB parameters (must match JopMemoryConfig.bmbParameter)
 */
case class StackCacheDma(
  cacheConfig: StackCacheConfig,
  bmbParam: BmbParameter
) extends Component {

  val io = new Bundle {
    // BMB master port to external memory
    val bmb = master(Bmb(bmbParam))

    // Bank RAM read port (for spill: read from bank, write to ext mem)
    val bankRdAddr = out UInt(8 bits)
    val bankRdData = in Bits(32 bits)

    // Bank RAM write port (for fill: read from ext mem, write to bank)
    val bankWrAddr = out UInt(8 bits)
    val bankWrData = out Bits(32 bits)
    val bankWrEn   = out Bool()

    // Which bank to access (0, 1, or 2)
    val bankSelect = out UInt(2 bits)

    // Control interface
    val start     = in Bool()     // Pulse to begin transfer
    val isSpill   = in Bool()     // True=spill (bank→ext), False=fill (ext→bank)
    val extAddr   = in UInt(bmbParam.access.addressWidth bits)  // Byte address in ext mem
    val wordCount = in UInt(8 bits)   // Number of words to transfer (up to bankSize=192)
    val bank      = in UInt(2 bits)   // Bank index to spill/fill

    // ONE WORD TO OR FROM A REGISTER, not a bank — status item 133. An
    // AR-addressed stack access (`Native.rdIntMem`/`wrIntMem`) to a word no
    // bank holds is served straight from the spill region, without moving the
    // window. `single` with `isSpill` writes `singleWrData` to `extAddr`;
    // without it, reads `extAddr` into `singleRdData`. No bank port is used,
    // and the transfer is one word whatever `burstLen` is.
    val single       = in Bool()
    val singleWrData = in Bits(32 bits)
    val singleRdData = out Bits(32 bits)   // valid from `done` until the next start

    // Status
    val busy = out Bool()
    val done = out Bool()   // Single-cycle pulse when transfer completes
  }

  // ==========================================================================
  // State Machine
  // ==========================================================================

  object State extends SpinalEnum {
    val IDLE,
        SPILL_CMD,   // a write burst's beats, from the bank or `singleWrData`
        SPILL_WAIT,  // its answer
        FILL_CMD,    // a read burst's command
        FILL_WAIT,   // its beats
        FILL_LAST,   // the last beat's write into the bank
        DONE
      = newElement()
  }

  val state = Reg(State()) init(State.IDLE)

  val burstLen = cacheConfig.burstLen
  private val burst = burstLen max 1
  require(burst * 4 <= (1 << bmbParam.access.lengthWidth),
    s"a burst of $burst words needs a BMB length of ${log2Up(burst * 4)} bits, not ${bmbParam.access.lengthWidth}")

  val totalWords = Reg(UInt(8 bits)) init(0)
  /** Words the bus has taken (a spill) or given (a fill). */
  val wordsDone = Reg(UInt(8 bits)) init(0)
  /** Words in this burst and after it. */
  val remaining = Reg(UInt(8 bits)) init(0)
  val baseAddr = Reg(UInt(bmbParam.access.addressWidth bits)) init(0)
  val bankIdx = Reg(UInt(2 bits)) init(0)
  val isSpillReg = Reg(Bool()) init(False)
  val isSingleReg = Reg(Bool()) init(False)

  /** Words of this burst already moved, and how many it has. */
  val beat = Reg(UInt(log2Up(burst) max 1 bits)) init(0)
  val shortBurst = remaining < burst
  val lastBeat = if (burst == 1) True
                 else beat === Mux(shortBurst, remaining.resize(beat.getWidth) - 1, U(burst - 1, beat.getWidth bits))
  val isLastBurst = remaining <= burst

  /** A single word, and the register between the bus and a bank: the SDRAM
    * controller's output reaches no further in its cycle (it missed by 2.2 ns). */
  val spillData = Reg(Bits(32 bits)) init(0)

  // ==========================================================================
  // Reading the bank ahead of the bus
  // ==========================================================================
  //
  // The bank answers a cycle after its address, so a few words are read ahead
  // and a beat is ready whenever the bus takes one.

  private val aheadDepth = if (burst == 1) 2 else 4
  val ahead = StreamFifoLowLatency(Bits(32 bits), aheadDepth)
  val readIdx = Reg(UInt(8 bits)) init(0)
  val readOwed = Reg(UInt(log2Up(aheadDepth + 1) bits)) init(0)   // asked for or waiting in `ahead`
  val reading = state === State.SPILL_CMD || state === State.SPILL_WAIT
  val readNow = reading && !isSingleReg && readIdx =/= totalWords && readOwed =/= aheadDepth
  when(readNow) { readIdx := readIdx + 1 }
  ahead.io.flush := False   // a page's words are all sent, so it ends empty
  ahead.io.push.valid := RegNext(readNow) init(False)
  ahead.io.push.payload := io.bankRdData
  ahead.io.pop.ready := False

  // ==========================================================================
  // Defaults
  // ==========================================================================

  io.bmb.cmd.valid := False
  io.bmb.cmd.last := True
  io.bmb.cmd.fragment.opcode := Bmb.Cmd.Opcode.READ
  // A burst's address is its first word's, on every beat.
  io.bmb.cmd.fragment.address := baseAddr
  io.bmb.cmd.fragment.length := (if (burst == 1) U(3, bmbParam.access.lengthWidth bits)
    else Mux(shortBurst,
      ((remaining.resize(log2Up(burst) + 1) << 2) - 1).resize(bmbParam.access.lengthWidth),
      U(burst * 4 - 1, bmbParam.access.lengthWidth bits)))
  io.bmb.cmd.fragment.source := 0
  io.bmb.cmd.fragment.context := 0
  if (bmbParam.access.canWrite) {
    io.bmb.cmd.fragment.data := Mux(isSingleReg, spillData, ahead.io.pop.payload)
    io.bmb.cmd.fragment.mask := B"1111"
  }
  io.bmb.rsp.ready := True

  io.bankRdAddr := readIdx
  io.bankSelect := bankIdx

  // A word from the bus is written to the bank a cycle later.
  val captured = Reg(Bool()) init(False)
  captured := False
  io.bankWrAddr := (wordsDone - 1).resized
  io.bankWrData := spillData
  io.bankWrEn := captured && !isSingleReg

  io.busy := state =/= State.IDLE
  io.done := False
  io.singleRdData := spillData

  // ==========================================================================
  // State Machine Logic
  // ==========================================================================

  /** The burst is through: the next one, or the end. */
  private def nextBurst(again: SpinalEnumElement[State.type], end: SpinalEnumElement[State.type]): Unit = {
    beat := 0
    remaining := remaining - burst      // past 0 after a short burst, which is the last
    baseAddr := baseAddr + burst * 4
    state := again
    when(isLastBurst) { state := end }
  }

  val readTaken = False
  when(readNow =/= readTaken) {
    when(readNow) { readOwed := readOwed + 1 } otherwise { readOwed := readOwed - 1 }
  }

  switch(state) {
    is(State.IDLE) {
      when(io.start) {
        totalWords := io.wordCount
        remaining := io.wordCount
        baseAddr := io.extAddr
        bankIdx := io.bank
        isSpillReg := io.isSpill
        isSingleReg := io.single
        wordsDone := 0
        readIdx := 0
        beat := 0
        when(io.single) {
          totalWords := 1
          remaining := 1
          spillData := io.singleWrData
        }
        state := State.FILL_CMD
        when(io.isSpill) { state := State.SPILL_CMD }
      }
    }

    is(State.SPILL_CMD) {
      io.bmb.cmd.valid := isSingleReg || ahead.io.pop.valid
      io.bmb.cmd.fragment.opcode := Bmb.Cmd.Opcode.WRITE
      io.bmb.cmd.last := lastBeat
      ahead.io.pop.ready := io.bmb.cmd.ready && !isSingleReg
      when(io.bmb.cmd.fire) {
        readTaken := !isSingleReg
        wordsDone := wordsDone + 1
        beat := beat + 1
        when(lastBeat) { state := State.SPILL_WAIT }
      }
    }

    is(State.SPILL_WAIT) {
      when(io.bmb.rsp.fire) { nextBurst(State.SPILL_CMD, State.DONE) }
    }

    is(State.FILL_CMD) {
      io.bmb.cmd.valid := True
      when(io.bmb.cmd.fire) { state := State.FILL_WAIT }
    }

    is(State.FILL_WAIT) {
      when(io.bmb.rsp.fire) {
        spillData := io.bmb.rsp.fragment.data
        captured := True
        wordsDone := wordsDone + 1
        beat := beat + 1
        when(lastBeat) { nextBurst(State.FILL_CMD, State.FILL_LAST) }
      }
    }

    is(State.FILL_LAST) {
      state := State.DONE
    }

    is(State.DONE) {
      io.done := True
      state := State.IDLE
    }
  }
}
