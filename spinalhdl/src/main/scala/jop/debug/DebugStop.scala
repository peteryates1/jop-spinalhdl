// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import spinal.core._
import spinal.lib._

/** How a halted core is told to go on: DebugCorePort.how, with `go`. */
object DebugHow {
  val Run        = 0
  val Bytecode   = 1
  /** Until VP is at `data` or below: back in that frame, or further out. */
  val ToFrame    = 2
  /** The same, or at the start of a method whose code is between `from` and `to`. */
  val Into       = 3
  /** One microinstruction, and on to the next `wait`. */
  val Microcode  = 4
}

/** What a breakpoint's number is an address of; the protocol's types. */
object DebugKind {
  /** Of a microinstruction. */
  val Microcode = 0
  /** Of a byte of the method cache. */
  val Cache     = 1
  /** Of a bytecode in memory, in bytes. */
  val Memory    = 2
}

/** Between the debug controller and one core. `halt`, `go`, `set`, `clear` and `forget`
  * are pulses; `at` and `data` go with them. */
case class DebugCorePort(spWidth: Int) extends Bundle with IMasterSlave {
  val halt, go, set, clear = Bool()
  val how    = UInt(3 bits)
  val kind   = UInt(2 bits)
  val data   = Bits(32 bits)
  /** In words of memory, with `go`. */
  val from, to = UInt(32 bits)
  /** A word of the stack, by its position; or a breakpoint's slot, to clear. */
  val at     = UInt(spWidth bits)
  /** Held until `done`. */
  val read, write = Bool()
  /** Memory was written behind the caches. */
  val forget = Bool()
  /** The register `shown` is, a cycle later. */
  val index  = UInt(4 bits)

  /** It has halted and it was said why; and it is still so, now. */
  val halted, started, rest = Bool()
  val why    = UInt(2 bits)
  val slot   = UInt(3 bits)
  val room   = Bool()
  val next   = UInt(3 bits)
  val used   = Bits(8 bits)
  val shown  = Bits(32 bits)
  val word   = Bits(32 bits)
  val done   = Bool()
  /** `at` is not one of the two words that are in registers. */
  val inRam  = Bool()

  override def asMaster(): Unit = {
    out(halt, go, set, clear, how, kind, data, from, to, at, read, write, forget, index)
    in(halted, started, rest, why, slot, room, next, used, shown, word, done, inRam)
  }
}

/** Between DebugStop and the pipeline. */
case class DebugPipelinePort(spWidth: Int) extends Bundle with IMasterSlave {
  /** Stop at this fetch, if there is one: BytecodeFetchStage dispatches `sys_gcstop`. */
  val stop     = Bool()
  /** The core has just been let go: no interrupt before its bytecode. */
  val first    = Bool()
  /** A fetch that stopped here, and one that took its bytecode. */
  val stopped, bytecode = Bool()

  val at       = UInt(spWidth bits)
  val read, write = Bool()
  val data     = Bits(32 bits)
  val word     = Bits(32 bits)
  val done     = Bool()

  override def asMaster(): Unit = {
    out(stop, first, at, read, write, data)
    in(stopped, bytecode, word, done)
  }
}

/**
 * Stops one core for the debugger, between two bytecodes (status item 224, step 5.6).
 *
 * THE STOP is the collector's (item 165): the fetch that should stop dispatches
 * `sys_gcstop` in place of its bytecode, which waits, and `jpc` stays on that bytecode.
 * `hold` keeps it waiting. Everything before it is finished then: the stack is as the
 * bytecode left it, with its two top words in A and B.
 *
 * A CORE THAT WAITS FOR A LOCK reaches no fetch while the one that has it is halted too.
 * So one that is asked to halt while it waits like that is frozen where it waits, inside
 * monitorenter. Its frame and its variables are right there, which is all a debugger asks
 * of it.
 *
 * A COLLECTION ENDS FIRST. It holds the other cores at whatever `wait` they come to, in
 * the middle of a call as well, where there is no frame to show. So once they are all
 * stopped nobody halts before the core that collects has let them go. Until then they do
 * as ever: one of them can have a lock and be halted, and it would never come to that.
 *
 * A BREAKPOINT IS AN ADDRESS IN MEMORY, of a bytecode. `jpc` is a position in the method
 * cache, where another method may be a moment later. So each breakpoint has its position
 * worked out anew when the method changes: `address - start of the method + where the
 * cache has it`, and one out of reach fits no `jpc`. That takes three cycles, and the
 * shortest way from a method's lookup to its first fetch is a dozen
 * (`stbcrd` to `nxt` in jvm_call.inc); every simulation holds it to that.
 */
