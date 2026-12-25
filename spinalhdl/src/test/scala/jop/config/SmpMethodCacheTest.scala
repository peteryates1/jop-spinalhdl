// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.MigProfile
import org.scalatest.funsuite.AnyFunSuite

/**
 * THE WUKONG'S METHOD CACHE STEPS DOWN AT EIGHT CORES -- status item 53.
 *
 * The method cache is per core and its block COUNT costs LUTs, so the 13/6
 * default (8 KB, 64 blocks) multiplies with the core count. Measured on the
 * XC7A100T-2 on 2026-12-13, `wukongDdr3Smp 8 Ddr3_366`, two placements each
 * from one post_synth.dcp (CLOSURE_DIRECTIVES, placer ExtraTimingOpt/Explore):
 *
 *   13/6  54,896 LUTs (86.6 %)  WNS -0.112 / -0.299 ns  -- misses on both
 *   14/5  51,966 LUTs (82.0 %)  WNS +0.019 / +0.042 ns  -- meets on both
 *
 * and six cores at 13/6 meet on both (42,742 LUTs, +0.112 / +0.119 ns), which
 * is where the threshold comes from.
 *
 * So the preset did not build at its defaults. The rule is the BOARD's
 * (`JopBoardSettings.smpMethodCache`): the A-E115FB and the EP4CGX150 hit the
 * same wall at different core counts, and neither is measured here.
 *
 * What the rule must NOT touch: a geometry a preset or the `mcache=` switch
 * chose (an A/B must still be able to build 13/6 at eight cores), fewer cores
 * than the threshold, and boards without a rule.
 */
class SmpMethodCacheTest extends AnyFunSuite {

  /** (jpcWidth, blockBits) of every built core of a single-system config. */
  private def geometry(c: JopConfig): Set[(Int, Int)] =
    c.system.coreConfigs.map(cc => (cc.jpcWidth, cc.blockBits)).toSet

  private val default = (JopCoreConfig().jpcWidth, JopCoreConfig().blockBits)

  test("wukongDdr3Smp 8 resolves to 14/5: 32 blocks of 512 B, the measured fit") {
    assert(geometry(Presets("wukongDdr3Smp", "cores=8", "mig=Ddr3_366")) == Set((14, 5)))
    assert(geometry(Presets("wukongDdr3Smp", "cores=8")) == Set((14, 5)))
  }

  test("every Wukong SMP preset derived without a geometry takes the rule at 8 cores") {
    assert(geometry(Presets("wukongDdr3SmpMshr", "cores=8", "mshrs=4", "mig=Ddr3_366")) == Set((14, 5)))
    assert(geometry(Presets("wukongSdrSmp", "cores=8", "mhz=75")) == Set((14, 5)))
    assert(geometry(Presets("wukongFullSmp", "cores=8")) == Set((14, 5)))
  }

  test("below the threshold the default stands") {
    assert(geometry(Presets("wukongDdr3")) == Set(default))
    for (n <- Seq(2, 4, 6))
      assert(geometry(Presets("wukongDdr3Smp", s"cores=${n}", "mig=Ddr3_366")) == Set(default), s"$n cores")
  }

  test("a geometry the preset chose is left alone") {
    assert(geometry(Presets("wukongSmp", "cores=8")) == Set((15, 6)))
  }

  test("the mcache= switch wins, so a 13/6 arm can still be built at eight cores") {
    assert(geometry(MCacheOverride(Presets("wukongDdr3Smp", "cores=8"), "13/6")) == Set((13, 6)))
    assert(geometry(MCacheOverride(Presets("wukongDdr3Smp", "cores=8"), "12/5")) == Set((12, 5)))
  }

  test("boards with no rule keep the default at eight cores") {
    assert(geometry(Presets("ep4cgx150Smp", "cores=8", "mhz=50")) == Set(default))
    assert(geometry(Presets("ae115fbDdr2Smp", "cores=8")) == Set(default))
  }
}
