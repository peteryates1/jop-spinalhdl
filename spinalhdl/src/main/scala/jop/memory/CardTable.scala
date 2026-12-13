// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * Generational-GC card table (remembered set) — Stage 1.
 *
 * A bit-packed dirty-bit array, one bit per `2^cardShift`-word card, covering
 * all of main memory. The memory subsystem snoops committed writes and, for any
 * write into the tenure window `[baseWord, topWord)`, sets the covering card.
 * The GC later reads the table (32 cards per word) to find tenured objects that
 * may point into the nursery, and clears cards after scanning.
 *
 * Marking is lossless at 1 write/cycle: a read-modify-write pipeline ORs the new
 * bit into the card word, with same-word forwarding so back-to-back writes that
 * fall in the same 32-card word never drop a bit (the BRAM read latency would
 * otherwise miss the previous set). Marking and GC read/clear are temporally
 * separate (marking runs with the mutator; read/clear run stop-the-world), so
 * they share the single BRAM read/write ports without contention.
 *
 * See docs/gc/stage1-card-table-design.md.
 *
 * @param cardCount     number of card bits (power of two, = mainMemWords >> cardShift)
 * @param cardShift     log2(words per card)
 * @param wordAddrWidth width of a physical word address (mark/base/top)
 */
class CardTable(cardCount: Int, cardShift: Int, wordAddrWidth: Int) extends Component {
  require(cardCount >= 32 && ((cardCount & (cardCount - 1)) == 0), "cardCount must be a power of two >= 32")

  val nWords    = cardCount / 32
  val idxWidth  = log2Up(nWords)
  val cardBits  = log2Up(cardCount)

  val io = new Bundle {
    // Snoop of committed mutator writes (one per cycle max).
    val markValid = in  Bool()
    val markAddr  = in  UInt(wordAddrWidth bits)   // physical word address of the write
    // Tenure window (word addresses); a write marks only if base <= addr < top.
    val baseWord  = in  UInt(wordAddrWidth bits)
    val topWord   = in  UInt(wordAddrWidth bits)
    // GC readback: present rdIdx, read rdData the next cycle (32 cards).
    val rdIdx     = in  UInt(idxWidth bits)
    val rdData    = out Bits(32 bits)
    // GC clear: clrEn clears one word (clrIdx); clrAll sweeps the whole table.
    val clrEn     = in  Bool()
    val clrIdx    = in  UInt(idxWidth bits)
    val clrAll    = in  Bool()
    val clrBusy   = out Bool()
  }

  // TWO MIRRORED COPIES, not one arbitrated memory (status item 132).
  //
  // The mark RMW and the GC readback both need a read every cycle they are
  // active, and with one memory the mark had to win -- it has real work to do,
  // the collector's read is only observation. That made the collector's
  // IO_CARD_DATA return the word the mark was touching instead of the word it
  // asked for, whenever a core was running during the halt (which the lock
  // owner exemption guarantees is possible; see readMark below).
  //
  // It cannot be arbitrated away, because the mark's read is not optional. But
  // it does not need the same COPY. Both memories take the identical write, so
  // they hold identical contents at all times; `memMark` serves the RMW and
  // `memGc` serves the readback, and neither ever waits for the other.
  //
  // Cost is one extra table: 4 KB on the CYC5000, 16 KB on the EP4CGX150 and
  // Wukong, 64 KB on the A-E115FB -- ONCE, because the table is cluster-level,
  // not per core. The 8-core EP4CGX150 uses 155 of 720 M9K before this.
  //
  // It also makes both reads cheaper than the single-memory version was: each
  // address is now a direct expression rather than a MUX, so nothing computed
  // from the snoop reaches a BRAM address pin through a selector.
  val memMark = Mem(Bits(32 bits), nWords)
  val memGc   = Mem(Bits(32 bits), nWords)

