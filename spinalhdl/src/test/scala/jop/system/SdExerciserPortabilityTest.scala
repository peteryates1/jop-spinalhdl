// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import jop.config._
import hw._

/**
 * The SD exerciser must elaborate on every FPGA family, from one source.
 *
 * It could not before: `SdSpiExerciserTop` instantiated `DramPll()` directly --
 * an Altera altpll blackbox -- so the design was nailed to one vendor by its
 * CLOCK, not by anything to do with SD. Its SD pins already resolved on all
 * three boards (see BoardDesignTest); it was the clock that could not move.
 *
 * Taking the PLL from the board fixed that -- and since status item 173 from
 * the design, built by its FPGA family -- and this test is what keeps
 * it fixed. A future top that reaches for a vendor primitive directly will pass
 * on its home board and fail here. Since 2026-11-02 (status item 173) a board
 * whose FPGA family has a PLL builder declares no PLL: on the i5 the exerciser
 * defines its own -- CLK25M in, its 40 MHz out -- and the ECP5 family builds
 * it, instead of borrowing JOP's three-output pll_jop_i5. Likewise on the
 * EP4CGX150 since step 7c, where the ALTPLL builder makes it in place of
 * DramPllGen's dram_pll, and on the Wukong since step 8b, where clk_wiz makes
 * it in place of the BRAM design's `bram_clk` IP.
 */
class SdExerciserPortabilityTest extends AnyFunSuite {

  private val boards: Seq[(String, Board, Int, String)] = Seq(
    ("EP4CGX150 (Altera Cyclone IV GX)", Board.named("qmtech-ep4cgx150"), 80,  "pll_sys_80mhz"),
    ("Wukong (Xilinx Artix-7)",          Board.named("qmtech-wukong-xc7a100t"), 100,  "pll_sys_100mhz"),
    ("Colorlight i5 (Lattice ECP5)",     Board.named("colorlight-i5"),    40,  "pll_sys_40mhz"))

  for ((label, board, mhz, primitive) <- boards) {
    test(s"SD SPI exerciser elaborates on $label") {
      val dir = java.nio.file.Files.createTempDirectory("sdport").toString
      SpinalConfig(
        mode = Verilog,
        targetDirectory = dir,
        defaultClockDomainFrequency = FixedFrequency(HertzNumber(mhz * 1000000L))
      ).generate(SdSpiExerciserTop(board, mhz))

      val v = scala.io.Source.fromFile(s"$dir/SdSpiExerciserTop.v").mkString
      // Not merely "it elaborated" -- it must instantiate THIS family's PLL.
      assert(v.contains(primitive),
        s"expected the $label PLL primitive '$primitive' in the netlist")
    }
  }
}
