// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core.sim._

import jop.utils.JopSimDefaults

/**
 * The GPIO, JOP's first RegIf device (status item 220, step 3.3.2): its
 * registers, its pins and its interrupt, on the bus as JopCore drives it.
 */
class GpioTest extends AnyFunSuite {
  import GpioTest._

  private lazy val compiled = JopSimDefaults.config.compile(Gpio(WIDTH))

  /** The bus as BmbMemoryController drives it, and pads outside the pins: a
    * driven pin reads what it drives, an undriven one what is outside, and a
    * grounded one 0 whatever drives it. */
  private class Bench(dut: Gpio) {
    var outside = 0
    var grounded = 0
    var interrupts = 0
    dut.clockDomain.forkStimulus(10)
    dut.ioBus.rd #= false; dut.ioBus.wr #= false; dut.ioBus.addr #= 0; dut.ioBus.wrData #= 0
    settle()
    dut.clockDomain.onSamplings { if (dut.changeInterrupt.toBoolean) interrupts += 1; fork { sleep(1); settle() } }
    dut.clockDomain.waitSampling(5)

    def settle(): Unit = {
      val drive = dut.io.pinsOe.toLong
      dut.io.pinsIn #= ((dut.io.pinsOut.toLong & drive) | (outside & ~drive & MASK)) & ~grounded
    }
    def read(a: Int): Long = {
      sleep(2); dut.ioBus.addr #= a; dut.ioBus.rd #= true
      sleep(1); val v = dut.ioBus.rdData.toLong
      dut.clockDomain.waitSampling(); sleep(2); dut.ioBus.rd #= false
      v
    }
    def write(a: Int, v: Long): Unit = {
      sleep(2); dut.ioBus.addr #= a; dut.ioBus.wrData #= v; dut.ioBus.wr #= true
      dut.clockDomain.waitSampling(); sleep(2); dut.ioBus.wr #= false
    }
    def wait(n: Int): Unit = dut.clockDomain.waitSampling(n)
  }

  private def sim(name: String)(body: (Gpio, Bench) => Unit): Unit =
    test(name) { compiled.doSim(name.replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut => body(dut, new Bench(dut)) } }

  sim("no pin is driven after reset") { (dut, b) =>
    assert(dut.io.pinsOe.toLong == 0)
    assert(b.read(DIR) == 0 && b.read(OUT) == 0 && b.read(INT_ENABLE) == 0)
  }

  sim("OUT and DIR reach the pins, and read back as written") { (dut, b) =>
    b.write(OUT, 0x2a5); b.write(DIR, 0x0ff); b.wait(1)
    assert(b.read(OUT) == 0x2a5 && b.read(DIR) == 0x0ff)
    assert(dut.io.pinsOut.toLong == 0x2a5 && dut.io.pinsOe.toLong == 0x0ff)
  }

  sim("a register has no bits past the pins") { (dut, b) =>
    for (r <- Seq(OUT, DIR, INT_ENABLE)) { b.write(r, 0xffffffffL); assert(b.read(r) == MASK, s"register $r") }
  }

  sim("IN is the pins themselves: a driven one its own output, another what is outside") { (dut, b) =>
    b.outside = 0x7ff
    b.write(OUT, 0x005); b.write(DIR, 0x00f); b.wait(4)
    assert(b.read(IN) == 0x7f5)
    b.outside = 0; b.wait(4)
    assert(b.read(IN) == 0x005)
    // The pad, not the output register: a driven pin shorted to ground reads 0.
    b.grounded = 0x004; b.wait(4)
    assert(b.read(IN) == 0x001 && b.read(OUT) == 0x005)
  }

  sim("CHANGED holds each pin that changed until a one is written to it") { (dut, b) =>
    b.write(CHANGED, MASK); assert(b.read(CHANGED) == 0)
    b.outside = 0x012; b.wait(5)
    assert(b.read(CHANGED) == 0x012)
    b.outside = 0x002; b.wait(5)                    // falling counts too, and the set bit stays
    assert(b.read(CHANGED) == 0x012)
    b.write(CHANGED, 0x002); assert(b.read(CHANGED) == 0x010)
    b.write(CHANGED, 0x010); assert(b.read(CHANGED) == 0)
  }

  sim("an enabled pin's change interrupts once, and another's does not") { (dut, b) =>
    b.write(CHANGED, MASK); b.write(INT_ENABLE, 0x001)
    b.outside = 0x002; b.wait(8); assert(b.interrupts == 0)
    b.outside = 0x003; b.wait(8); assert(b.interrupts == 1)
  }

  // Sys keeps a flag set while its request is high and re-sets it after the
  // acknowledge, so a level would run the handler again; a pulse only on the
  // OR's rise loses the second pin's change while the first is unread.
  sim("a second pin changing before the first is cleared interrupts again") { (dut, b) =>
    b.write(CHANGED, MASK); b.write(INT_ENABLE, 0x003)
    b.outside = 0x001; b.wait(8); assert(b.interrupts == 1)
    b.outside = 0x003; b.wait(8); assert(b.interrupts == 2)
    assert(b.read(CHANGED) == 0x003)
  }

  sim("a change in the cycle of its own clear is kept, and interrupts") { (dut, b) =>
    b.write(CHANGED, MASK); b.write(INT_ENABLE, 0x001)
    // Slide the change past the clear, a cycle at a time. It reaches CHANGED on
    // the fourth edge after the pin moves, so with a lead of 3 the clear is in
    // that same cycle; a longer lead clears the change itself.
    val kept = for (lead <- 0 to 6) yield {
      b.outside ^= 1; b.wait(8)
      val before = b.interrupts
      assert(b.read(CHANGED) == 1)
      b.outside ^= 1; b.wait(lead)
      b.write(CHANGED, 1); b.wait(8)
      assert(b.interrupts == before + 1, s"lead $lead: the change did not interrupt")
      val after = b.read(CHANGED)
      b.write(CHANGED, 1)
      after
    }
    assert(kept == Seq(1, 1, 1, 1, 0, 0, 0))
  }

  sim("enabling a pin that has already changed interrupts") { (dut, b) =>
    b.write(CHANGED, MASK)
    b.outside = 0x004; b.wait(8); assert(b.interrupts == 0)
    b.write(INT_ENABLE, 0x004); b.wait(4)
    assert(b.interrupts == 1)
  }
}

object GpioTest {
  val WIDTH = 11
  val MASK = (1L << WIDTH) - 1
  /** Restated on purpose: the map a driver of this device relies on. */
  val OUT = 0; val DIR = 1; val IN = 2; val CHANGED = 3; val INT_ENABLE = 4
}
