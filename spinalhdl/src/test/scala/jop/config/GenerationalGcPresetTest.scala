// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

/**
 * EVERY PRESET RUNS THE GENERATIONAL COLLECTOR, OR SAYS WHY NOT (status item 3).
 *
 * `GC.init` picks the generational collector when the hardware answers
 * `IO_CARD_SHIFT` with a non-zero shift -- that is, when the preset has a card
 * table -- at any core count. Without one it falls back, safely, to the classic
 * mark-compact, and the boot line says `GC: classic (no card table ...)`. The
 * fallback is silent at build time: nothing fails, the board just runs the slow
 * collector. Sixteen presets did, most of them written in March, months before
 * card tables existed, and the rest DERIVED from a preset that had one and then
 * rebuilt `coreConfig` from a bare `JopCoreConfig()`, dropping it
 * (`wukongSdrAllCu`, `wukongSmpMinimal`).
 *
 * So every preset `JopTopVerilog.resolveBase` accepts -- resolved as `make`
 * resolves it, every system of a two-system design, AS BUILT
 * (`builtCoreConfig`) -- must have a card table, or be listed in `exempt` with
 * the reason it does not. An exemption is checked too: it must name a preset
 * that exists and still lacks one, so the list cannot outlive its reasons.
 *
 * PROVED RED 2026-12-13 on 6d2aec12, naming the nine omissions: wukongAuMatch,
 * ep4cgx150Bram, ep4cgx150BramGc, ep4cgx150BramSerial, auSerial,
 * wukongSdrAllCu, wukongBram, wukongSmpMinimal, xc7a100tDbFull.
 */
class GenerationalGcPresetTest extends AnyFunSuite {

  /** Presets that keep the classic collector ON PURPOSE: preset -> why. */
  val exempt: Map[String, String] = Map(
    "minimum" ->
      "the sizing floor the utilization tables quote: every JopCoreConfig default, which has no card table",
    "max1000Sdram" ->
      "overflows the 10M08 by a third (10,791 of 8,064 LEs) WITHOUT one; a card table waits for a fit (item 84)",
    "ep4ce6Sdram" ->
      "a retired fit study for a 6,272-LE part, no board of ours; it records the March fit, no GC runs on it",
    "colorlightI5Bram" ->
      "the i5's stage-1 BRAM bring-up, EBR-bound (71 %, item 21); its doc declares classic the intended state")

  /** (preset, system name, has a card table) for every system of every preset. */
  private lazy val measured: Seq[(String, String, Boolean)] = for {
    name   <- ConstraintSnapshots.presetNames
    config =  ConstraintSnapshots.resolve(name)
    sys    <- config.resolvedSystems
  } yield (name, sys.name, config.builtCoreConfig(sys, sys.coreConfig).memConfig.hasCardTable)

  test("the presets measured include generational ones on every memory type") {
    // Not vacuous: the check below would pass on an empty list.
    for (p <- Seq("ep4cgx150Serial", "wukongDdr3", "ae115fbDdr2", "colorlightI5Sdram",
                  "ep4cgx150BramSmp", "wukongDualIndependent"))
      assert(measured.exists(m => m._1 == p && m._3), s"$p was not measured as generational: $measured")
  }

  test("every preset has a card table, unless it is exempt with a reason") {
    val classic = measured.collect { case (p, s, false) if !exempt.contains(p) => s"$p ($s)" }.distinct
    assert(classic.isEmpty,
      s"${classic.size} preset(s) build no card table, so GC.init falls back to the classic " +
      s"collector: ${classic.mkString(", ")}. Add `hasCardTable = true` and a " +
      "`cardTableBudgetBytes` (follow the other presets on the same board and memory), " +
      "or list the preset in `exempt` with the reason it stays classic.")
  }

  test("every exemption names a preset that exists and still runs classic GC") {
    val names = ConstraintSnapshots.presetNames.toSet
    val unknown = exempt.keySet -- names
    assert(unknown.isEmpty, s"exempt presets resolveBase does not accept: ${unknown.mkString(", ")}")
    val stale = exempt.keys.filter(p => measured.exists(m => m._1 == p && m._3))
    assert(stale.isEmpty, s"exempt presets that now HAVE a card table -- drop the entry: ${stale.mkString(", ")}")
    val blank = exempt.collect { case (p, r) if r.trim.isEmpty => p }
    assert(blank.isEmpty, s"exemptions with no reason: ${blank.mkString(", ")}")
  }
}
