// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import hw._
import jop.generate.{PinAssignment, PinResolver, TimingConstraints}

/**
 * Every clock a preset brings in -- the board's oscillator and the Ethernet
 * PHY's clocks -- is on one of its device's dedicated clock inputs, or on a
 * pin this project has accepted as an exception, with its reason (status
 * item 209).
 *
 * Only Vivado refuses a clock on an ordinary pin (Place 30-574), and
 * `PhyClockPinTest` holds the Xilinx PHY clocks to the waiver derived for
 * it. Quartus and nextpnr ACCEPT such a clock without a word and carry it to
 * a global network through general routing, with the delay and skew that
 * costs -- the EP4CGX150's RX_CLK on B10 is one of item 166's suspects. So on
 * Altera and Lattice an ordinary pin fails here unless it is listed in
 * `hw.ClockCapablePins.acceptedOrdinary`: a new board's clock on ordinary I/O
 * is a decision, not a silence. On Xilinx the board clock must be on a
 * dedicated input (nothing waives it); its PHY clocks are `PhyClockPinTest`'s.
 *
 * The clock inputs are the design's own: its board clock port and every port
 * `TimingConstraints` creates a clock on, at the pins the generators assign.
 */
class ClockPinTest extends AnyFunSuite {

  private case class ClockPin(preset: String, dev: FpgaDevice, port: String, board: Boolean,
                              pin: String, dedicated: Boolean, accepted: Option[String])

  private lazy val clockPins: Seq[ClockPin] =
    ConstraintSnapshots.snapshotted.flatMap { name =>
      val config = ConstraintSnapshots.resolve(name)
      val pins = PinAssignment(PinResolver.clockFpgaPin(config), config.clockPort) +:
        PinResolver.devicePins(config.assembly, config.devices)
      val ports = (config.clockPort +: TimingConstraints.forConfig(config).clocks.map(_.port)).distinct
      val dedicated = ClockCapablePins.singleEnded(config.fpga).getOrElse(
        fail(s"$name: no clock-pin data for ${config.fpga.die} ${config.fpga.pkg} -- add it to " +
          "hw.ClockCapablePins (fpga/scripts/clock_capable_pins*.{tcl,py})"))
      ports.map { port =>
        val pin = ClockCapablePins.packagePin(pins.find(_.verilogPort == port).map(_.fpgaPin).getOrElse(
          fail(s"$name: clock port $port has no pin on ${config.assembly.name}")))
        ClockPin(name, config.fpga, port, port == config.clockPort, pin, dedicated.contains(pin),
          ClockCapablePins.acceptedOrdinary(config.fpga, pin))
      }
    }

  private def describe(c: ClockPin) = s"${c.preset}: ${c.port} on ${c.dev.die} ${c.dev.pkg} pin ${c.pin}"

  test("every Altera and Lattice clock is on a dedicated clock input, or an accepted exception") {
    val silent = clockPins.filter(c =>
      c.dev.family.manufacturer != Manufacturer.Xilinx && !c.dedicated && c.accepted.isEmpty)
    assert(silent.isEmpty,
      "clocks on ORDINARY I/O, which Quartus and nextpnr route through fabric without a word -- " +
        "move the clock, or accept the pin with its reason in hw.ClockCapablePins.acceptedOrdinary:\n  " +
        silent.map(describe).mkString("\n  "))
  }

  test("every Xilinx board clock is on a clock-capable pin (no waiver covers it)") {
    val bad = clockPins.filter(c => c.dev.family.manufacturer == Manufacturer.Xilinx &&
      c.board && !c.dedicated)
    assert(bad.isEmpty, bad.map(describe).mkString("\n  "))
  }

  test("an accepted exception is a pin that needs one, and one a preset uses") {
    val used = clockPins.filter(_.accepted.isDefined)
    assert(used.forall(!_.dedicated), "accepted, but the pin IS a dedicated clock input: " +
      used.filter(_.dedicated).map(describe).mkString(", "))
    val unused = ClockCapablePins.acceptedOrdinaryPins.filterNot { case (die, pkg, pin) =>
      clockPins.exists(c => c.dev.die == die && c.dev.pkg == pkg && c.pin == pin)
    }
    assert(unused.isEmpty, s"accepted exceptions no preset's clock uses: $unused")
  }

  test("the check is not vacuous: each vendor has clocks checked, and both outcomes occur") {
    for (m <- Seq(Manufacturer.Altera, Manufacturer.Xilinx, Manufacturer.Lattice))
      assert(clockPins.exists(_.dev.family.manufacturer == m), s"no $m clock checked")
    // the EP4CGX150 board clock is CLKIO9 (B14); its DB's RX_CLK is ordinary column I/O (B10)
    assert(clockPins.exists(c => c.preset == "ep4cgx150Serial" && c.port == "clk_in" && c.pin == "B14" && c.dedicated))
    assert(clockPins.exists(c => c.preset == "ep4cgx150DbFull" && c.port == "e_rxc" && c.pin == "B10" && !c.dedicated))
    // the i5's RX clock is on PCLKT3_0 (L19), its oscillator on the PLL input LLC_GPLL0T_IN (P3)
    assert(clockPins.exists(c => c.preset == "colorlightDbI5Eth" && c.port == "e_rxc" && c.pin == "L19" && c.dedicated))
    assert(clockPins.exists(c => c.preset == "colorlightI5Sdram" && c.port == "clk_in" && c.pin == "P3" && c.dedicated))
  }

  test("the pin data: the counts each vendor's tool reports, and no complement side on ECP5") {
    def n(d: FpgaDevice) = ClockCapablePins.singleEnded(d).get.size
    assert(n(FpgaDevice.EP4CGX150DF27) == 16 && n(FpgaDevice.EP4CE115F23) == 15 &&
      n(FpgaDevice.`5CEBA2U15`) == 14 && n(FpgaDevice.`10M08SAU169`) == 8 &&
      n(FpgaDevice.`10M08SAE144`) == 8 && n(FpgaDevice.EP4CE6E22) == 7 && n(FpgaDevice.LFE5U25F) == 14)
    val i5 = ClockCapablePins.singleEnded(FpgaDevice.LFE5U25F).get
    // PCLKC3_0 (M19) and LLC_GPLL0C_IN (P4) are the complement sides
    assert(!i5.contains("M19") && !i5.contains("P4"))
    // the grade does not change the package's pins
    assert(ClockCapablePins.singleEnded(FpgaDevice.EP4CGX150DF27.withGrade(7, 'I')) ==
      ClockCapablePins.singleEnded(FpgaDevice.EP4CGX150DF27))
  }
}
