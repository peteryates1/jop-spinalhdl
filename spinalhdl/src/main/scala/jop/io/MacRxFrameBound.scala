// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.com.eth.PhyRx

/**
 * Bounds every received frame before it reaches MacEth, so that one glitch on
 * the receive pins costs the frame it hits and nothing after it (status item
 * 170). It sits on the PHY side of MacEth's receive stream, in MacEth's receive
 * clock domain and reset, and mirrors the state of MacEth's preamble detector
 * (spinal.lib.com.eth.MacRxPreamble): hunting for the start frame delimiter
 * (0xD5), or inside a frame until a beat with `last`.
 *
 * Two bounds, each found by MacRxGlitchTest:
 *
 *  - RX_DV FALLING. MacRxPreamble enters a frame on an SFD even when that beat
 *    also carries `last`: a burst cut off on its SFD left it inside a frame
 *    across the gap, and the next good frame, preamble and all, was appended
 *    to it and lost with it. Here an SFD on a burst's last beat is passed with
 *    its data cleared, so the detector stays hunting.
 *
 *  - A MAXIMUM LENGTH, `maxFrameBytes` from the destination address to the FCS
 *    (1522: IEEE 802.3 clause 3.2.7, the longest frame with a VLAN tag). A
 *    burst RX_DV held past that used to fill the receive buffer and commit
 *    nothing until RX_DV fell -- uncounted while it lasted, then counted as a
 *    drop -- and a longer frame with a good FCS was delivered (EthDriver.receive
 *    then cut anything past Packet.MAX_BYTES, 1536, without a word). Here the
 *    beat that makes a frame too long is passed with `last` and `error`, so
 *    MacEth ends the frame there and counts one error, and the rest of that
 *    RX_DV burst is dropped until its `last`.
 *
 * `ready` is MacEth's: the PHY adapters ignore it, as before.
 */
case class MacRxFrameBound(dataWidth: Int, maxFrameBytes: Int) extends Component {
  require(8 % dataWidth == 0, "an SFD is a whole number of beats")

  val io = new Bundle {
    val input = slave(Stream(Fragment(PhyRx(dataWidth))))
    val output = master(Stream(Fragment(PhyRx(dataWidth))))
  }

  val sfdBeats = 8 / dataWidth
  val maxBeats = maxFrameBytes * 8 / dataWidth

  // MacRxPreamble's history: the beats it took before this one, newest first.
  // Registered on the same fire, from the same data, without an init, as there.
  val past = (1 until sfdBeats).scanLeft(io.output.payload.fragment.data -> io.output.valid) {
    case ((d, v), _) => RegNextWhen(d, io.output.fire) -> RegNextWhen(v, io.output.fire)
  }.tail
  val window = (io.input.data -> io.input.valid) +: past
  val sfd = window.map(_._2).andR && B(Cat(window.map(_._1).reverse)) === 0xD5

  val inFrame = RegInit(False) // MacRxPreamble is inside a frame
  val discard = RegInit(False) // a frame was cut at the bound: drop the rest of its burst
  val beats = Reg(UInt(log2Up(maxBeats + 1) bits)) init(0) // frame beats MacEth has taken

  val cut = inFrame && beats === maxBeats // this beat makes the frame too long

  io.output.valid := io.input.valid && !discard
  io.output.payload := io.input.payload
  io.input.ready := discard || io.output.ready

  when(!inFrame && sfd && io.input.last) {
    io.output.fragment.data := 0
  }
  when(cut) {
    io.output.last := True
    io.output.fragment.error := True
  }

  when(io.output.fire) {
    when(!inFrame) {
      when(sfd && !io.input.last) {
        inFrame := True
        beats := 0
      }
    } otherwise {
      beats := beats + 1
      when(io.output.last) {
        inFrame := False
      }
      when(cut && !io.input.last) {
        discard := True
      }
    }
  }
  when(discard && io.input.fire && io.input.last) {
    discard := False
  }
}

object MacRxFrameBound {
  /** The longest frame, destination address to FCS: IEEE 802.3 clause 3.2.7,
    * maxUntaggedFrameSize 1518 plus a 4-byte VLAN tag. */
  val MaxFrameBytes = 1522
}
