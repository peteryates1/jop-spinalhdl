// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.{BuildLayout, ConstGenerator}
import jop.system.JopTopVerilog

/**
 * The size of a stack that lives in main memory behind the stack cache (status
 * item 227): `stackcache=<words>`, or `useStackCache` and
 * `stackRegionWordsPerCore` in a preset. It was 8,192 words for every design,
 * whatever its preset said, and a DDR2 design could not have the cache at all.
 */
class StackCacheSizeTest extends AnyFunSuite {

  private def resolve(preset: String, args: String*): JopConfig =
    JopTopVerilog.resolvePreset(preset, (preset +: args).toArray)

  private def built(c: JopConfig): JopCoreConfig = c.builtCoreConfig(c.system, c.system.coreConfig)

  private def refused(preset: String, args: String*): String =
    intercept[IllegalArgumentException](resolve(preset, args: _*)).getMessage

  /** What makes a stack of `words` whole: its region, an overflow raised inside
    * it, and a stack pointer that reaches past its end by the two banks that can
    * lie there. With fewer bits the pointer comes round to the bottom, and
    * StackStage finds no edge to fault at. */
  private def holds(name: String, c: JopConfig, words: Int): Unit = {
    val b = built(c)
    assert(b.useStackCache, s"$name builds no stack cache")
    assert(b.memConfig.stackRegionWordsPerCore == words, name)
    val sc = b.stackConfig.cacheConfig.get
    assert(sc.spillWords == words, name)
    val end = sc.scratchSize + words
    assert(b.stackConfig.overflowLimit < end, name)
    assert(end + 2 * sc.bankSize <= (1 << b.stackConfig.spWidth),
      s"$name: a stack that ends at $end has a pointer of ${b.stackConfig.spWidth} bits")
    val const = ConstGenerator.generate(c)
    for ((k, v) <- Seq("STACK_CACHE" -> 1, "STACK_SIZE" -> end, "STACK_LIMIT" -> b.stackConfig.overflowLimit,
                       "STACK_SPILL_WORDS" -> words, "STACK_SPILL_BASE" -> sc.spillBaseAddr))
      assert(const.contains(s"public static final int $k = $v;"), s"$name: Const has no $k = $v")
  }

  test("a design with a stack cache has 8,192 words of stack, and a 16-bit pointer, unless it asks") {
    val c = resolve("wukongDdr3")
    holds("wukongDdr3", c, 8192)
    assert(built(c).stackConfig.spWidth == 16)
  }

  test("stackcache=<words> sets the size, and the stack pointer is as wide as that needs") {
    for ((words, bits) <- Seq(1024 -> 16, 32768 -> 16, 65536 -> 17, 131072 -> 18, 1048576 -> 21)) {
      val c = resolve("wukongDdr3", s"stackcache=$words")
      holds(s"wukongDdr3 stackcache=$words", c, words)
      assert(built(c).stackConfig.spWidth == bits, s"stackcache=$words")
    }
  }

  test("a DDR2 design with one core gets a stack cache if it asks, and not otherwise") {
    assert(!built(resolve("ae115fbDdr2")).useStackCache)
    holds("ae115fbDdr2 stackcache=131072", resolve("ae115fbDdr2", "stackcache=131072"), 131072)
  }

  test("an SDR design's cores each get a stack of that size") {
    val c = resolve("wukongSdrSmp", "cores=2", "stackcache=16384")
    holds("wukongSdrSmp cores=2 stackcache=16384", c, 16384)
    val b = built(c)
    assert(b.memConfig.usableMemWords(2) == (b.memConfig.mainMemSize / 4).toInt - 2 * 16384)
  }

  // As a preset's file states it, with no switch.
  test("a preset's own stackRegionWordsPerCore is what is built") {
    val base = resolve("ae115fbDdr2")
    val s = base.system
    holds("ae115fbDdr2 with 32,768 words", base.copy(systems = Seq(s.copy(coreConfig = s.coreConfig.copy(
      useStackCache = true, memConfig = s.coreConfig.memConfig.copy(stackRegionWordsPerCore = 32768))))), 32768)
  }

  // Core c's stack begins c + 1 sizes below the top of memory, so two sizes
  // would lay one stack over another.
  test("cores with configurations of their own have stacks of one size") {
    val base = resolve("wukongSdrSmp", "cores=2", "stackcache=16384")
    val s = base.system
    val other = s.coreConfig.copy(memConfig = s.coreConfig.memConfig.copy(stackRegionWordsPerCore = 4096))
    val c = base.copy(systems = Seq(s.copy(perCoreConfigs = Some(Seq(s.coreConfig, other)))))
    assert(c.system.coreConfigs.map(c.builtCoreConfig(c.system, _).memConfig.stackRegionWordsPerCore) == Seq(16384, 16384))
  }

  test("a size that cannot be is refused, and says why") {
    for (bad <- Seq("0", "100", "3000", "512", "-1024", "many", "134217728"))
      assert(refused("wukongDdr3", s"stackcache=$bad").contains("stackcache="), bad)
    // More than half of the memory, all cores together: 8 MB here, 2M words.
    assert(refused("wukongSdrSmp", "cores=4", "stackcache=524288").contains("memory"))
  }

  // Its place in memory is reserved only where the cache is built, so the switch
  // would otherwise do nothing without a word.
  test("a design that cannot have a stack cache refuses the switch") {
    for (p <- Seq(Seq("ep4cgx150BramSmp", "cores=2"), Seq("ae115fbDdr2Smp", "cores=2"), Seq("wukongDdr3Smp", "cores=4")))
      assert(refused(p.head, (p.tail :+ "stackcache=8192"): _*).contains("no stack cache"), p.mkString(" "))
  }

  test("stack=<words>, the size of a stack with no cache, is refused where there is one") {
    assert(refused("wukongDdr3", "stack=2048").contains("stackcache="))
    assert(refused("ae115fbDdr2", "stack=2048", "stackcache=8192").contains("stackcache="))
  }

  test("a build's summary says the size, and a core with another size is another core to test") {
    for ((c, words) <- Seq(resolve("wukongDdr3") -> 8192, resolve("wukongDdr3", "stackcache=65536") -> 65536)) {
      val summary = JopTopVerilog.configSummary("wukongDdr3", c)
      assert(summary.linesIterator.exists(_.contains(s"Stack cache: on, $words words of stack per core")), summary)
    }
    val (usual, large) = (TestedCores.describe(built(resolve("wukongDdr3"))),
      TestedCores.describe(built(resolve("wukongDdr3", "stackcache=65536"))))
    assert(usual != large)
    assert(large.contains("65536"), large)
  }

  test("a build's directory names it") {
    assert(BuildLayout.default.configName("ae115fbDdr2", Seq("stackcache=131072")) == "ae115fbDdr2-stackcache131072")
  }
}