case class DebugStop(
  config: DebugConfig,
  pcWidth: Int,
  jpcWidth: Int,
  spWidth: Int,
  addressWidth: Int
) extends Component {
  private val slots = config.breakpoints

  val io = new Bundle {
    val port = slave(DebugCorePort(spWidth))
    val pipe = master(DebugPipelinePort(spWidth))
    val pc   = in UInt(pcWidth bits)
    val jpc  = in UInt(jpcWidth + 1 bits)
    val sp, vp = in UInt(spWidth bits)
    val a, b = in Bits(32 bits)
    /** The method that runs: its code in memory, in words, and in the cache, in bytes. */
    val method = in UInt(addressWidth bits)
    val cached = in UInt(jpcWidth bits)
    /** What only a debugger of the microcode asks for: registers 6 to 14. */
    val inner = config.microcode generate in(Vec(Bits(32 bits), 9))
    /** The lock manager holds this core. */
    val locked = in Bool()
    /** A core collects, and has all the others stopped. */
    val collecting = in Bool()
    /** It is on a `wait` with nothing of its own on the way (Sys.coreStopped). */
    val stopped = in Bool()
    val hold = out Bool()
  }

  // ---- where the core is ----

  private val byteWidth = addressWidth + 2
  /** What to add to a position in the cache, for the address in memory. */
  val base = RegNext((io.method << 2) - io.cached.resize(byteWidth)) init(0)
  val address = base + io.jpc.resize(byteWidth)

  if (GenerationFlags.simulation) assert(
    !(io.pipe.stopped || io.pipe.bytecode) || base === (io.method << 2) - io.cached.resize(byteWidth) && base === RegNext(base),
    "a bytecode was fetched before its method's breakpoints were in their places", FAILURE)

  // ---- breakpoints ----

  val used    = Vec(Reg(Bool()) init(False), slots)
  val kind    = config.microcode generate Vec(Reg(UInt(2 bits)) init(0), slots)
  val target  = Vec(Reg(UInt(byteWidth bits)) init(0), slots)
  val hits = for (i <- 0 until slots) yield {
    // Where jpc has to be, and whether it can be at all.
    val place = if (config.microcode) Mux(kind(i) === DebugKind.Memory, target(i) - base, target(i)) else target(i) - base
    val near  = RegNext(place(jpcWidth downto 0)) init(0)
    val reach = RegNext((place >> (jpcWidth + 1)) === 0) init(False)
    if (config.microcode) used(i) && reach && near === io.jpc && kind(i) =/= DebugKind.Microcode
    else used(i) && reach && near === io.jpc
  }
  val hit = hits.reduce(_ || _)
  io.port.room := !used.asBits.andR
  io.port.next := OHToUInt(OHMasking.first(~used.asBits)).resized
  io.port.used := used.asBits.resized
  when(io.port.set) {
    used(io.port.next.resized) := True
    if (config.microcode) kind(io.port.next.resized) := io.port.kind
    target(io.port.next.resized) := io.port.data.asUInt.resized
  }
  when(io.port.clear) { used(io.port.at.resized) := False }

  // ---- running and halted ----

  // Until it is let go again, which sets them all: asked to halt; to do one bytecode; to
  // come back to a frame, or into a method whose code is in a range.
  val asked    = Reg(Bool()) init(False)
  val stepping = Reg(Bool()) init(False)
  val framed   = Reg(Bool()) init(False)
  val frame    = Reg(UInt(spWidth bits)) init(0)
  val into     = Reg(Bool()) init(False)
  val from, to = Reg(UInt(addressWidth bits)) init(0)
  val inside   = RegNext(io.method >= from && io.method < to) init(False)
  val begins   = into && inside && io.jpc === io.cached.resize(jpcWidth + 1)
  /** Let go, and still to do the bytecode it was halted at: breakpoint or not. */
  val first    = Reg(Bool()) init(False)
  /** Frozen; at a fetch, or inside a bytecode. */
  val held     = Reg(Bool()) init(False)
  val atFetch  = Reg(Bool()) init(False)
  /** The debugger has been told. */
  val halted   = Reg(Bool()) init(False)
  val started  = Reg(Bool()) init(False)
  val why      = Reg(UInt(2 bits)) init(DebugHaltReason.RESET)
  val slot     = Reg(UInt(3 bits)) init(0)

  val asks = asked && !io.collecting
  io.pipe.stop := asks || !first && (hit || stepping || framed && (io.vp <= frame || begins))
  io.pipe.first := first
  io.hold := held

  when(io.pipe.stopped || io.pipe.bytecode) { started := True }
  when(io.pipe.bytecode) { first := False }
  private def stopHere(because: UInt): Unit = {
    held := True
    why := because
    slot := OHToUInt(OHMasking.first(Vec(hits).asBits)).resized
  }
  // At a fetch. The collector's stop comes here as well, and is not the debugger's.
  when(io.pipe.stopped && io.pipe.stop) {
    atFetch := True
    stopHere(Mux(asks, U(DebugHaltReason.MANUAL, 2 bits), Mux(hit, U(DebugHaltReason.BREAKPOINT, 2 bits), U(DebugHaltReason.STEP, 2 bits))))
  }
  // Waiting for a lock. `locked` holds it in this cycle and `held` from the next.
  when(asks && !held && io.locked && io.stopped) {
    atFetch := False
    stopHere(U(DebugHaltReason.MANUAL, 2 bits))
  }
  if (config.microcode) {
    // Inside a bytecode: at the next `wait` after the one microinstruction, or after the
    // one there is a breakpoint on.
    val micro = Reg(Bool()) init(False)
    val from  = RegNextWhen(io.pc, io.port.go)
    val at    = (0 until slots).map(i => used(i) && kind(i) === DebugKind.Microcode && target(i)(pcWidth - 1 downto 0) === io.pc)
    val on    = Vec(at).asBits.orR && !first
    when(micro && io.pc =/= from || on && !held) {
      micro := False
      atFetch := False
      stopHere(Mux(micro, U(DebugHaltReason.STEP, 2 bits), U(DebugHaltReason.BREAKPOINT, 2 bits)))
      when(!micro) { slot := OHToUInt(OHMasking.first(Vec(at).asBits)).resized }
    }
    when(io.port.go && io.port.how === DebugHow.Microcode) { micro := True }
  }

  // A core that has not started halts at once: `asked` stays, and stops it at its first
  // bytecode if another core starts it meanwhile.
  val rest = held && io.stopped
  io.port.rest := RegNext(rest) init(False)
  when(rest || asked && !started) { halted := True }
  when(io.port.halt) {
    asked := True
    when(!started) { why := DebugHaltReason.MANUAL }
  }
  when(io.port.go) {
    halted := False
    held := False
    asked := False
    first := !held || atFetch
    stepping := io.port.how === DebugHow.Bytecode
    framed := io.port.how === DebugHow.ToFrame || io.port.how === DebugHow.Into
    into := io.port.how === DebugHow.Into
    from := io.port.from.resized
    to := io.port.to.resized
    frame := io.port.data.asUInt.resized
  }
  io.port.halted := halted
  io.port.started := started
  io.port.why := why
  io.port.slot := slot

  // ---- what it holds ----

  private def none = B(0, 32 bits)
  io.port.shown := RegNext(Vec(
    Seq(if (config.microcode) io.pc.asBits.resize(32) else none, io.jpc.asBits.resize(32), io.a, io.b,
      io.sp.asBits.resize(32), io.vp.asBits.resize(32)) ++
      (if (config.microcode) io.inner.toSeq else Seq.fill(9)(none)) :+ address.asBits.resize(32))(io.port.index))

  io.pipe.at := io.port.at
  io.pipe.read := io.port.read
  io.pipe.write := io.port.write
  io.pipe.data := io.port.data
  io.port.word := io.pipe.word
  io.port.done := io.pipe.done
  io.port.inRam := io.port.at <= io.sp
}
