// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * Commands as this project's SDR SDRAM controllers take them: a write of one
 * word, whole, and a read of whole words (status item 220, step 3.6, part 4). In front of a controller, for a
 * master that writes bytes or bursts; JOP writes single whole words, and has no
 * use for it.
 *
 *  - A BURST becomes single writes, with one response. (The controllers took no
 *    longer write until status item 228; they do now, of whole words.)
 *  - A PART OF A WORD, on a board whose memory has its byte masks tied off
 *    (`byteMasks` false; the Colorlight modules), is read, merged and written
 *    whole. There the chip stores all four bytes whatever the mask says, and a
 *    byte store would spoil its three neighbours without a sign. With the masks
 *    wired it goes through as it is.
 *
 * A read is asked for in whole words, from a word's address, and a burst stays
 * one: the 16-bit controller takes the two halves of a word from whatever
 * address it is given. The master finds its bytes in their own lanes.
 *
 * It must be the memory's ONLY path: a write by another master between the read
 * and the write of a merge would be lost. Put it after the arbiter.
 *
 * The controllers answer in order, and nothing here waits for an answer but the
 * merge, so reads already on their way pass it.
 */
case class WholeWords(p: BmbParameter, byteMasks: Boolean) extends Component {
  require(p.access.dataWidth == 32, s"whole words are 32 bits here, not ${p.access.dataWidth}")
  require(p.access.canMask, "a bus without byte masks cannot say which bytes it writes")

  val io = new Bundle {
    val input  = slave(Bmb(p))
    val output = master(Bmb(WholeWords.outputParameter(p)))
  }

  private val cmd = io.input.cmd
  private val out = io.output.cmd

  /** The word of a burst this beat is. */
  private val beat = Reg(UInt(log2Up(p.access.transferBeatCount) max 1 bits)) init (0)
  private val word = (cmd.address(p.access.addressWidth - 1 downto 2) + beat) @@ U(0, 2 bits)

  private val whole   = cmd.mask.andR
  private val asked   = Reg(Bool()) init (False)     // the merge's read is on its way
  private val merged  = Reg(Bool()) init (False)     // `data` is the word to write
  private val data    = Reg(Bits(32 bits))
  private val ready   = if (byteMasks) True else whole || merged

  object Answer { val FORWARD = 0; val DROP = 1; val MERGE = 2 }
  private def answer(kind: Bits): Unit = out.context := kind ## cmd.context
  private def kind(k: Int) = B(k, 2 bits)

  out.valid := cmd.valid
  out.last := True
  out.source := cmd.source
  out.data := merged ? data | cmd.data
  out.mask := (merged ? B"1111" | cmd.mask)
  cmd.ready := out.ready

  when(cmd.isRead) {
    out.setRead()
    out.address := cmd.address(p.access.addressWidth - 1 downto 2) @@ U(0, 2 bits)
    out.length := cmd.length.resize(widthOf(out.length)) | 3
    answer(kind(Answer.FORWARD))
  } otherwise {
    out.address := word
    out.length := 3
    when(ready) {
      out.setWrite()
      // One response for the whole write: the last word's.
      answer(cmd.last ? kind(Answer.FORWARD) | kind(Answer.DROP))
      when(out.fire) {
        beat := cmd.last ? U(0, widthOf(beat) bits) | beat + 1
        merged := False
      }
    } otherwise {
      // The beat waits here, so its data and mask are still there for the merge.
      out.setRead()
      answer(kind(Answer.MERGE))
      out.valid := cmd.valid && !asked
      cmd.ready := False
      when(out.fire)(asked := True)
    }
  }

  private val rsp = io.output.rsp
  private val (rspKind, rspContext) = (rsp.context(widthOf(rsp.context) - 1 downto widthOf(rsp.context) - 2),
    rsp.context(p.access.contextWidth - 1 downto 0))
  private val forward = rspKind === Answer.FORWARD
  io.input.rsp.valid := rsp.valid && forward
  io.input.rsp.last := rsp.last
  io.input.rsp.source := rsp.source
  io.input.rsp.opcode := rsp.opcode
  io.input.rsp.data := rsp.data
  io.input.rsp.context := rspContext
  rsp.ready := io.input.rsp.ready || !forward
  when(rsp.fire && rspKind === Answer.MERGE) {
    for (i <- 0 until 4) data(8 * i, 8 bits) := cmd.mask(i) ? cmd.data(8 * i, 8 bits) | rsp.data(8 * i, 8 bits)
    merged := True
    asked := False
  }
}

object WholeWords {
  /** The controller's side: the same bus, whose context says what to do with
    * each response. */
  def outputParameter(p: BmbParameter): BmbParameter = p.copy(access = p.access.sourcesTransform(s => s.copy(
    contextWidth = p.access.contextWidth + 2, lengthWidth = s.lengthWidth max 2,
    alignment = BmbParameter.BurstAlignement.WORD, canMask = true)))
}
