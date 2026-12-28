// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.ddr3.LruCacheCore
import jop.system.JopTopVerilog

/**
 * The size of the DRAM L2, in the hardware that is built (status item 234).
 * `l2sets=` changed the configuration of a DDR2 design and not its cache:
 * JopTop passed the count to the DDR3 path only, and nothing said so. So this
 * reads the cache of the elaborated top, not the configuration.
 */
class L2SetsTest extends AnyFunSuite {

  private def resolve(preset: String, args: String*): JopConfig =
    JopTopVerilog.resolvePreset(preset, (preset +: args).toArray)

  /** (sets, bytes) of every L2 in the top. */
  private def l2s(preset: String, args: String*): Seq[(Int, Int)] = {
    val top = TopElaboration.elaborate((preset +: args).mkString("-").replace('=', '_'), resolve(preset, args: _*), "l2sets")
    val found = scala.collection.mutable.ArrayBuffer[(Int, Int)]()
    top.walkComponents {
      case l: LruCacheCore =>
        val c = l.config
        found += c.setCount -> c.setCount * c.wayCount * c.dataWidth / 8
      case _ =>
    }
    found.toSeq
  }

  private val kb32 = 32 * 1024

  test("an L2 is 32 KB unless the design says otherwise, whatever its line") {
    assert(l2s("ae115fbDdr2") == Seq(256 -> kb32))
    assert(l2s("wukongDdr3Smp") == Seq(512 -> kb32))
    assert(l2s("auSerial") == Seq(64 -> 4096))
  }

  test("l2sets= sets the L2 of a DDR2 design and of a DDR3 one") {
    assert(l2s("ae115fbDdr2", "l2sets=512") == Seq(512 -> 2 * kb32))
    assert(l2s("ae115fbDdr2", "l2sets=64") == Seq(64 -> kb32 / 4))
    assert(l2s("wukongDdr3Smp", "l2sets=128") == Seq(128 -> kb32 / 4))
  }

  test("l2sets= and mshrs= are refused by a design with no DRAM L2") {
    for (p <- Seq("ep4cgx150Smp", "wukongSdram", "ep4cgx150BramSmp"); s <- Seq("l2sets=128", "mshrs=2")) {
      val m = intercept[IllegalArgumentException](resolve(p, s)).getMessage
      assert(m.contains(s) && m.contains("no DRAM L2"), s"$p $s: $m")
    }
    // One DDR3 system of two is enough.
    assert(resolve("wukongDualIndependent", "l2sets=128").systems.size == 2)
  }

  test("a preset's own l2SetCount is held to what elaborates") {
    for (n <- Seq(0, 1, 3, 100))
      assert(intercept[IllegalArgumentException](
        jop.memory.JopMemoryConfig(l2SetCount = Some(n))).getMessage.contains("l2SetCount"), n)
    assert(jop.memory.JopMemoryConfig(l2SetCount = Some(2)).l2SetCount.contains(2))
  }
}
