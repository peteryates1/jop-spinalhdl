// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import spinal.core._
import spinal.lib._

/** The messages, docs/architecture/serial-remote-debug.md; the simulator's end of them is
  * com.jopdesign.tools.DebugPort. */
object DebugMsgType {
  def SYNC             = 0xA5

  def HALT             = 0x01
  def RESUME           = 0x02
  def STEP_MICRO       = 0x03
  def STEP_BYTECODE    = 0x04
  def QUERY_STATUS     = 0x06
  def RUN_TO_FRAME     = 0x07
  def READ_REGISTERS   = 0x10
  def READ_STACK       = 0x11
  def READ_MEMORY      = 0x12
  def WRITE_MEMORY     = 0x14
  def WRITE_STACK      = 0x16
  def SET_BREAKPOINT   = 0x20
  def CLEAR_BREAKPOINT = 0x21
  def PING             = 0xF0
  def QUERY_INFO       = 0xF1
  def LEAVE            = 0xF2

  def ACK              = 0x80
  def NAK              = 0x81
  def REGISTERS        = 0x82
  def STACK_DATA       = 0x83
  def MEMORY_DATA      = 0x84
  def STATUS           = 0x85
  def TARGET_INFO      = 0x87
  def PONG             = 0x88

  /** These two come by themselves. */
  def HALTED           = 0xC0
  def CONSOLE          = 0xC1

  /** In place of a core: every one. */
  def ALL              = 0xFF
}

object DebugNakCode {
  def NOT_HALTED      = 0x01
  def NO_FREE_SLOTS   = 0x02
  def INVALID_ADDR    = 0x04
  def INVALID_SLOT    = 0x05
  def UNKNOWN         = 0xFF
}

object DebugHaltReason {
  def MANUAL          = 0x00
  def BREAKPOINT      = 0x01
  def STEP            = 0x02
  def RESET           = 0x03
}

case class DebugCommand() extends Bundle {
  val kind = Bits(8 bits)
  val core = UInt(8 bits)
  val size = UInt(4 bits)
  /** In the order they came. */
  val data = Vec(Bits(8 bits), 12)
}

case class DebugAnswer() extends Bundle {
  val kind = Bits(8 bits)
  val core = UInt(8 bits)
  val size = UInt(7 bits)
}

/**
 * Bytes to commands, and answers to bytes. A frame is A5, the kind, the size in two
 * bytes, the core, the data, and a CRC-8/MAXIM of all but the A5.
 *
 * One that is damaged is dropped, and one that is longer than any command at once: the
 * bytes it speaks of would be the next commands.
 */
