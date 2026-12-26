// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._
import spinal.lib.bus.tilelink
import spinal.lib.memory.sdram.sdr.SdramInterface

import hw.{MemoryDevice, MemoryType, SystemAssembly}

/**
 * An SDR SDRAM chip behind a TileLink bus (status item 220, step 3.6, part 4):
 * the controller for the chip's width, and in front of it what lets a master
 * write bytes and bursts (WholeWords) and take its answers when it likes
 * (ResponseRoom).
 *
 * It has its own way from TileLink to BMB because the library's, TilelinkToBmb
 * in SpinalHDL 1.12.2, drops the byte mask: its line is commented out there, so
 * a byte store would write a whole word on any board.
 *
 * @param chip      the memory, by its table (SdramDeviceInfo)
 * @param byteMasks whether the board wires the chip's DQM pins
 *                  (SystemAssembly.sdramByteMasks)
 */
class TilelinkSdram(p: tilelink.BusParameter, val chip: MemoryDevice, val byteMasks: Boolean) extends Component {
  require(p.dataWidth == 32, s"the SDRAM controllers have a 32-bit bus, not ${p.dataWidth}")
  require(!p.withBCE, "a cached bus needs a coherent hub in front of memory")

  private val layout = SdramDeviceInfo.layoutFor(chip)
  val io = new Bundle {
    val bus = slave(tilelink.Bus(p))
    val sdram = master(SdramInterface(layout))
  }

  private val sizeBits = widthOf(io.bus.a.size)
  private val bmb = Bmb(BmbParameter(
    BmbAccessParameter(addressWidth = p.addressWidth, dataWidth = 32).addSources(1 << p.sourceWidth, BmbSourceParameter(
      contextWidth = sizeBits + 1, lengthWidth = log2Up(p.sizeBytes) max 2,
      alignment = BmbParameter.BurstAlignement.BYTE, canMask = true)),
    BmbInvalidationParameter()))

  private val a = io.bus.a
  private val isWrite = a.opcode =/= tilelink.Opcode.A.GET
  bmb.cmd.arbitrationFrom(a)
  bmb.cmd.last := !isWrite || a.isLast()
  bmb.cmd.source := a.source
  bmb.cmd.opcode := isWrite.asBits
  private val length = ((U(1, widthOf(bmb.cmd.length) + 1 bits) |<< a.size) - 1).resize(widthOf(bmb.cmd.length))
  // SpinalHDL's TileLink moves the address on with each beat of a write; BMB
  // gives a transaction one address, its first. TileLink aligns it to its size.
  bmb.cmd.address := a.address & ~length.resize(p.addressWidth)
  bmb.cmd.length := length
  bmb.cmd.data := a.data
  bmb.cmd.mask := a.mask
  bmb.cmd.context := a.size ## isWrite

  private val d = io.bus.d
  d.arbitrationFrom(bmb.rsp)
  d.opcode := bmb.rsp.context(0).mux(tilelink.Opcode.D.ACCESS_ACK, tilelink.Opcode.D.ACCESS_ACK_DATA)
  d.param := 0
  d.source := bmb.rsp.source
  d.sink := 0
  d.size := bmb.rsp.context(sizeBits downto 1).asUInt
  d.denied := False
  d.corrupt := False
  d.data := bmb.rsp.data

  val words = WholeWords(bmb.p, byteMasks)
  words.io.input << bmb

  private val controllerBus = words.io.output.p
  // Two bursts' worth, so one can be on its way while another is taken.
  private val room = ResponseRoom(controllerBus, 2 * controllerBus.access.transferBeatCount max 8)
  room.io.input << words.io.output
  val controller: Component with SdramBridge = layout.dataWidth match {
    case 16 => BmbSdramCtrl32(controllerBus, layout, SdramDeviceInfo.timingFor(chip), chip.casLatency)
    case 32 => BmbSdramCtrlWide(controllerBus, layout, SdramDeviceInfo.timingFor(chip), chip.casLatency)
    case w  => throw new IllegalArgumentException(s"no controller for a $w-bit SDR SDRAM (${chip.name})")
  }
  controller.bmbPort << room.io.output
  controller.sdramPort <> io.sdram
  controller.fillPort.cmd := False
  controller.fillPort.start := 0
  controller.fillPort.end := 0
  controller.fillPort.value := 0
}

object TilelinkSdram {
  /** The SDR SDRAM of `assembly`: its chip, and whether its board wires the
    * chip's byte masks. Prefer this to stating either. */
  def on(p: tilelink.BusParameter, assembly: SystemAssembly): TilelinkSdram =
    new TilelinkSdram(p, chipOf(assembly), assembly.sdramByteMasks)

  def chipOf(assembly: SystemAssembly): MemoryDevice =
    assembly.memoryDevices.map(_._2).find(_.memType == MemoryType.SDRAM_SDR).getOrElse(
      throw new IllegalArgumentException(s"${assembly.name} has no SDR SDRAM"))
}
