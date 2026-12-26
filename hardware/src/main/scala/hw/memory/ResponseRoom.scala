// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * Room for every answer before its question is asked (status item 220, step
 * 3.6, part 4): in front of an SDR SDRAM controller, for a master that may stop
 * taking a read's data.
 *
 * The controllers cannot wait: a read once started comes out of the chip, and
 * SdramCtrlNoCke has a place for two words of it (the chip's clock enable, which
 * would hold it, is what "NoCke" leaves out). A response stalled longer than that
 * loses data, and a burst then never ends. JOP's masters never stall one: all but
 * the VGA's DMA take every response at once, and that asks only for what its
 * FIFO has room for. A TileLink master may stall when it likes.
 *
 * So a command waits here until `words` answers' places are free for all of its
 * own, and the controller always finds this ready.
 *
 * @param words places for answers; at least one whole burst's
 */
case class ResponseRoom(p: BmbParameter, words: Int) extends Component {
  require(words >= p.access.transferBeatCount,
    s"room for $words words, and a burst has up to ${p.access.transferBeatCount}")

  val io = new Bundle {
    val input  = slave(Bmb(p))
    val output = master(Bmb(p))
  }

  private val free = Reg(UInt(log2Up(words + 1) bits)) init (words)
  private val beats = io.input.cmd.isRead ? (io.input.cmd.transferBeatCountMinusOne +^ 1).resize(widthOf(free)) | U(1, widthOf(free) bits)

  io.output.cmd << io.input.cmd.haltWhen(free < beats)

  private val answers = StreamFifo(Fragment(BmbRsp(p)), words)
  answers.io.push << io.output.rsp
  io.input.rsp << answers.io.pop

  free := free - (io.output.cmd.fire ? beats | U(0, widthOf(free) bits)) + U(io.input.rsp.fire).resize(widthOf(free))
}
