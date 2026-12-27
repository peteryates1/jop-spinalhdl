// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import scala.collection.mutable
import scala.util.Random

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

import jop.utils.JopSimDefaults

/**
 * What stops a core for the debugger (jop.debug.DebugStop), against what the protocol
 * says, written down once more in Scala. The core around it is this test's: methods come
 * and go in the cache, bytecodes are fetched, some of the fetches are taken by an
 * exception or by the collector's stop, and the debugger asks for anything it may.
 */
class DebugStopTest extends AnyFunSuite {
  private val jpcWidth = 11
  private val slots = 4

  private lazy val compiled = JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz)))
    .compile(DebugStop(DebugConfig(breakpoints = slots), pcWidth = 11, jpcWidth = jpcWidth, spWidth = 10, addressWidth = 20))

  /** The protocol's rules. */
  private class Model {
    val breakpoints = mutable.Map[Int, Int]()
    var asked, first, stepping, held, atFetch = false
    var frame, from, to = -1
    var why, slot = -1

    /** Is the fetch of this bytecode to be stopped? */
    def stops(address: Int, begins: Boolean, method: Int, vp: Int, collecting: Boolean): Boolean = {
      val at = breakpoints.collect { case (s, a) if a == address => s }
      val back = frame >= 0 && (vp <= frame || begins && method >= from && method < to)
      val byHand = asked && !collecting
      if (byHand || !first && (at.nonEmpty || stepping || back)) {
        why = if (byHand) 0 else if (at.nonEmpty) 1 else 2
        slot = if (at.nonEmpty) at.min else -1
        true
      } else false
    }

    def halt(fetch: Boolean): Unit = {
      held = true; atFetch = fetch; asked = false; stepping = false; frame = -1
    }

    def go(): Unit = { first = atFetch; held = false; asked = false; stepping = false; frame = -1; from = -1; to = -1 }
  }

  test("it stops at the bytecodes the protocol says, for the reason it says, and at no other") {
    val seen = mutable.Map[String, Int]().withDefaultValue(0)
    compiled.doSim("against the rules", seed = 224) { dut =>
      val random = new Random(224)
      val m = new Model
      import dut.io._
      Seq(port.halt, port.go, port.set, port.clear, port.read, port.write, port.forget, locked, stopped, collecting,
        pipe.stopped, pipe.bytecode, pipe.done).foreach(_ #= false)
      Seq(port.how, port.kind, port.at, port.index, port.from, port.to, pc, sp, vp, dut.io.method, cached, jpc).foreach(_ #= 0)
      Seq(port.data, a, b, pipe.word).foreach(_ #= 0)
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)

      // Four methods, whose addresses lie close enough for one's breakpoint to be a
      // position in another, and which the cache puts anywhere.
      val methods = Seq(0x4000, 0x4012, 0x4100, 0xc0ffe)
      var method = methods.head
      var cache, at = 0
      var depth = 100
      def tick(): Unit = dut.clockDomain.waitSampling()
      def pulse(b: Bool): Unit = { b #= true; tick(); b #= false }
      def enter(): Unit = {
        method = methods(random.nextInt(4))
        cache = random.nextInt(32) * 32
        at = 0
        dut.io.method #= method
        cached #= cache
      }
      enter()

      for (_ <- 0 until 60000) {
        jpc #= cache + at
        vp #= depth
        collecting #= random.nextInt(8) == 0
        sleep(1)
        // Three cycles after a method was looked up at the soonest, as the core.
        for (_ <- 0 until 3 + random.nextInt(2)) tick()
        sleep(1)
        val address = method * 4 + at
        port.index #= 15
        tick(); sleep(1)
        assert(port.shown.toLong == address, "register 15 is not where the core is")
        if (m.held) {
          assert(hold.toBoolean, "it let a halted core go")
          if (!stopped.toBoolean) assert(!port.halted.toBoolean && !port.rest.toBoolean, "it says it has halted, and does something yet")
          if (random.nextInt(4) == 0) pulse(port.halt)      // it is on its way already
          stopped #= true
          tick(); tick(); sleep(1)
          assert(port.halted.toBoolean && port.rest.toBoolean && port.why.toInt == m.why)
          if (m.why == 1) assert(port.slot.toInt == m.slot)
          // What the debugger may do now.
          if (random.nextInt(3) == 0) {
            if (m.breakpoints.size < slots) {
              assert(port.room.toBoolean)
              val a = methods(random.nextInt(4)) * 4 + random.nextInt(40)
              m.breakpoints(port.next.toInt) = a
              port.kind #= DebugKind.Memory
              port.data #= a
              pulse(port.set)
            } else assert(!port.room.toBoolean)
          }
          if (random.nextInt(3) == 0 && m.breakpoints.nonEmpty) {
            val s = m.breakpoints.keys.toSeq(random.nextInt(m.breakpoints.size))
            m.breakpoints -= s
            port.at #= s
            pulse(port.clear)
            sleep(1)
            assert((port.used.toInt >> s & 1) == 0)
          }
          m.go()
          random.nextInt(4) match {
            case 0 => port.how #= DebugHow.Run
            case 1 => port.how #= DebugHow.Bytecode; m.stepping = true
            case 2 => port.how #= DebugHow.ToFrame; m.frame = depth - 2 + random.nextInt(4); port.data #= m.frame
            case 3 =>
              port.how #= DebugHow.Into
              m.frame = depth - 1 - random.nextInt(3)
              m.from = methods(random.nextInt(4))
              m.to = m.from + random.nextInt(3)
              port.data #= m.frame
              port.from #= m.from
              port.to #= m.to
          }
          pulse(port.go)
          sleep(1)
          assert(!hold.toBoolean && !port.halted.toBoolean, "it does not let the core go")
          stopped #= false
        } else {
          assert(!hold.toBoolean, "it holds a core that nothing has stopped")
          if (random.nextInt(20) == 0 && !m.asked) { m.asked = true; pulse(port.halt); sleep(1) }
          if (m.asked && random.nextInt(4) == 0) {
            // It waits for a lock, and there it is halted unless there is a collection.
            locked #= true
            stopped #= true
            sleep(1)
            val now = !collecting.toBoolean
            tick(); sleep(1)
            assert(hold.toBoolean == now)
            // Here it is at rest at once. After a fetch the `wait` is still to come.
            if (now) { m.why = 0; m.halt(fetch = false); seen("in a lock") += 1 } else stopped #= false
            locked #= false
          } else {
            // A fetch. An exception takes it whatever is asked; the collector's stop does if
            // nothing else is stopped by.
            val stops = m.stops(address, at == 0, method, depth, collecting.toBoolean)
            assert(pipe.stop.toBoolean == stops, s"at ${address.toHexString} with ${m.breakpoints}, vp $depth")
            assert(pipe.first.toBoolean == m.first)
            val exception = random.nextInt(10) == 0
            val collector = random.nextInt(10) == 0
            pipe.stopped #= !exception && (stops || collector)
            pipe.bytecode #= !exception && !stops && !collector
            tick()
            pipe.stopped #= false
            pipe.bytecode #= false
            if (!exception && stops) {
              seen(Seq("by hand", "breakpoint", "step or frame")(m.why)) += 1
              m.halt(fetch = true)
            } else if (!exception && !collector) {
              if (m.first && m.breakpoints.values.exists(_ == address)) seen("went on from a breakpoint") += 1
              m.first = false
              // On to the next bytecode, into a method, out of one.
              random.nextInt(6) match {
                case 0 => enter(); depth = (depth + random.nextInt(8)) min 900
                case 1 => enter(); at = random.nextInt(40); depth = (depth - random.nextInt(8)) max 70
                case _ => at = (at + 1 + random.nextInt(3)) % 60
              }
            }
          }
        }
      }
    }
    println(s"DebugStopTest: $seen")
    for (what <- Seq("by hand", "breakpoint", "step or frame", "in a lock", "went on from a breakpoint"))
      assert(seen(what) > 100, s"'$what' happened ${seen(what)} times: this tested nothing")
  }

  test("a core that has not started halts at once, and then at its first bytecode") {
    compiled.doSim("not started") { dut =>
      import dut.io._
      Seq(port.halt, port.go, port.set, port.clear, port.read, port.write, port.forget, locked, stopped, collecting,
        pipe.stopped, pipe.bytecode, pipe.done).foreach(_ #= false)
      Seq(port.how, port.kind, port.at, port.index, port.from, port.to, pc, sp, vp, method, cached, jpc).foreach(_ #= 0)
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)
      port.halt #= true
      dut.clockDomain.waitSampling()
      port.halt #= false
      dut.clockDomain.waitSampling(2)
      sleep(1)
      assert(port.halted.toBoolean && !port.started.toBoolean && !hold.toBoolean && pipe.stop.toBoolean)
      pipe.stopped #= true
      dut.clockDomain.waitSampling()
      pipe.stopped #= false
      stopped #= true
      dut.clockDomain.waitSampling(3)
      sleep(1)
      assert(port.halted.toBoolean && port.started.toBoolean && hold.toBoolean && port.rest.toBoolean && port.why.toInt == 0)
    }
  }
}
