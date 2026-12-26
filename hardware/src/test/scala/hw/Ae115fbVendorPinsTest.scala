// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw

import org.scalatest.funsuite.AnyFunSuite

/**
 * The A-E115FB's SD card and SMA connectors, as the vendor's 2019 pin table
 * gives them (status item 216, step 2: the board data right before it moves).
 *
 * The table is `E115 Board  bottom PIN IO 底板管脚.xls` in the vendor's
 * A-E115FB_bottom_2019 package: rows "SD0".."SD3", "SCMD", "SCLK" and "SD_IN"
 * (card detect, low with a card in, which lights D6), and "SMA1 CLK IN",
 * "SMA2 CLK IN", "SMA3 PLL OUT", "SMA4 PLL OUT". Read 2026-12-25 from the
 * workbook's cells, not from `strings`, so the order is the table's. For the SD
 * card it agrees, ball for ball, with docs/boards/ep4ce115-ddr2-board.md's SD
 * table (the socket's pins). Neither has run on the board.
 */
class Ae115fbVendorPinsTest extends AnyFunSuite {

  private def mapping(part: String): Map[String, String] =
    Board.named("a-e115fb").devices.find(_.part == part).map(_.mapping)
      .getOrElse(fail(s"the A-E115FB declares no $part"))

  test("the SD card is on the balls the vendor's table gives, DAT0-DAT3 in its order") {
    assert(mapping("SD_CARD") == Map(
      "DAT0" -> "PIN_A6", "DAT1" -> "PIN_A7", "DAT2" -> "PIN_C8", "DAT3" -> "PIN_D7",
      "CMD" -> "PIN_B7", "CLK" -> "PIN_B6", "CD" -> "PIN_C6"))
  }

  test("the four SMA connectors are on the balls the vendor's table gives") {
    assert(mapping("SMA") == Map(
      "SMA1_CLK_IN" -> "PIN_G22", "SMA2_CLK_IN" -> "PIN_G21",
      "SMA3_PLL_OUT" -> "PIN_E5", "SMA4_PLL_OUT" -> "PIN_E6"))
  }
}
