// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.sim

import spinal.core.ClockDomain
import spinal.core.sim._

/**
 * A per-cycle testbench loop without a thread switch per cycle.
 *
 *   while (running) { cd.waitSampling(); body }
 *
 * makes the main sim thread sleep and wake at every clock edge, and a SpinalSim
 * thread switch per cycle was two thirds of a long sim's run time
 * (JopGenGcAppSim, GenBarrierTest's 67.1M cycles: 626 s as that loop, 199 s as
 * a clock callback). This is the same loop as a callback:
 *
 *   SimLoop.whileSampling(cd)(running) { body }
 *
 * `body` runs at each sampling edge, reading the same values the loop read
 * after its waitSampling(), for as long as `running` holds when the edge
 * comes; the call returns on the edge where `running` stops holding, as the
 * loop did. Two things do not carry over unchanged:
 *   - `body` must not wait (no waitSampling, sleep or waitUntil): a drain
 *     loop nested in it after a pass marker moves out, after the call, as
 *     forSamplings -- it starts at the next edge, as the nested loop did;
 *   - a value the loop read BEFORE its waitSampling() (the previous edge's
 *     signals) must be latched at the end of the previous call of `body`.
 */
object SimLoop {
  def whileSampling(cd: ClockDomain)(running: => Boolean)(body: => Unit): Unit = {
    cd.onSamplings { if (running) body }
    waitUntil(!running)
  }

  /** `for (_ <- 0 until n) { cd.waitSampling(); body }`, as a callback. */
  def forSamplings(cd: ClockDomain, n: Int)(body: => Unit): Unit = {
    var left = n
    whileSampling(cd)(left > 0) { left -= 1; body }
  }

  /** `for (i <- 0 until n) { cd.waitSampling(); body(i) }`, as a callback. */
  def forEachSampling(cd: ClockDomain, n: Int)(body: Int => Unit): Unit = {
    var i = 0
    whileSampling(cd)(i < n) { body(i); i += 1 }
  }
}