  // --- snoop input register (stage 0) ---
  //
  // The mark address arrives combinationally from the core's BMB command, which
  // is itself driven by whatever is generating the write — during a GC zero-fill
  // that is the DMA's `zeroCur` counter. Without this register the whole chain
  //
  //   zeroCur -> BMB address -> inRange compare + shift -> read-port address
  //
  // is one path ending at a BRAM address pin, and it became the critical path of
  // the 4-core SMP build (-2.862 ns at 100 MHz). Registering here splits it into
  // two short halves and costs nothing that matters: a card is marked one cycle
  // later, and the collector only reads the table after halting every core, so
  // an in-flight mark has long since landed.
  //
  // AND A SECOND ONE IN FRONT OF IT (status item 41). On SMP the snoop is the
  // BMB arbiter's output, so mAddr's D input was the arbiter's 4:1 mux, and
  // mAddr sits by the table it feeds -- far from the arbiter. On the A-E115FB
  // 4-core that was the worst endpoint at three of five fitter seeds once the
  // rest of the chain was cut. pValid/pAddr have one load each, so the fitter
  // can put them by the arbiter. A card is marked one cycle later again; what
  // that must not break is the clear-all, which therefore waits for this stage
  // too (markInFlight below), and the collector's reads, which happen with
  // every core but a lock owner halted -- the same exposure the stage above
  // already has, one cycle longer.
  val pValid = RegNext(io.markValid) init (False)
  val pAddr  = RegNext(io.markAddr)  init (0)
  val mValid = RegNext(pValid) init (False)
  val mAddr  = RegNext(pAddr)  init (0)

  // --- card index of the marked write ---
  //
  // Combinational off the stage-0 registers, and it stays that way. An earlier
  // attempt at item 132 selected the READ ADDRESS with this signal, which put
  // two wordAddrWidth comparators on a path ending at a BRAM address pin and
  // cost 0.495 ns on the 8-core EP4CGX150 -- MET to VIOLATED, measured against
  // a same-day control build. Registering it recovered that, but the mirrored
  // memories above removed the selector entirely, so there is nothing left to
  // pay for and nothing left to work around. inRange feeds only s1valid.
  val inRange = mValid && (mAddr >= io.baseWord) && (mAddr < io.topWord)
  val cardIdx = (mAddr >> cardShift).resize(cardBits)
  val wIdx    = cardIdx(cardBits - 1 downto 5).resize(idxWidth)  // which 32-card word
  val bIdx    = cardIdx(4 downto 0)                              // bit within the word

  // Mark pipeline stage 2 valid. Declared here rather than with its siblings
  // below because the clear-all sweep needs it to detect a drained pipeline.
  val s1valid = RegNext(inRange) init (False)

  // --- clear-all sweep ---
  //
  // THE SWEEP AND MARKING MUST NOT OVERLAP (status item 131). There is one
  // write port and the sweep wins both MUXes below, so a mark arriving while
  // clrAllActive had its index and its data replaced and was silently lost.
  // That is the UNSAFE direction: GC.java:2228 notes that leaving cards dirty
  // costs only time, whereas a dropped mark leaves the card CLEAN and the next
  // minor GC never scans the holder.
  //
  // Giving the MARK priority does not fix it, which is worth stating because it
  // is the obvious repair: a mark landing on a word the sweep has not yet
  // reached is erased when the sweep gets there. The race is not between two
  // writers but between a mark and a sweep that has not finished.
  //
  // So the sweep is made observable instead, and the core is stalled for its
  // duration -- the same treatment the zero-fill DMA already gets, where
  // notBusy excludes ZERO_RUN/ZERO_WAIT (BmbMemoryController.scala:312-317) so
  // the I/O write returns only when the fill is done.
  //
  // clrBusy therefore covers the DRAIN as well as the sweep. A write already
  // accepted on the BMB is three register stages away from the table (pValid,
  // mValid, then s1valid -- pValid since status item 41), so raising busy alone
  // would still lose up to three marks in flight. The sweep waits for those to
  // land first.
  val clrAllActive  = RegInit(False)
  val clrAllPending = RegInit(False)
  val clrAllCnt     = Reg(UInt(idxWidth bits)) init (0)

  when(io.clrAll && !clrAllActive) { clrAllPending := True }

