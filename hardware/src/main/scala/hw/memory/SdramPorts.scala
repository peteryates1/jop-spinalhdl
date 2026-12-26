// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.memory

import spinal.lib.memory.sdram.SdramLayout

import hw.binding.{PortDir, PortRequest}

/** An SDR SDRAM's top-level ports, on the chip's signals. JOP's tops and any
  * other design's have the same names (status items 216 and 220). */
object SdramPorts {
  /** The chip's clock, on `sdram_clk`. */
  val clock: PortRequest = PortRequest.bool("CLK", "sdram_clk", PortDir.Out).copy(drive = Some(8))

  /** The rest: spinal.lib's SdramInterface, field by field in its own order,
    * each named `sdram_<field>` and carried on the chip's signals (A<i>, BA<i>,
    * DQ<i>, DQM<i>, CAS_n, CKE, CS_n, RAS_n, WE_n). The widths are the layout's:
    * a 16-bit chip has DQ0-DQ15 and DQM0-DQM1. A top names its SdramInterface
    * by these (`Request.adopt`). */
  def signals(layout: SdramLayout): Seq[(String, PortRequest)] = {
    def bus(field: String, dir: PortDir, prefix: String, n: Int, mA: Int) =
      field -> PortRequest.bus(s"sdram_$field", dir, (0 until n).map(i => s"$prefix$i")).copy(drive = Some(mA))
    def one(field: String, signal: String, mA: Int) =
      field -> PortRequest.bool(signal, s"sdram_$field", PortDir.Out).copy(drive = Some(mA))
    // The bus and its strobes at 8 mA; DQM, CKE and CSn -- strapped off on
    // the Colorlight modules, where they are parked -- at 4.
    Seq(
      bus("ADDR", PortDir.Out, "A", layout.chipAddressWidth, 8),
      bus("BA", PortDir.Out, "BA", layout.bankWidth, 8),
      bus("DQ", PortDir.InOut, "DQ", layout.dataWidth, 8),
      bus("DQM", PortDir.Out, "DQM", layout.bytePerWord, 4),
      one("CASn", "CAS_n", 8), one("CKE", "CKE", 4), one("CSn", "CS_n", 4), one("RASn", "RAS_n", 8),
      one("WEn", "WE_n", 8))
  }
}
