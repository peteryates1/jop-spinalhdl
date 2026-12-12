// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import hw._
import jop.generate.XdcGenerator

/**
 * A PHY clock on a pin that cannot take a clock gets Vivado's waiver, and
 * only such a clock does (status item 208).
 *
 * The Ethernet PHY's clocks -- `e_rxc` always, `e_txc` in MII -- come in on
 * whatever pin the board routed them to. On a pin that is not the P side of a
 * clock-capable pair there is no dedicated route to a BUFG, and Vivado stops
 * at Place 30-574 unless the XDC carries
 * `set_property CLOCK_DEDICATED_ROUTE FALSE [get_nets <port>_IBUF]`. On a pin
 * that IS clock-capable the same line would only hide a misplacement.
 *
 * It was a per-preset flag, and `xc7a100tDbFull` -- the same board and pin as
 * `xc7a100tDbEth`, which set it -- did not, and did not place. So this holds
 * every Xilinx preset's generated XDC to the board's pin data
 * (`hw.ClockCapablePins`): waiver present exactly when the clock's package
 * pin cannot take one.
 */
class PhyClockPinTest extends AnyFunSuite {

  private val phyClocks = Seq("e_rxc", "e_txc")

  private case class Checked(preset: String, port: String, pin: String, capable: Boolean)

  private lazy val checked: Seq[Checked] =
    ConstraintSnapshots.snapshotted.flatMap { name =>
      val config = ConstraintSnapshots.resolve(name)
      if (config.fpgaFamily.manufacturer != Manufacturer.Xilinx) Nil
      else {
        val xdc = XdcGenerator.generate(config)
        phyClocks.flatMap { port =>
          val created = raw"create_clock\b[^\n]*\[get_ports \{$port\}\]".r.findFirstIn(xdc).isDefined
          if (!created) Nil
          else {
            val pin = raw"set_property PACKAGE_PIN (\S+) \[get_ports \{$port\}\]".r
              .findFirstMatchIn(xdc).map(_.group(1)).getOrElse(
                fail(s"$name: $port has a clock but no PACKAGE_PIN"))
            val pins = ClockCapablePins.singleEnded(config.fpga).getOrElse(
              fail(s"$name: no clock-capable pin data for ${config.fpga.die} ${config.fpga.pkg} " +
                "-- add it to hw.ClockCapablePins (fpga/scripts/clock_capable_pins.tcl)"))
            val waived = xdc.contains(s"set_property CLOCK_DEDICATED_ROUTE FALSE [get_nets ${port}_IBUF]")
            val capable = pins.contains(pin)
            withClue(s"$name: $port is on $pin, ${if (capable) "" else "NOT "}clock-capable, ") {
              assert(waived == !capable,
                if (capable) "and the XDC waives its dedicated route"
                else "and the XDC does not waive its dedicated route (Vivado Place 30-574)")
            }
            Seq(Checked(name, port, pin, capable))
          }
        }
      }
    }

  test("every Xilinx preset's PHY clock is waived exactly when its pin cannot take a clock") {
    assert(checked.nonEmpty)
  }

  test("the check is not vacuous: both outcomes occur, on the presets that set the rule") {
    val byPreset = checked.groupBy(_.preset)
    // the DB_FPGA's RX_CLK: J3:37 -> L5 on the XC7A100T core board, ordinary I/O
    assert(byPreset.get("xc7a100tDbEth").exists(_.exists(c => c.port == "e_rxc" && !c.capable)))
    // and in MII on the same board (xc7a100tDbFull, item 170): both clocks
    assert(byPreset.get("xc7a100tDbFull").exists(cs => phyClocks.forall(p => cs.exists(c => c.port == p && !c.capable))))
    // MII: both clocks on ordinary pins (TX_CLK J3:22 -> D1)
    assert(byPreset.get("xc7a100tDbMii").exists(cs => phyClocks.forall(p => cs.exists(c => c.port == p && !c.capable))))
    // and at least one board whose PHY clock is on a clock-capable pin
    assert(checked.exists(_.capable), s"no PHY clock on a clock-capable pin among: $checked")
  }

  test("the pin data: P side only, and the pins the boards' comments name") {
    val a100 = ClockCapablePins.singleEnded(FpgaDevice.XC7A100T).get
    assert(a100.size == 24 && !a100.contains("L5") && !a100.contains("D1"))
    assert(ClockCapablePins.singleEnded(FpgaDevice.XC7A50T).get.size == 20)
    assert(ClockCapablePins.singleEnded(FpgaDevice.XC7A35T).get.size == 12)
    // the grade does not change the package's pins
    assert(ClockCapablePins.singleEnded(FpgaDevice.XC7A100T.withGrade(2)).contains(a100))
  }
}
