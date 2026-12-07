// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.memory.JopMemoryConfig
import jop.system.JopTopVerilog

/**
 * WHAT A PRESET SAYS IS WHAT GETS BUILT -- status item 130.
 *
 * `JopConfig.builtCoreConfig` decides five fields itself: `burstLen`,
 * `stackRegionWordsPerCore` and `useStackCache` from the memory type, core
 * count and board, and on DDR `addressWidth` and `mainMemSize` from the memory
 * device. Until 2026-12 it overwrote whatever the preset said, without a word:
 * `ep4cgx150DbFull` declared `burstLen = 4` and a 1024-word spill region, and
 * was built with neither. So the preset, and anything that read it -- a
 * harness, the build summary, a person -- described another machine.
 *
 * A field a preset leaves at its default is the build's to derive. One it SETS
 * must be what is built, or the preset is lying.
 */
class PresetIsBuiltTest extends AnyFunSuite {

  /** Every preset, found as BoardClockTest finds them: there is no registry. */
  private val presets: Seq[(String, JopConfig)] = JopConfig.getClass.getMethods.toSeq
    .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig])
    .map(m => m.getName -> m.invoke(JopConfig).asInstanceOf[JopConfig])
    .sortBy(_._1)

  private val default = JopMemoryConfig()

  test("the presets are found") {
    assert(presets.map(_._1).contains("ep4cgx150DbFull") && presets.size > 40,
      s"found ${presets.size} presets")
  }

  test("no preset sets a field the build overrides to something else") {
    val lies = for {
      (name, config) <- presets
      sys <- config.systems
      cc <- sys.coreConfigs.distinct
      built = config.builtCoreConfig(sys, cc)
      (field, said, isDefault, got) <- Seq(
        ("burstLen", cc.memConfig.burstLen, cc.memConfig.burstLen == default.burstLen, built.memConfig.burstLen),
        ("stackRegionWordsPerCore", cc.memConfig.stackRegionWordsPerCore,
          cc.memConfig.stackRegionWordsPerCore == default.stackRegionWordsPerCore, built.memConfig.stackRegionWordsPerCore),
        ("addressWidth", cc.memConfig.addressWidth, cc.memConfig.addressWidth == default.addressWidth, built.memConfig.addressWidth),
        ("mainMemSize", cc.memConfig.mainMemSize, cc.memConfig.mainMemSize == default.mainMemSize, built.memConfig.mainMemSize),
        ("useStackCache", cc.useStackCache, !cc.useStackCache, built.useStackCache))
      if !isDefault && said != got
    } yield s"$name [${sys.name}]: $field = $said, built $got"
    assert(lies.isEmpty, s"${lies.size} preset field(s) discarded by the build:\n  " + lies.mkString("\n  "))
  }

  test("the build summary reports the stack cache as BUILT") {
    val wrong = for {
      (name, config) <- presets
      summary = JopTopVerilog.configSummary(name, config)
      sys <- config.resolvedSystems
      built = config.builtCoreConfig(sys, sys.coreConfig)
      p = if (config.resolvedSystems.length > 1) s"[${sys.name}] " else ""
      says = summary.linesIterator.exists(l => l.contains(s"${p}Stack cache: on"))
      if says != built.useStackCache
    } yield s"$name${if (p.isEmpty) "" else " " + p.trim}: summary says ${if (says) "on" else "nothing"}, built ${built.useStackCache}"
    assert(wrong.isEmpty, s"${wrong.size} summary(ies) wrong:\n  " + wrong.mkString("\n  "))
  }
}