  // Every mark pipeline stage empty (pValid, mValid, s1valid): nothing can
  // still reach the write port.
  val markInFlight = pValid || mValid || s1valid
  when(clrAllPending && !clrAllActive && !markInFlight) {
    clrAllActive  := True
    clrAllPending := False
    clrAllCnt     := 0
  }
  when(clrAllActive) {
    clrAllCnt := clrAllCnt + 1
    when(clrAllCnt === U(nWords - 1)) { clrAllActive := False }
  }

  // Held from the request until the last word is zeroed. Consumed by JopCluster
  // -> CardCtrlPort.busy -> JopCore's pipeline stall, so `Native.wr(-1,
  // IO_CARD_CLEAR)` does not return until the table is actually clear.
  // io.clrAll is ORed in so busy is high on the REQUEST CYCLE ITSELF, not one
  // cycle later. Both registers above set on the next edge, so without this
  // term a consumer sampling busy in the cycle it issues the write sees 0,
  // does not stall, and returns while the sweep is still to come -- which is
  // the defect, just moved one cycle.
  io.clrBusy := clrAllActive || clrAllPending || io.clrAll

  // --- read port (mark RMW read has priority over GC readback; never overlap) ---
  // mValid, not io.markValid: the read must be issued for the mark now in
  // stage 0.
  //
  // inRange, not mValid (status item 132). The steal used to fire on ANY BMB
  // write anywhere in memory, justified by a comment saying "the collector only
  // reads with every core halted, so no mark can be in flight". THAT INVARIANT
  // DOES NOT HOLD: a core owning a lock is exempt from gcHalt by design, and
  // with a comment saying so -- Ihlu.scala:371
  // (`halted := lockWait || (gcHaltFromOthers && !isLockOwner)`) and
  // CmpSync.scala:143 ("Owner: exempt from everything (including gcHalt)").
  // The exemption is right on its own terms; the owner must finish its critical
  // section or the cluster deadlocks. But it means a core CAN be writing on the
  // bus that feeds markValid while the collector reads the table.
  //
  // An out-of-range write has no RMW to do -- s1valid is RegNext(inRange), so
  // no write-port activity follows it -- and stealing the read for it returned
  // the collector a DIFFERENT card word than it asked for. The index aliases,
  // too: an address past topWord resizes into the table's own index space, so
  // the wrong word is a plausible-looking one. scanCardRange does one
  // write+read pair per table word (GC.java:1977-1980), 4096 per minor GC on
  // the EP4CGX150, so with an exempt core running a collision was near-certain,
  // and each one silently skipped 32 cards of tenure->nursery references.
  //
  // Each copy has ONE reader and no selector. `inRange` is still computed --
  // s1valid needs it -- but nothing about the read depends on it any more.
  val memRead = memMark.readSync(wIdx)
  io.rdData := memGc.readSync(io.rdIdx)

  // --- mark pipeline stage 2 registers (from stage 1 combinational above) ---
  // s1valid is declared above the clear-all sweep, which needs it to know when
  // the mark pipeline has drained.
  val s1widx  = RegNext(wIdx)  init (0)
  val s1bit   = RegNext(bIdx)  init (0)

  // Forward the just-written word when the next mark hits the same word, because
  // the BRAM read issued last cycle can't reflect this cycle's write.
  val prevWrEn   = RegInit(False)
  val prevWrIdx  = Reg(UInt(idxWidth bits)) init (0)
  val prevWrWord = Reg(Bits(32 bits)) init (0)
  val base    = Mux(prevWrEn && (prevWrIdx === s1widx), prevWrWord, memRead)
  val setMask = (U(1, 32 bits) << s1bit).resize(32).asBits   // bit s1bit (0..31)
  val newWord = base | setMask

  // --- write port: mark set | single-word clear | clear-all sweep ---
  val wrEn   = s1valid || io.clrEn || clrAllActive
  val wrIdx  = Mux(clrAllActive, clrAllCnt, Mux(io.clrEn, io.clrIdx, s1widx))
  val wrData = Mux(clrAllActive || io.clrEn, B(0, 32 bits), newWord)
  // BOTH copies take every write, so they are indistinguishable to a reader.
  // There is no path that writes one and not the other.
  memMark.write(wrIdx, wrData, enable = wrEn)
  memGc.write(wrIdx, wrData, enable = wrEn)

