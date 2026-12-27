// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import scala.collection.mutable

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

import jop.system.JopDebugHarness
import jop.utils.{JopFileLoader, JopSimDefaults, SimApp}

/**
 * The debug protocol, message by message, on JOP with two cores: what it refuses and
 * why, which no debugger that behaves gets to see, and what is for debugging microcode.
 * check-debug.py --rtl holds whole sessions with the same harness.
 */
class DebugProtocolTest extends AnyFunSuite {
  import DebugMsgType._
  import DebugNakCode._

  private val image = SimApp.jop("Smallest", "HelloWorld")
  private lazy val words = JopFileLoader.loadJopFile(image).words
  private lazy val compiled = JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz)))
    .compile(JopDebugHarness(cpuCnt = 2, debug = DebugConfig(breakpoints = 3, console = false, microcode = true)))

  private class Line(dut: JopDebugHarness) {
    private val bytes = mutable.ArrayBuffer[Int]()
    /** All that has come, in order. */
    val frames = mutable.ArrayBuffer[(Int, Int, Seq[Int])]()

    dut.io.rxValid #= false
    dut.io.rxData #= 0
    dut.load(image)
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling(2)

    def tick(): Unit = {
      dut.clockDomain.waitSampling()
      if (dut.io.txValid.toBoolean) {
        bytes += dut.io.txData.toInt
        if (bytes.size > 3 && bytes.size == 6 + bytes(3)) {
          val Seq((kind, data)) = DebugFrame.read(bytes.toSeq)
          frames += ((kind, bytes(4), data))
          bytes.clear()
        }
      }
    }

    private def next(what: String, want: ((Int, Int, Seq[Int])) => Boolean): (Int, Int, Seq[Int]) = {
      var n = 0
      while (!frames.exists(want)) { tick(); n += 1; assert(n < 200000, s"no $what") }
      val f = frames.find(want).get
      frames -= f
      f
    }

    def ask(kind: Int, core: Int, data: Int*): (Int, Seq[Int]) = {
      for (b <- DebugFrame(kind, core, data: _*)) {
        dut.io.rxValid #= true
        dut.io.rxData #= b
        tick()
      }
      dut.io.rxValid #= false
      val (k, c, d) = next(f"answer to $kind%02x", _._1 != HALTED)
      assert(c == core, "it answers for another core")
      (k, d)
    }

    /** That this core has halted: why, and which breakpoint. */
    def halted(core: Int): (Int, Int) = { val d = next(s"halt of core $core", f => f._1 == HALTED && f._2 == core)._3; (d(0), d(1)) }

    def refused(why: Int)(kind: Int, core: Int, data: Int*): Unit =
      assert(ask(kind, core, data: _*) == ((NAK, Seq(why))), f"to $kind%02x for core $core with $data")

    def yes(kind: Int, core: Int, data: Int*): Unit = assert(ask(kind, core, data: _*) == ((ACK, Nil)), f"to $kind%02x")

    def registers(): Seq[Long] = {
      val (k, d) = ask(READ_REGISTERS, 0)
      assert(k == REGISTERS && d.size == 64)
      ints(d)
    }

    /** Halted before their first bytecodes, and core 0 at its own. */
    def begin(): Unit = {
      yes(HALT, ALL)
      assert(halted(0) == ((0, 0xff)) && halted(1) == ((0, 0xff)))
      while (ask(QUERY_STATUS, 0)._2.head == 3) {}
      assert(ask(QUERY_STATUS, 0) == ((STATUS, Seq(1, 0))))
    }
  }

  private def ints(bytes: Seq[Int]): Seq[Long] = bytes.grouped(4).map(_.foldLeft(0L)((w, b) => w << 8 | b)).toSeq
  private def word(w: Long): Seq[Int] = (3 to 0 by -1).map(i => (w >> 8 * i & 0xff).toInt)

  private def line(name: String)(body: (Line, JopDebugHarness) => Unit): Unit =
    test(name)(compiled.doSim(name) { dut => SimTimeout(40000000); body(new Line(dut), dut) })

  line("it says what it is") { (l, dut) =>
    assert(l.ask(PING, 0) == ((PONG, Nil)))
    val depth = dut.config.stackConfig.words
    assert(l.ask(QUERY_INFO, 0) == ((TARGET_INFO,
      Seq(1, 1, 2, 2, 1, 3, 3, 2, depth >> 8, depth & 0xff, 4, 4) ++ word(dut.memSize / 4) ++ Seq(8, 2, 1, 1, 9, 1, 1))))
  }

  line("it refuses, and says why") { (l, dut) =>
    l.refused(UNKNOWN)(0x30, 0)
    l.refused(UNKNOWN)(HALT, 2)
    l.refused(UNKNOWN)(QUERY_STATUS, 2)
    l.refused(UNKNOWN)(QUERY_STATUS, ALL)
    l.refused(UNKNOWN)(READ_MEMORY, 0, 0, 0, 0, 0)
    l.refused(UNKNOWN)(STEP_BYTECODE, 0, 1)
    l.refused(NOT_HALTED)(RESUME, 0)
    l.refused(NOT_HALTED)(STEP_BYTECODE, 0)
    l.refused(NOT_HALTED)(READ_REGISTERS, 0)
    l.refused(NOT_HALTED)(WRITE_MEMORY, 0, 0, 0, 0, 1, 0, 0, 0, 0)
    l.begin()
    // Core 1 waits for core 0 to start it: halted, and nothing to see.
    assert(l.ask(QUERY_STATUS, 1) == ((STATUS, Seq(3, 0))))
    l.refused(NOT_HALTED)(READ_REGISTERS, 1)
    l.refused(NOT_HALTED)(STEP_BYTECODE, 1)

    l.refused(INVALID_ADDR)(SET_BREAKPOINT, 0, 2, 0, 0, 0, 0)
    l.refused(INVALID_ADDR)(SET_BREAKPOINT, 0, 3, 0, 0, 1, 0)
    for (slot <- 0 until 3) assert(l.ask(SET_BREAKPOINT, 0, 2, 0, 1, 0, slot) == ((ACK, Seq(slot))))
    l.refused(NO_FREE_SLOTS)(SET_BREAKPOINT, 0, 2, 0, 1, 0, 9)
    assert(l.ask(SET_BREAKPOINT, 1, 2, 0, 1, 0, 0) == ((ACK, Seq(0))), "core 1 has breakpoints of its own")
    l.yes(CLEAR_BREAKPOINT, 0, 1)
    l.refused(INVALID_SLOT)(CLEAR_BREAKPOINT, 0, 1)
    l.refused(INVALID_SLOT)(CLEAR_BREAKPOINT, 0, 3)
    l.refused(INVALID_SLOT)(CLEAR_BREAKPOINT, 0, 8)
    assert(l.ask(SET_BREAKPOINT, 0, 2, 0, 1, 0, 9) == ((ACK, Seq(1))), "the one that was cleared is free")

    val memory = dut.memSize / 4
    val stack = dut.config.stackConfig.words
    l.refused(INVALID_ADDR)(READ_MEMORY, 0, word(memory) ++ word(1): _*)
    l.refused(INVALID_ADDR)(READ_MEMORY, 0, word(memory - 1) ++ word(2): _*)
    l.refused(INVALID_ADDR)(READ_MEMORY, 0, word(0xffffffffL) ++ word(2): _*)
    l.refused(INVALID_ADDR)(READ_MEMORY, 0, word(0) ++ word(0): _*)
    assert(l.ask(READ_MEMORY, 0, word(memory - 1) ++ word(1): _*)._1 == MEMORY_DATA)
    l.refused(INVALID_ADDR)(WRITE_MEMORY, 0, word(memory) ++ word(1): _*)
    l.refused(INVALID_ADDR)(READ_STACK, 0, word(stack - 1) ++ word(2): _*)
    assert(l.ask(READ_STACK, 0, word(stack - 1) ++ word(1): _*)._1 == STACK_DATA)
    val sp = l.registers()(4)
    l.yes(WRITE_STACK, 0, word(sp) ++ word(0): _*)
    l.refused(INVALID_ADDR)(WRITE_STACK, 0, word(sp + 1) ++ word(0): _*)
    l.refused(INVALID_ADDR)(WRITE_STACK, 0, word(sp + 1024) ++ word(0): _*)
    l.refused(INVALID_ADDR)(RUN_TO_FRAME, 0, word(65536): _*)
  }

  line("memory and the stack are as they were written, sixteen words at a time") { (l, dut) =>
    l.begin()
    val (k, d) = l.ask(READ_MEMORY, 0, word(100) ++ word(40): _*)
    assert(k == MEMORY_DATA && ints(d) == words.slice(100, 116).map(_.toLong & 0xffffffffL))
    val free = dut.memSize / 4 - 20
    for (i <- 0 until 18) l.yes(WRITE_MEMORY, 0, word(free + i) ++ word(0x12345678L * (i + 1)): _*)
    assert(ints(l.ask(READ_MEMORY, 0, word(free + 2) ++ word(16): _*)._2) == (2 until 18).map(i => 0x12345678L * (i + 1) & 0xffffffffL))
    assert(ints(l.ask(READ_MEMORY, 0, word(free + 5) ++ word(1): _*)._2) == Seq(0x12345678L * 6 & 0xffffffffL))

    val before = l.registers()
    val sp = before(4)
    val at = (0 until 5).map(i => sp - i)
    val had = at.map(p => ints(l.ask(READ_STACK, 0, word(p) ++ word(1): _*)._2).head)
    for ((p, i) <- at.zipWithIndex) l.yes(WRITE_STACK, 0, word(p) ++ word(0xcafe0000L + i): _*)
    assert(ints(l.ask(READ_STACK, 0, word(sp - 4) ++ word(5): _*)._2) == (4 to 0 by -1).map(0xcafe0000L + _))
    for ((p, v) <- at.zip(had)) l.yes(WRITE_STACK, 0, word(p) ++ word(v): _*)
    assert(l.registers() == before, "looking changed something")
  }

  line("the answer comes before the news, and a step says that it is one") { (l, _) =>
    l.begin()
    for (_ <- 0 until 50) {
      assert(l.ask(STEP_BYTECODE, 0) == ((ACK, Nil)))
      assert(l.halted(0) == ((2, 0xff)))
    }
    assert(l.frames.isEmpty)
    // One that is set where the core stands is not hit before the core comes again.
    val here = l.registers()(15)
    val slot = l.ask(SET_BREAKPOINT, 0, 2 +: word(here): _*)._2.head
    l.yes(STEP_BYTECODE, 0)
    assert(l.halted(0) == ((2, 0xff)))
    assert(l.registers()(15) != here)
    l.yes(CLEAR_BREAKPOINT, 0, slot)
  }

  line("the microcode: a microinstruction at a time, and a breakpoint on one") { (l, dut) =>
    l.begin()
    val seen = mutable.Set[Long]()
    for (_ <- 0 until 100) {
      val pc = l.registers()(0)
      seen += pc
      l.yes(STEP_MICRO, 0)
      assert(l.halted(0) == ((2, 0xff)))
      assert(l.registers()(0) != pc, "it did not move")
    }
    assert(seen.size > 10, s"it goes round in $seen")

    // What the program is busy with now comes again: a microinstruction, where it goes on
    // to the next `wait` before it halts; and a position in the method cache.
    for ((kind, now) <- Seq(DebugKind.Microcode -> dut.cluster.cores(0).io.pc, DebugKind.Cache -> dut.cluster.cores(0).io.jpc)) {
      l.yes(RESUME, 0)
      val times = mutable.Map[Int, Int]().withDefaultValue(0)
      for (_ <- 0 until 5000) { l.tick(); times(now.toInt) += 1 }
      l.yes(HALT, 0)
      assert(l.halted(0) == ((0, 0xff)))
      val at = times.maxBy(_._2)._1
      val slot = l.ask(SET_BREAKPOINT, 0, kind +: word(at): _*)._2.head
      l.yes(RESUME, 0)
      assert(l.halted(0) == ((1, slot)))
      if (kind == DebugKind.Cache) assert(l.registers()(1) == at)
      l.yes(CLEAR_BREAKPOINT, 0, slot)
    }
  }
}
