// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.FpgaDevice
import hw.binding.XdcLine._
import org.scalatest.funsuite.AnyFunSuite

/**
 * The Vivado lines a design asks for beside its pins render in Vivado's syntax
 * (status item 216, step 4.3), and the route waiver follows from the pin:
 * written for a clock on an ordinary pin, nothing on a clock-capable one, and
 * a clock with no pin refused. JOP's outputs are held byte for byte by the
 * constraint snapshots; this holds the renderer for any design.
 *
 * PROVED RED 2026-12-25: with the waiver written whatever the pin, the
 * clock-capable case failed.
 */
class XdcLineTest extends AnyFunSuite {
  private val fpga = FpgaDevice.XC7A100T
  private def render(lines: XdcLine*)(ballOf: String => Option[String] = _ => None) =
    XdcLine.render(lines, fpga, ballOf, "a test top")

  test("each primitive in Vivado's syntax") {
    assert(render(Comment("why"), Blank)() == "# why\n\n")
    assert(render(CreateClock("e_rxc", BigDecimal(8), "e_rxc"))() ==
      "create_clock -period 8.000 -name e_rxc [get_ports {e_rxc}]\n")
    assert(render(AsyncClock("clk_eth_pll"))() == "set_clock_groups -asynchronous -group [get_clocks clk_eth_pll]\n")
    assert(render(InputDelay("e_rxc", max = true, BigDecimal("2.8"), fallingEdge = true, addDelay = true,
      Seq("e_rxd[*]", "e_rxctl")))() ==
      "set_input_delay -clock [get_clocks e_rxc] -clock_fall -max 2.800 -add_delay [get_ports {e_rxd[*] e_rxctl}]\n")
    assert(render(InputDelay("e_rxc", max = false, BigDecimal("1.2"), fallingEdge = false, addDelay = false,
      Seq("e_rxd[*]")))() == "set_input_delay -clock [get_clocks e_rxc] -min 1.200 [get_ports {e_rxd[*]}]\n")
    assert(render(FalsePath(from = true, Seq("a", "b")), FalsePath(from = false, Seq("c")))() ==
      "set_false_path -from [get_ports {a b}]\nset_false_path -to [get_ports {c}]\n")
    assert(render(IoRegister("sdram_DQ[*]"))() == "set_property IOB TRUE [get_ports {sdram_DQ[*]}]\n")
  }

  test("a clock on an ordinary pin is waived; on a clock-capable pin it is not") {
    // D4 is the P side of a clock-capable pair on the XC7A100T FGG676; A1 is not.
    assert(render(ClockRouteWaiver("e_rxc"))(_ => Some("D4")) == "")
    assert(render(ClockRouteWaiver("e_rxc"))(_ => Some("A1")) ==
      "# e_rxc is on A1, which cannot take a clock: a general route to its BUFG\n" +
        "set_property CLOCK_DEDICATED_ROUTE FALSE [get_nets e_rxc_IBUF]\n")
  }

  test("a clock with no pin is refused, not waived blind") {
    val e = intercept[IllegalArgumentException](render(ClockRouteWaiver("e_rxc"))())
    assert(e.getMessage.contains("a test top: clock port e_rxc has no pin"), e.getMessage)
  }
}