  prevWrEn   := wrEn
  prevWrIdx  := wrIdx
  prevWrWord := wrData
}

object CardTable {
  /**
   * Feed the table's mark port from a BMB command stream: every write that
   * fires marks its word's card. JopCluster snoops its memory-side bus, the
   * single-core test harness the core's own port (the same bus, with one core).
   */
  def snoop(ct: CardTable, cmd: Stream[Fragment[BmbCmd]], addressWidth: Int): Unit = {
    ct.io.markValid := cmd.fire && cmd.fragment.opcode === Bmb.Cmd.Opcode.WRITE
    ct.io.markAddr  := (cmd.fragment.address >> 2).resize(addressWidth)
  }

  /**
   * The table's control registers, from a core's CardCtrlPort write, decoded
   * by JopIoSpace.CardReg. JopCluster and the single-core test harness both
   * call this: before status item 192 the harness had a hand copy of the
   * cluster's decode, so single-core sims tested the copy, and both decoded
   * literal sub-addresses.
   *
   * The write is registered once before it reaches the table; JopCluster says
   * why (timing) and why a cycle here costs nothing.
   */
  def control(ct: CardTable, wr: Bool, sel: UInt, wrData: Bits, addressWidth: Int): Unit = {
    import JopIoSpace.CardReg
    val idxW    = ct.idxWidth
    val wrValid = RegNext(wr)     init (False)
    val wrSel   = RegNext(sel)    init (0)
    val data    = RegNext(wrData) init (0)

    val cardLo    = Reg(UInt(addressWidth bits)) init (0)  // tenure base word
    val cardHi    = Reg(UInt(addressWidth bits)) init (0)  // tenure top word
    val cardRdIdx = Reg(UInt(idxW bits)) init (0)          // word index for DATA read
    when(wrValid) {
      switch(wrSel) {
        is(CardReg.TENURE_LO) { cardLo    := data(addressWidth - 1 downto 0).asUInt }
        is(CardReg.TENURE_HI) { cardHi    := data(addressWidth - 1 downto 0).asUInt }
        is(CardReg.IDX)       { cardRdIdx := data(idxW - 1 downto 0).asUInt }
      }
    }
    ct.io.baseWord := cardLo
    ct.io.topWord  := cardHi
    ct.io.rdIdx    := cardRdIdx

    // CLEAR: data = word index to clear, or all-ones (-1) => clear all.
    val clrWr   = wrValid && wrSel === CardReg.CLEAR
    val clrAllV = data.andR
    ct.io.clrEn  := clrWr && !clrAllV
    ct.io.clrAll := clrWr && clrAllV
    ct.io.clrIdx := data(idxW - 1 downto 0).asUInt
  }
}

/**
 * Per-core control port to a CLUSTER-LEVEL card table.
 *
 * The table used to live inside each JopCore and snoop that core's own BMB
 * command — ahead of the arbiter, so it saw only that core's writes. On SMP
 * that makes generational GC unsound: a tenured->nursery store by another core
 * leaves its mark in the wrong table and the young object is collected while
 * live (current-status item 1, reproduced by java/apps/SmpGcTest).
 *
 * The table is now one cluster-level resource whose mark port is fed from the
 * memory-side bus, and each core reaches it through this port — the same shape
 * as CmpSync, a cluster-level resource addressed through per-core I/O.
 *
 * Only the DATA read travels back over the port; SHIFT and COUNT are compile-
 * time constants the core answers locally.
 */
case class CardCtrlPort() extends Bundle with IMasterSlave {
  val wr     = Bool()          // config/clear register write strobe
  val sel    = UInt(3 bits)    // which CARD_* register
  val wrData = Bits(32 bits)
  val rdData = Bits(32 bits)   // DATA: the 32-card word at the current index
  // High from a CARD_CLEAR-all request until the table is actually clear. The
  // core stalls on it, so the I/O write does not return early and leave the
  // mutators marking into a sweep that drops them (status item 131).
  val busy   = Bool()

  override def asMaster(): Unit = {
    out(wr, sel, wrData)
    in(rdData, busy)
  }
}
