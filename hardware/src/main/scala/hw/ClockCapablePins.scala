// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

/**
 * Which package pins of each device take a SINGLE-ENDED clock on a dedicated
 * route to the global clock network (status items 208, 209), and the pins this
 * project has accepted as clock inputs WITHOUT one.
 *
 * A board fact, so it is DATA here: the constraint generator derives Vivado's
 * waiver from it, and `ClockPinTest` / `PhyClockPinTest` hold every preset's
 * board and PHY clocks to it. The pins depend on the die and the package only,
 * not the grade. Each vendor's rows come from that vendor's own device data:
 *
 *   - Xilinx 7-series: the P side of each clock-capable pair (`IO_L<n>P_..._MRCC`
 *     or `_SRCC`); the N side is clock-capable only as half of a differential
 *     pair. `fpga/scripts/clock_capable_pins.tcl` (Vivado 2025.2).
 *   - Altera: the dedicated clock inputs, both sides of each pair -- CLKn,
 *     CLKnp/CLKnn, CLKIOn. `fpga/scripts/clock_capable_pins_quartus.tcl`
 *     (Quartus 18.1's device database).
 *   - Lattice ECP5: the TRUE side of each primary clock pair (PCLKTn_m) and of
 *     each PLL input pair (GPLLnT_IN). `fpga/scripts/clock_capable_pins_ecp5.py`
 *     (Project Trellis's iodb.json).
 *
 * WHY IT MATTERS DIFFERENTLY BY VENDOR. A single-ended clock on any other pin
 * has no dedicated route. Vivado stops at Place 30-574 unless the design waives
 * it with `CLOCK_DEDICATED_ROUTE FALSE`; that waiver was a per-preset flag
 * (`rxClkNotClockCapable`), and `xc7a100tDbFull` -- the same board and pin as
 * `xc7a100tDbEth`, which had it -- forgot it and did not place, so it is now
 * derived from this table. Quartus and nextpnr say nothing: they carry the
 * clock to a global through general routing, with the extra delay and skew,
 * and the build is silent. So on those a clock on an ordinary pin must be
 * listed in `acceptedOrdinary` with its reason.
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
    // 64 clock-capable, 32 P side (Vivado 2026.2, the first here with the part)
    ("XC7K325T", "FFG676") -> Set(
      "AA3", "AA4", "AA9", "AA10", "AA17", "AA23", "AB2", "AB11", "AB16", "AB17", "AC4", "AC9",
      "AC18", "AC23", "C12", "D23", "E10", "E11", "E18", "F17", "F22", "G11", "G17", "G22",
      "G24", "H17", "N21", "P23", "R21", "R22", "Y22", "Y23"),
    // 24 clock-capable, 12 P side
    ("XC7A35T", "FTG256") -> Set(
      "C11", "D4", "D13", "E3", "E11", "E12", "F4", "F5", "N11", "N13", "N14", "P10"),

    // Altera: every dedicated clock input, p and n sides
    ("EP4CGX150", "DF27") -> Set(
      "A14", "AF13", "AF14", "B14", "L9", "L10", "L14", "L15", "N25", "N26", "P26", "R26",
      "T9", "T10", "T14", "T15"),
    ("EP4CE115", "F23") -> Set(
      "A11", "A12", "AA11", "AA12", "AB11", "AB12", "B11", "B12", "G1", "G21", "G22",
      "T1", "T2", "T21", "T22"),
    ("5CEBA2", "U15") -> Set(
      "F6", "F9", "F10", "F11", "F12", "F14", "G6", "G14", "N13", "P13", "R11", "T11", "T12", "U12"),
    ("10M08SA", "U169") -> Set("E13", "F13", "G5", "G9", "G10", "H4", "H5", "H6"),
    ("10M08SA", "E144") -> Set("26", "27", "28", "29", "88", "89", "90", "91"),
    ("EP4CE6", "E22") -> Set("23", "24", "25", "88", "89", "90", "91"),

    // Lattice ECP5 (CABGA381): PCLKT and GPLLnT_IN
    ("LFE5U-25F", "BG381") -> Set(
      "A10", "B11", "B12", "D11", "F2", "G2", "G3", "H2", "J19", "J20", "L19", "L20", "P3", "U16"))

  /** The pins of `dev` that take a single-ended clock, or None if this table
    * does not know the device -- never a guess. */
  def singleEnded(dev: FpgaDevice): Option[Set[String]] = table.get((dev.die, dev.pkg))

  /** A board's pin as the package names it: the Altera boards spell theirs as
    * Quartus assigns them, `PIN_B14`. */
  def packagePin(pin: String): String = pin.stripPrefix("PIN_")

  /** Clock inputs on ORDINARY pins of an Altera or Lattice device, accepted on
    * purpose: (die, package, pin) -> why. Each is a board's routing that this
    * project lives with, not a pin to copy. (Xilinx needs no entry: Vivado
    * refuses such a clock, and the XDC waiver says so in the build itself.) */
  private val accepted: Map[(String, String, String), String] = Map(
    // The QMTECH EP4CGX150 core module brings the DB_FPGA's J3 to these balls;
    // both DB versions (V4, V5) use them. Nothing on the module routes a J3
    // pin to a clock input.
    ("EP4CGX150", "DF27", "B10") ->
      ("the DB_FPGA's RX_CLK (J3:37). At 1 Gb/s this ball picks up an extra edge when six or " +
        "more RXD lines rise together (item 166), so the EP4CGX150 presets run MII at 100 Mb/s, " +
        "clean on the V4 and V5; ep4cgx150DbV5Eth keeps GMII to reproduce the fault"),
    ("EP4CGX150", "DF27", "B17") ->
      ("the DB_FPGA's TX_CLK (J3:22), the PHY's 25 MHz transmit clock in MII -- the mode item " +
        "166 moved these presets to; verified clean on the V4 and V5"),
    // The A-E115FB's bottom board brings the 88E1111's RX_CLK to an ordinary
    // row pin; it cannot feed a PLL either (Quartus error 176554).
    ("EP4CE115", "F23", "P5") ->
      ("the A-E115FB bottom board's RX_CLK (88E1111, GMII). Clean at 1 Gb/s, " +
        "ae115fbDdr2Eth 2026-10-12 (docs/boards/ep4ce115-ddr2-board.md)"))

  /** Why `pin` of `dev` is accepted as a clock input without a dedicated route,
    * if it is. */
  def acceptedOrdinary(dev: FpgaDevice, pin: String): Option[String] = accepted.get((dev.die, dev.pkg, packagePin(pin)))

  /** Every accepted exception, as (die, package, pin). */
  def acceptedOrdinaryPins: Set[(String, String, String)] = accepted.keySet
}
