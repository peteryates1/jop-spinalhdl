// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core.sim._

import jop.utils.JopSimDefaults

/**
 * The board's lights and buttons as devices, on the bus as JopCore drives it.
 * PROVED RED 2027-01-02: the buttons looked at in every cycle; a clear that wins over a press.
 */
class LedsButtonsTest extends AnyFunSuite {
  private val N = 5
  private val SAMPLE = 50
  private val MASK = (1 << N) - 1

  private class Bus(bus: JopIoBus, cd: spinal.core.ClockDomain) {
    cd.forkStimulus(10)
    bus.rd #= false; bus.wr #= false; bus.addr #= 0; bus.wrData #= 0
    def read(a: Int): Long = {
      sleep(2); bus.addr #= a; bus.rd #= true
      sleep(1); val v = bus.rdData.toLong
      cd.waitSampling(); sleep(2); bus.rd #= false
      v
    }
    def write(a: Int, v: Long): Unit = {
      sleep(2); bus.addr #= a; bus.wrData #= v; bus.wr #= true
      cd.waitSampling(); sleep(2); bus.wr #= false
    }
  }

  test("a light is on that the program switches on, and all are dark after reset") {
    JopSimDefaults.config.compile(Leds(N)).doSim("leds", seed = JopSimDefaults.seed()) { dut =>
      val b = new Bus(dut.ioBus, dut.clockDomain)
      dut.clockDomain.waitSampling(3); sleep(1)
      assert(dut.io.lights.toLong == 0 && b.read(0) == 0 && b.read(1) == N)
      for (v <- Seq(0x15L, 0xffffffffL, 0L)) {
        b.write(0, v)
        assert(b.read(0) == (v & MASK) && dut.io.lights.toLong == (v & MASK))
      }
      b.write(1, 0)
      assert(b.read(1) == N)
    }
  }

  private val (pressed, clicked, intEnable, count) = (0, 1, 2, 3)
  private lazy val buttons = JopSimDefaults.config.compile(Buttons(N, SAMPLE))

  private def sim(name: String)(body: (Buttons, Bus, () => Int) => Unit): Unit = test(name) {
    buttons.doSim(name.replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut =>
      dut.io.pressed #= 0
      val b = new Bus(dut.ioBus, dut.clockDomain)
      var interrupts = 0
      dut.clockDomain.onSamplings { if (dut.clickInterrupt.toBoolean) interrupts += 1 }
      dut.clockDomain.waitSampling(5)
      body(dut, b, () => interrupts)
    }
  }
  /** A contact that closes or opens: for less than SAMPLE cycles it is anything. */
  private def bounce(dut: Buttons, to: Int): Unit = {
    val from = dut.io.pressed.toInt
    for (_ <- 0 until SAMPLE - 15) { dut.io.pressed #= (if (simRandom.nextBoolean()) to else from); dut.clockDomain.waitSampling() }
    dut.io.pressed #= to
    dut.clockDomain.waitSampling(2 * SAMPLE)
  }

  sim("nothing is pressed after reset, and no interrupt is on") { (_, b, _) =>
    assert(b.read(pressed) == 0 && b.read(clicked) == 0 && b.read(intEnable) == 0 && b.read(count) == N)
  }

  sim("a press that bounces is one press") { (dut, b, interrupts) =>
    b.write(intEnable, 4)
    for (i <- 1 to 40) {
      bounce(dut, 4)
      assert(b.read(pressed) == 4 && b.read(clicked) == 4)
      // Cleared while it is held: letting go, which bounces as well, is no press.
      b.write(clicked, 4)
      assert(b.read(clicked) == 0)
      bounce(dut, 0)
      assert(b.read(pressed) == 0 && b.read(clicked) == 0 && interrupts() == i)
    }
  }

  sim("a click is kept until a one is written to it, each button's its own") { (dut, b, interrupts) =>
    bounce(dut, 1); bounce(dut, 0); bounce(dut, 0x12); bounce(dut, 0)
    assert(b.read(pressed) == 0 && b.read(clicked) == 0x13)
    b.write(clicked, 0x02)
    assert(b.read(clicked) == 0x11 && interrupts() == 0)
    // Enabled only now: what is kept interrupts, as with Gpio.
    b.write(intEnable, 0x01); dut.clockDomain.waitSampling(3)
    assert(interrupts() == 1)
  }

  sim("a press in the cycle of its clear is not lost") { (dut, b, _) =>
    // Cleared in every cycle, and the last one it is seen in must still be kept or read before.
    var seen = 0
    dut.io.pressed #= 1
    sleep(2); dut.ioBus.addr #= clicked; dut.ioBus.wrData #= 1; dut.ioBus.wr #= true; dut.ioBus.rd #= true
    for (_ <- 0 until 3 * SAMPLE) { dut.clockDomain.waitSampling(); sleep(1); if ((dut.ioBus.rdData.toLong & 1) != 0) seen += 1 }
    assert(seen == 1)
  }

  test("the sampling is 10 ms of the core's clock") {
    assert(Buttons.cycles(spinal.core.HertzNumber(80000000), 10000) == 800000)
  }
}
