// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

/**
 * Which package pins of a Xilinx 7-series device can bring a SINGLE-ENDED
 * clock onto the dedicated clock network (status item 208).
 *
 * Those are the P side of each clock-capable pair -- PIN_FUNC `IO_L<n>P_..._MRCC`
 * or `..._SRCC`. The N side is clock-capable only as half of a differential
 * pair. A single-ended clock on any other pin has no dedicated IBUF -> BUFG
 * route: Vivado stops at Place 30-574 unless the design waives it with
 * `CLOCK_DEDICATED_ROUTE FALSE`, and then routes the clock on general fabric.
 *
 * A board fact, so it is DATA here and the constraint generator derives the
 * waiver from it. It was a per-preset parameter (`rxClkNotClockCapable`), and
 * `xc7a100tDbFull` -- the same board and pin as `xc7a100tDbEth`, which had it
 * -- forgot it and did not place.
 *
 * Generated from Vivado's own device data by `fpga/scripts/clock_capable_pins.tcl`
 * (Vivado 2025.2): `get_package_pins -filter {IS_CLK_CAPABLE == 1}`, P side
 * kept. The pins depend on the die and the package only, not the grade.
 */
object ClockCapablePins {

  private val table: Map[(String, String), Set[String]] = Map(
    // 48 clock-capable, 24 P side
    ("XC7A100T", "FGG676") -> Set(
      "D4", "D18", "D19", "E5", "E17", "E20", "G4", "G5", "G20", "H21", "J23", "K21",
      "L22", "M2", "M21", "N3", "N21", "P4", "P20", "R3", "U21", "U22", "W21", "Y22"),
    // 40 clock-capable, 20 P side
    ("XC7A50T", "FGG484") -> Set(
      "B17", "C18", "D17", "E19", "H3", "H4", "J19", "J20", "K4", "K18",
      "L3", "L19", "R4", "T5", "U20", "V4", "V18", "W19", "Y4", "Y18"),
    // 24 clock-capable, 12 P side
    ("XC7A35T", "FTG256") -> Set(
      "C11", "D4", "D13", "E3", "E11", "E12", "F4", "F5", "N11", "N13", "N14", "P10"))

  /** The pins of `dev` that take a single-ended clock, or None if this table
    * does not know the device -- never a guess. */
  def singleEnded(dev: FpgaDevice): Option[Set[String]] = table.get((dev.die, dev.pkg))
}
