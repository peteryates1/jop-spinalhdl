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
 * IO_US_CNT, the only place the clock reaches Java (status item 187).
 *
 * All Java timing is in microseconds -- RT periods, sleep, timeouts -- so the
 * counter must count true microseconds at the clock the design declares. It
 * divided by floor(MHz): at the Wukong 6-core DDR3 profile's 91,675,834 Hz
 * that is 91, and the counter ran 0.74 % fast. Its 8-bit prescaler also had no
 * room for a clock above 256 MHz.
 *
 * Measured in CLOCK CYCLES, as UartBaudTickSim does: the declared clkFreq is an
 * elaboration parameter, and the counter must read cycles * 1e6 / clkFreq.
 */
class SysUsCounterTest extends AnyFunSuite {

  /** usCntReg after each of `cycles` clocks from reset, every input held at 0. */
  def run(clkHz: Long, cycles: Int, sampleEvery: Int): Seq[(Int, Long)] = {
    var out = Seq.empty[(Int, Long)]
    JopSimDefaults.config
      .compile {
        val s = Sys(clkFreq = HertzNumber(BigDecimal(clkHz)))
        s.usCntReg.simPublic()
        s
      }
      .doSim { dut =>
        dut.io.flatten.filter(_.isInput).foreach {
          case b: Bool      => b #= false
          case v: BitVector => v #= 0
          case _            =>
        }
        dut.clockDomain.forkStimulus(10)
        dut.clockDomain.waitSampling()          // first edge out of reset
        for (n <- 1 to cycles) {
          dut.clockDomain.waitSampling()
          if (n % sampleEvery == 0) out :+= (n -> dut.usCntReg.toLong)
        }
      }
    out
  }

  test("keeps true microseconds at a clock that is not a whole number of MHz") {
    val hz = 91675834L                          // MigProfile.Ddr3_366's ui_clk
    val n = 1000000
    val us = run(hz, n, n).last._2
    val want = BigInt(n) * 1000000 / hz         // 10,908 -- floor(91) gives 10,989
    assert((us - want.toLong).abs <= 1,
      s"$n cycles at $hz Hz read $us us; true time is $want us")
  }

  test("at a whole number of MHz it ticks on the same cycles as before") {
    // The old divider: a tick every MHz cycles, the first after MHz cycles.
    // Whole-MHz designs -- every validated board but the 6-core DDR3 one -- must
    // see no change, cycle for cycle (DoAll's counts, JopSim's model).
    for (mhz <- Seq(80, 100)) {
      val samples = run(mhz * 1000000L, 50 * mhz, 1)
      val bad = samples.filter { case (n, us) => us != n / mhz }
      assert(bad.isEmpty, s"$mhz MHz: first mismatch (cycle, us) ${bad.take(3)}")
    }
  }

  test("counts at a clock above the old 8-bit prescaler's range") {
    val hz = 300000000L
    val n = 300000
    val us = run(hz, n, n).last._2
    assert((us - 1000).abs <= 1, s"$n cycles at 300 MHz read $us us; true time is 1000 us")
  }
}