case class DebugProtocol() extends Component {
  val io = new Bundle {
    val transport = slave(DebugTransport())
    /** The line is the debugger's. Without, what the program prints is not put in frames,
      * and an answer waits at its first byte. */
    val active    = in Bool()
    /** The debugger has just come: a command that was cut short is not waited for. */
    val enter     = in Bool()
    val command   = master(Stream(DebugCommand()))
    /** Taken when its frame has gone. */
    val answer    = slave(Stream(DebugAnswer()))
    val data      = slave(Stream(Bits(8 bits)))
    /** What the program prints, sent as frames of its own between the answers; and how
      * many bytes of it there are. */
    val console   = slave(Stream(Bits(8 bits)))
    val waiting   = in UInt(5 bits)
    /** Between two frames. */
    val idle      = out Bool()
  }

  // ---- receiving ----

  object Rx extends SpinalEnum { val SYNC, KIND, SIZE_HIGH, SIZE, CORE, DATA, CRC = newElement() }
  val rx      = Reg(Rx()) init(Rx.SYNC)
  val command = Reg(DebugCommand())
  val got     = Reg(UInt(4 bits)) init(0)
  val whole   = Reg(Bool()) init(False)
  val rxCrc   = Crc8Maxim()

  io.command.valid := whole
  io.command.payload := command
  when(io.command.ready) { whole := False }

  val heard = io.transport.rxByte
  heard.ready := True
  rxCrc.io.clear := rx === Rx.SYNC
  rxCrc.io.enable := heard.valid && rx =/= Rx.SYNC && rx =/= Rx.CRC
  rxCrc.io.data := heard.payload
  when(heard.valid) {
    switch(rx) {
      is(Rx.SYNC) { when(heard.payload === DebugMsgType.SYNC) { rx := Rx.KIND } }
      is(Rx.KIND) { command.kind := heard.payload; rx := Rx.SIZE_HIGH }
      is(Rx.SIZE_HIGH) { rx := Mux(heard.payload === 0, Rx.SIZE(), Rx.SYNC()) }
      is(Rx.SIZE) {
        command.size := heard.payload.asUInt.resized
        rx := Mux(heard.payload.asUInt <= 12, Rx.CORE(), Rx.SYNC())
      }
      is(Rx.CORE) {
        command.core := heard.payload.asUInt
        got := 0
        rx := Mux(command.size === 0, Rx.CRC(), Rx.DATA())
      }
      is(Rx.DATA) {
        command.data(got.resized) := heard.payload
        got := got + 1
        when(got + 1 === command.size) { rx := Rx.CRC }
      }
      is(Rx.CRC) {
        when(heard.payload === rxCrc.io.crc) { whole := True }
        rx := Rx.SYNC
      }
    }
  }
  when(io.enter) { rx := Rx.SYNC }

  // ---- sending ----

  object Tx extends SpinalEnum { val IDLE, SYNC, KIND, SIZE_HIGH, SIZE, CORE, DATA, CRC = newElement() }
  val tx      = Reg(Tx()) init(Tx.IDLE)
  /** This frame is the program's. */
  val prints  = Reg(Bool()) init(False)
  val left    = Reg(UInt(7 bits)) init(0)
  val txCrc   = Crc8Maxim()

  io.idle := tx === Tx.IDLE
  io.answer.ready := False
  io.data.ready := False
  io.console.ready := False

  val said = io.transport.txByte
  val data = Mux(prints, io.console.payload, io.data.payload)
  said.valid := tx =/= Tx.IDLE && (tx =/= Tx.DATA || Mux(prints, io.console.valid, io.data.valid))
  said.payload := tx.mux(
    Tx.KIND -> Mux(prints, B(DebugMsgType.CONSOLE, 8 bits), io.answer.kind),
    Tx.SIZE_HIGH -> B(0, 8 bits),
    Tx.SIZE -> left.asBits.resize(8),
    Tx.CORE -> Mux(prints, B(0, 8 bits), io.answer.core.asBits),
    Tx.DATA -> data,
    Tx.CRC -> txCrc.io.crc,
    default -> B(DebugMsgType.SYNC, 8 bits))
  txCrc.io.clear := tx === Tx.SYNC
  txCrc.io.enable := said.fire && tx =/= Tx.SYNC && tx =/= Tx.CRC
  txCrc.io.data := said.payload

  when(tx === Tx.IDLE) {
    when(io.answer.valid) {
      prints := False
      left := io.answer.size
      tx := Tx.SYNC
    }.elsewhen(io.active && io.waiting =/= 0) {
      prints := True
      left := Mux(io.waiting > 16, U(16, 5 bits), io.waiting).resized
      tx := Tx.SYNC
    }
  }.elsewhen(said.fire) {
    switch(tx) {
      is(Tx.SYNC) { tx := Tx.KIND }
      is(Tx.KIND) { tx := Tx.SIZE_HIGH }
      is(Tx.SIZE_HIGH) { tx := Tx.SIZE }
      is(Tx.SIZE) { tx := Tx.CORE }
      is(Tx.CORE) { tx := Mux(left === 0, Tx.CRC(), Tx.DATA()) }
      is(Tx.DATA) {
        io.console.ready := prints
        io.data.ready := !prints
        left := left - 1
        when(left === 1) { tx := Tx.CRC }
      }
      is(Tx.CRC) {
        io.answer.ready := !prints
        tx := Tx.IDLE
      }
    }
  }
}
