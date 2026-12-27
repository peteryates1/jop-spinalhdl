// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * Does what the debugger's commands say, and tells it when a core has halted
 * (status item 224). One for all the cores; each has its DebugStop.
 *
 * It takes a command, answers it, and takes the next. A core that has halted is told
 * between two answers. An answer's data goes out as it is fetched, a word at a time: at
 * 2 Mbaud a word takes 20 us.
 *
 * MEMORY is read and written on the shared bus, as one more core does, so the collector's
 * card table sees what is written. The caches of the cores do not, so they are told to
 * forget what they hold.
 *
 * @param stackWords The positions a core's stack has
 * @param memWords   The words of memory there are
 */
case class DebugController(
  config: DebugConfig,
  cpuCnt: Int,
  spWidth: Int,
  stackWords: Int,
  memWords: BigInt,
  bmbParameter: BmbParameter
) extends Component {
  import DebugMsgType._

  val io = new Bundle {
    val command = slave(Stream(DebugCommand()))
    val answer  = master(Stream(DebugAnswer()))
    val data    = master(Stream(Bits(8 bits)))
    /** It is going: the line is the program's again. */
    val leave   = out Bool()
    val cores   = Vec(master(DebugCorePort(spWidth)), cpuCnt)
    val bmb     = master(Bmb(bmbParameter))
  }

  object At extends SpinalEnum {
    val IDLE, DO, SAY, NEXT, REGISTER, STACK, MEMORY, MEMORY_ANSWER, PUSH, SETTLE, STORE, STORE_ANSWER = newElement()
  }
  object From extends SpinalEnum { val NOWHERE, INFO, REGISTERS, STACK, MEMORY = newElement() }

  val state  = Reg(At()) init(At.IDLE)
  val from   = Reg(From()) init(From.NOWHERE)
  val answer = Reg(DebugAnswer())
  /** The answer is to a command, not a word that a core has halted. */
  val asked  = Reg(Bool()) init(False)
  /** The bytes of it that are here, the first on top; and how many are still to go. */
  val word   = Reg(Bits(32 bits)) init(0)
  val have   = Reg(UInt(3 bits)) init(0)
  val left   = Reg(UInt(7 bits)) init(0)
  /** The next word's number; and its address. */
  val index  = Reg(UInt(4 bits)) init(0)
  val place  = Reg(UInt(32 bits)) init(0)
  val pause  = Reg(UInt(3 bits)) init(0)

  // ---- the command ----

  val command = io.command.payload
  val first   = Cat(command.data.take(4).reverse)
  val second  = Cat(command.data.slice(4, 8).reverse)
  val third   = Cat(command.data.drop(8).reverse)
  val core    = command.core.resize(log2Up(cpuCnt) max 1)
  val all     = command.core === ALL
  /** For a core there is, or for all of them, or it matters not. */
  val meant   = command.core < cpuCnt || all && (command.kind === HALT || command.kind === RESUME) ||
    command.kind === PING || command.kind === QUERY_INFO || command.kind === LEAVE

  private def of[T <: Data](what: DebugCorePort => T, which: UInt = core): T =
    if (cpuCnt == 1) what(io.cores(0)) else Vec(io.cores.map(what))(which)
  /** Halted, and with something to look at in it. */
  val halted = of(_.halted) && of(_.started)

  for (c <- io.cores) {
    c.halt := False
    c.go := False
    c.set := False
    c.clear := False
    c.forget := False
    c.read := False
    c.write := False
    c.how := DebugHow.Run
    c.kind := command.data(0).asUInt.resized
    c.data := Mux(command.kind === SET_BREAKPOINT, Cat(command.data.slice(1, 5).reverse),
      Mux(command.kind === WRITE_STACK, second, first))
    c.at := Mux(command.kind === CLEAR_BREAKPOINT, command.data(0).asUInt.resize(32), place).resized
    c.from := second.asUInt
    c.to := third.asUInt
    c.index := index
  }
  private def tell(what: DebugCorePort => Unit): Unit =
    for ((c, i) <- io.cores.zipWithIndex) when(command.core === i) { what(c) }

  // ---- the answer ----

  io.answer.valid := False
  io.answer.payload := answer
  io.data.valid := have =/= 0 && left =/= 0
  io.data.payload := word(31 downto 24)
  when(io.data.fire) {
    word := word |<< 8
    have := have - 1
    left := left - 1
  }
  io.command.ready := io.answer.fire && asked
  io.leave := io.answer.fire && asked && command.kind === LEAVE

  private def say(kind: Int, size: UInt, data: Bits, source: SpinalEnumElement[From.type] = From.NOWHERE,
      news: Option[UInt] = None): Unit = {
    answer.kind := kind
    answer.core := news.fold(command.core)(_.resize(8))
    answer.size := size.resized
    left := size.resized
    word := data.resizeLeft(32)
    have := (if (source == From.NOWHERE) U(4, 3 bits) else U(0, 3 bits))
    from := source
    index := 0
    asked := Bool(news.isEmpty)
    state := At.SAY
  }
  private def yes(): Unit = say(ACK, U(0), B(0, 8 bits))
  private def no(why: Int): Unit = say(NAK, U(1), B(why, 8 bits))

  private val info: Seq[Bits] = {
    val depth = stackWords min 0xffff
    val bytes = Seq(1, 1, cpuCnt, 2, 1, config.breakpoints, 3, 2, depth >> 8, depth & 0xff, 4, 4) ++
      (3 to 0 by -1).map(i => ((memWords >> 8 * i) & 0xff).toInt) ++ Seq(8, 2, 1, 1) ++
      (if (config.microcode) Seq(9, 1, 1) else Nil)
    bytes.grouped(4).map(b => B(b.padTo(4, 0).foldLeft(BigInt(0))((w, x) => w << 8 | x), 32 bits)).toSeq
  }
  private val infoSize = if (config.microcode) 23 else 20

  // ---- what a core has to say by itself ----

  val news = Vec(Reg(Bool()) init(False), cpuCnt)
  for (i <- 0 until cpuCnt) {
    when(io.cores(i).halted.rise(False)) { news(i) := True }
    // Let go before the debugger was told: then it is not halted any more.
    when(io.cores(i).go) { news(i) := False }
  }
  val whose = OHToUInt(OHMasking.first(news.asBits)).resize(log2Up(cpuCnt) max 1)

  // ---- the bus ----

  io.bmb.cmd.valid := False
  io.bmb.cmd.last := True
  io.bmb.cmd.fragment.opcode := Bmb.Cmd.Opcode.READ
  io.bmb.cmd.fragment.address := (place << 2).resized
  io.bmb.cmd.fragment.length := 3
  io.bmb.cmd.fragment.source := 0
  io.bmb.cmd.fragment.context := 0
  io.bmb.cmd.fragment.data := second
  io.bmb.cmd.fragment.mask := B"1111"
  io.bmb.rsp.ready := True

  // ---- the work ----

  /** How many words are asked for; an answer holds sixteen. */
  val count = Mux(second.asUInt > 16, U(16, 5 bits), second(4 downto 0).asUInt)
  private def within(words: BigInt): Bool =
    count =/= 0 && (first.asUInt +^ count) <= words

  /** The size of this kind's data; 15 for a kind there is not. */
  val size = UInt(4 bits)
  switch(command.kind) {
    is(PING, QUERY_INFO, LEAVE, HALT, RESUME, STEP_BYTECODE, QUERY_STATUS, READ_REGISTERS) { size := 0 }
    is(CLEAR_BREAKPOINT) { size := 1 }
    is(RUN_TO_FRAME) { size := Mux(command.size === 12, U(12, 4 bits), U(4, 4 bits)) }
    is(SET_BREAKPOINT) { size := 5 }
    is(READ_STACK, READ_MEMORY, WRITE_STACK, WRITE_MEMORY) { size := 8 }
    if (config.microcode) is(STEP_MICRO) { size := 0 }
    default { size := 15 }
  }
  val wantsHalted = command.kind(7 downto 5) === 0 && command.kind =/= HALT && command.kind =/= QUERY_STATUS
  val wantsRest   = command.kind(4) && wantsHalted

  switch(state) {
    is(At.IDLE) {
      when(news.asBits.orR) {
        val c = of(_.why, whose)
        val s = of(_.slot, whose)
        for (i <- 0 until cpuCnt) when(whose === i) { news(i) := False }
        say(HALTED, U(2), c.asBits.resize(8) ## Mux(c === DebugHaltReason.BREAKPOINT, s.asBits.resize(8), B(0xff, 8 bits)),
          news = Some(whose))
      }.elsewhen(io.command.valid) {
        place := first.asUInt
        state := At.DO
      }
    }

    is(At.DO) {
      when(size =/= command.size || !meant) {
        no(DebugNakCode.UNKNOWN)
      }.elsewhen(wantsHalted && !(all && command.kind === RESUME) && !Mux(command.kind === RESUME, of(_.halted), halted)) {
        no(DebugNakCode.NOT_HALTED)
      }.elsewhen(!wantsRest || of(_.rest)) {
        switch(command.kind) {
          is(PING) { say(PONG, U(0), B(0, 8 bits)) }
          is(QUERY_INFO) { say(TARGET_INFO, U(infoSize), B(0, 8 bits), From.INFO) }
          is(LEAVE) { yes() }
          is(HALT) {
            for (c <- io.cores) when(all) { c.halt := True }
            tell(_.halt := True)
            yes()
          }
          is(RESUME) {
            for (c <- io.cores) when(all && c.halted) { c.go := True }
            tell(_.go := True)
            yes()
          }
          is(STEP_BYTECODE) {
            tell { c => c.how := DebugHow.Bytecode; c.go := True }
            yes()
          }
          is(RUN_TO_FRAME) {
            when(first.asUInt >> spWidth =/= 0) { no(DebugNakCode.INVALID_ADDR) }.otherwise {
              tell { c => c.how := Mux(command.size === 12, U(DebugHow.Into, 3 bits), U(DebugHow.ToFrame, 3 bits)); c.go := True }
              yes()
            }
          }
          if (config.microcode) is(STEP_MICRO) {
            tell { c => c.how := DebugHow.Microcode; c.go := True }
            yes()
          }
          is(QUERY_STATUS) {
            say(STATUS, U(2), B(0, 6 bits) ## !of(_.started) ## of(_.halted) ## of(_.why).asBits.resize(8))
          }
          is(SET_BREAKPOINT) {
            val kind = command.data(0)
            val none = Cat(command.data.slice(1, 5)) === 0
            when(kind =/= DebugKind.Memory && (if (config.microcode) kind.asUInt > DebugKind.Memory else True) || none && kind === DebugKind.Memory) {
              no(DebugNakCode.INVALID_ADDR)
            }.elsewhen(!of(_.room)) {
              no(DebugNakCode.NO_FREE_SLOTS)
            }.otherwise {
              tell(_.set := True)
              say(ACK, U(1), of(_.next).asBits.resize(8))
            }
          }
          is(CLEAR_BREAKPOINT) {
            val slot = command.data(0).asUInt
            when(slot > 7 || !of(_.used)(slot.resize(3))) { no(DebugNakCode.INVALID_SLOT) }.otherwise {
              tell(_.clear := True)
              yes()
            }
          }
          is(READ_REGISTERS) { say(REGISTERS, U(64), B(0, 8 bits), From.REGISTERS) }
          is(READ_STACK) {
            when(within(stackWords)) { say(STACK_DATA, count << 2, B(0, 8 bits), From.STACK) }.otherwise { no(DebugNakCode.INVALID_ADDR) }
          }
          is(READ_MEMORY) {
            when(within(memWords)) { say(MEMORY_DATA, count << 2, B(0, 8 bits), From.MEMORY) }.otherwise { no(DebugNakCode.INVALID_ADDR) }
          }
          is(WRITE_STACK) {
            // Its two top words are in registers, where nothing a debugger may change is.
            when(first.asUInt >> spWidth =/= 0 || !of(_.inRam)) { no(DebugNakCode.INVALID_ADDR) }.otherwise { state := At.PUSH }
          }
          is(WRITE_MEMORY) {
            when(first.asUInt >= memWords) { no(DebugNakCode.INVALID_ADDR) }.otherwise { state := At.STORE }
          }
          default { no(DebugNakCode.UNKNOWN) }
        }
      }
    }

    is(At.SAY) {
      io.answer.valid := True
      when(have === 0 && left =/= 0) { state := At.NEXT }
      when(io.answer.fire) { state := At.IDLE }
    }

    is(At.NEXT) {
      io.answer.valid := True
      pause := 2
      switch(from) {
        is(From.INFO) {
          word := Vec(info ++ Seq.fill(8 - info.size)(B(0, 32 bits)))(index(2 downto 0))
          have := 4
          index := index + 1
          state := At.SAY
        }
        is(From.REGISTERS) { state := At.REGISTER }
        is(From.STACK) { state := At.STACK }
        default { state := At.MEMORY }
      }
    }

    is(At.REGISTER) {
      io.answer.valid := True
      pause := pause - 1
      when(pause === 0) {
        word := of(_.shown)
        have := 4
        index := index + 1
        state := At.SAY
      }
    }

    is(At.STACK) {
      io.answer.valid := True
      tell(_.read := True)
      when(of(_.done)) {
        word := of(_.word)
        have := 4
        place := place + 1
        state := At.SAY
      }
    }

    is(At.MEMORY) {
      io.answer.valid := True
      io.bmb.cmd.valid := True
      when(io.bmb.cmd.ready) { state := At.MEMORY_ANSWER }
    }

    is(At.MEMORY_ANSWER) {
      io.answer.valid := True
      when(io.bmb.rsp.valid) {
        word := io.bmb.rsp.fragment.data
        have := 4
        place := place + 1
        state := At.SAY
      }
    }

    is(At.PUSH) {
      tell(_.write := True)
      pause := 7
      when(of(_.done)) { state := At.SETTLE }
    }

    is(At.SETTLE) {
      // It lands a cycle later, or goes out to memory if it is in none of the banks.
      when(pause =/= 0) { pause := pause - 1 }.elsewhen(of(_.rest)) { yes() }
    }

    is(At.STORE) {
      io.bmb.cmd.valid := True
      io.bmb.cmd.fragment.opcode := Bmb.Cmd.Opcode.WRITE
      when(io.bmb.cmd.ready) { state := At.STORE_ANSWER }
    }

    is(At.STORE_ANSWER) {
      when(io.bmb.rsp.valid) {
        io.cores.foreach(_.forget := True)
        yes()
      }
    }
  }
}
