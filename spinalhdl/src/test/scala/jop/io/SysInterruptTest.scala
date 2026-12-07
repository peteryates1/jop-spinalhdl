// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.core.sim._
import jop.utils.JopSimDefaults
import org.scalatest.funsuite.AnyFunSuite

/**
 * The timer and the interrupt sources, as Sys decides them (status item 188).
 *
 * Run at 1 MHz, so one microsecond is one cycle. Sys addresses: 0 IO_INT_ENA,
 * 1 IO_TIMER, 2 IO_SWINT, 8 IO_INTMASK, 9 IO_INTCLEARALL. Three sources: the
 * timer (0) and two I/O interrupts (1, 2).
 */
class SysInterruptTest extends AnyFunSuite {

  class Bench(val dut: Sys) {
    val cd = dut.clockDomain
    def step(n: Int = 1): Unit = for (_ <- 0 until n) cd.waitSampling()
    def write(addr: Int, v: Long): Unit = {
      dut.io.addr #= addr; dut.io.wrData #= v; dut.io.wr #= true
      step(); dut.io.wr #= false; step()
    }
    def us: Long = dut.usCntReg.toLong
    def flag(i: Int): Boolean = ((dut.flag.toBigInt >> i) & 1) == 1
  }

  def sim(body: Bench => Unit): Unit =
    JopSimDefaults.config
      .compile {
        val s = Sys(clkFreq = HertzNumber(1000000))
        s.usCntReg.simPublic(); s.flag.simPublic(); s.prioInt.simPublic()
        s.intEna.simPublic()
        s
      }
      .doSim { dut =>
        dut.io.flatten.filter(_.isInput).foreach {
          case b: Bool      => b #= false
          case v: BitVector => v #= 0
          case _            =>
        }
        dut.clockDomain.forkStimulus(10)
        val b = new Bench(dut)
        b.step(5)
        body(b)
      }

  test("a deadline already past fires at once, not when the counter wraps") {
    sim { b =>
      b.step(100)
      b.write(9, 1)                                  // clear anything pending
      b.write(1, b.us - 1)                           // one microsecond ago
      b.step(20)
      assert(b.flag(0), "a timer written 1 us in the past did not fire within 20 us " +
        "(the equality compare waits ~71.6 minutes for the wrap)")
    }
  }

  test("a future deadline fires once, and not before it is due") {
    sim { b =>
      b.step(100)
      b.write(9, 1)
      val due = b.us + 50
      b.write(1, due)
      while (b.us < due - 2) { b.step(); assert(!b.flag(0), s"fired early at ${b.us}, due $due") }
      b.step(10)
      assert(b.flag(0), "did not fire")
      b.write(9, 1)
      b.step(200)
      assert(!b.flag(0), "fired again without a new deadline")
    }
  }

  test("an IO_SWINT number past the sources raises nothing") {
    sim { b =>
      b.write(9, 1)
      for (n <- Seq(3, 4, 5, 7, 100)) {
        b.write(2, n)
        b.step(2)
        val raised = (0 until 3).filter(b.flag)
        assert(raised.isEmpty, s"IO_SWINT $n raised source(s) $raised (aliasing)")
      }
      b.write(2, 1)
      b.step(2)
      assert(b.flag(1), "IO_SWINT 1 raised nothing")
    }
  }

  test("a request arriving in its own acknowledge cycle is not lost") {
    sim { b =>
      b.write(9, 1)
      b.write(8, 7)                                  // all sources unmasked
      b.write(2, 1)                                  // source 1 pending
      b.step(2)
      assert(b.flag(1) && b.dut.prioInt.toInt == 1)
      // the fetch stage acknowledges source 1 and, in the same cycle, the I/O
      // device asserts source 1 again
      b.dut.io.ackIrq #= true
      b.dut.io.ioInt #= 1                            // ioInt(0) = source 1
      b.step()
      b.dut.io.ackIrq #= false
      b.dut.io.ioInt #= 0
      b.step()
      assert(b.flag(1), "the new request was lost under the acknowledge")
    }
  }

  test("an exception or a monitor HOLDS interrupts; the program's enable is untouched") {
    // Status item 196: the program's IO_INT_ENA and the system's hold are
    // apart. Released, the hold restores whatever the program chose.
    sim { b =>
      def on = b.dut.io.irqEna.toBoolean
      for (progOn <- Seq(true, false)) {
        b.write(0, if (progOn) 1 else 0)            // the program's choice
        assert(on == progOn)
        b.dut.io.ackExc #= true; b.step(); b.dut.io.ackExc #= false; b.step()
        assert(!on, "an exception did not hold interrupts")
        assert(b.dut.intEna.toBoolean == progOn, "the exception changed the program's enable")
        b.write(15, 1)                               // monitorenter
        b.write(15, 0)                               // monitorexit to count 0
        assert(on == progOn, s"after the release: on=$on, the program chose $progOn")
      }
    }
  }
}
