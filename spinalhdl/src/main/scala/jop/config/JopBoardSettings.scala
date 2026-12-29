// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.Board

/**
 * What JOP does on a board: what it calls its top-level entity there, and
 * whether an SDR build gets the stack cache.
 *
 * JOP's choices, not facts about the board, so they are kept on JOP's side of
 * the hardware layer (status item 173). Until 2026-11-03 they were three
 * fields of Board -- `entityTag`, `entitySuffix` and `useStackCache` -- the
 * last JOP settings there. A board not listed takes the defaults: an entity
 * named by its memory type alone, and no stack cache on SDR.
 *
 * @param entityTag     replaces the memory-type part of the entity name:
 *                      JopCyc5000Top rather than JopSdramTop
 * @param entitySuffix  follows the memory-type part: JopSdramWukongTop, and a
 *                      two-system build's JopDualWukongTop
 * @param useStackCache whether an SDR system gets the stack cache and its
 *                      8192-word spill region per core
 *                      (JopConfig.effectiveUseStackCache)
 * @param smpMethodCache the method cache a system of MANY cores gets in place
 *                      of the default geometry (JopConfig.resolvedSystems)
 * @param registerSdrCmdReady whether an SDR system of several cores takes each
 *                      core's command ready from a register, as every DDR2 one
 *                      does (JopConfig, status item 41)
 * @param migDir        the folder of the board's MIG project, which a DDR3 build
 *                      writes its profile into and checks its clock against
 */
case class JopBoardSettings(
  entityTag: String = "",
  entitySuffix: String = "",
  useStackCache: Boolean = false,
  smpMethodCache: Option[SmpMethodCache] = None,
  registerSdrCmdReady: Boolean = false,
  migDir: Option[String] = None)

/**
 * From `fromCores` cores up, a system on this board whose cores carry the
 * DEFAULT method cache (13/6) is built with `jpcWidth`/`blockBits` instead.
 * Status item 53.
 *
 * The cache is per core and its block COUNT costs LUTs, so the default's cost
 * multiplies with the core count, and where it stops fitting is a property of
 * the part. Hence the board's: the A-E115FB needs 32 blocks to FIT at eight
 * cores and the EP4CGX150 to ROUTE at twelve, while its eight run the default
 * on hardware -- neither is measured against a rule here, so neither has one.
 *
 * A geometry a preset or the `mcache=` switch chose is left alone
 * (`JopCoreConfig.fixedMethodCache`).
 */
case class SmpMethodCache(fromCores: Int, jpcWidth: Int, blockBits: Int) {
  require(fromCores >= 2, s"SmpMethodCache from $fromCores cores: a rule for one core is the default's job")
}

object JopBoardSettings {

  // Each entry is looked up as a board, so one whose file is renamed or goes
  // away is refused here, not left with settings nothing reads.
  private val byName: Map[String, JopBoardSettings] = {
    val entries = Seq(
      Board.named("cyc5000")          -> JopBoardSettings(entityTag = "Cyc5000"),
      Board.named("max1000")          -> JopBoardSettings(entityTag = "Max1000Sdram"),
      Board.named("colorlight-i5")    -> JopBoardSettings(entitySuffix = "I5"),
      Board.named("colorlight-i9plus") -> JopBoardSettings(entitySuffix = "I9Plus", useStackCache = true),
      Board.named("a-e115fb")         -> JopBoardSettings(entitySuffix = "Ae115fb"),
      Board.named("qmtech-xc7k325t")  -> JopBoardSettings(entitySuffix = "K325",
        migDir = Some("fpga/qmtech-xc7k325t")),
      // 14/5 from eight cores: 32 blocks of 512 B, the tuning guide's floor.
      // `wukongDdr3Smp 8 Ddr3_366`, two placements each (2026-12-13):
      //   13/6  54,896 LUTs (86.6 %), WNS -0.112 / -0.299 ns
      //   14/5  51,966 LUTs (82.0 %), WNS +0.019 / +0.042 ns
      // RTL identical to `mcache=14/5`. Six cores keep 13/6: 42,742 LUTs
      // (67.4 %), WNS +0.112 / +0.119 ns. So the step is at eight.
      // SmpMethodCacheTest.
      Board.named("qmtech-wukong-xc7a100t") -> JopBoardSettings(entitySuffix = "Wukong", useStackCache = true,
        smpMethodCache = Some(SmpMethodCache(fromCores = 8, jpcWidth = 14, blockBits = 5)),
        registerSdrCmdReady = true, migDir = Some("fpga/qmtech-xc7a100t-wukong")))
    val names = entries.map(_._1.name)
    require(names.distinct.size == names.size, s"two boards share a name: ${names.diff(names.distinct)}")
    entries.map { case (b, s) => b.name -> s }.toMap
  }

  /** JOP's settings for `board`. */
  def of(board: Board): JopBoardSettings = byName.getOrElse(board.name, JopBoardSettings())
}
