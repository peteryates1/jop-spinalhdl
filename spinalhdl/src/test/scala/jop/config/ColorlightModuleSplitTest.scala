// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import hw._
import jop.generate.{LpfGenerator, PinResolver, XdcGenerator}

/**
 * Colorlight modules and the boards they plug into are separate Boards, so any
 * module can sit on any base board (2026-10-10). This pins down what that
 * means, for every pairing that exists:
 *
 *   i5  module on the i5/i9 ext board      -- colorlightI5Sdram, on hardware
 *   i9+ module on the Atari 800 base board -- colorlightDbI9PlusSdram, on hardware
 *   i5  module on the Atari 800 base board -- colorlightDbI5Sdram, on the
 *       SECOND base board (its own stamp, so its own aliases); the balls come
 *       from the two SODIMM tables
 *
 * The split itself was checked by regenerating RTL, constraints, summary and
 * hw_verify descriptor for the four existing configs before and after: the
 * constraints are byte-identical, the Verilog is identical once SpinalHDL's
 * source-line name tags are normalised, and only the summary/descriptor board
 * NAME changed (colorlight-db-i9plus -> colorlight-i9plus, the module).
 */
class ColorlightModuleSplitTest extends AnyFunSuite {

  private def pins(constraints: String, re: scala.util.matching.Regex): Map[String, String] =
    re.findAllMatchIn(constraints).map(m => m.group(2) -> m.group(1)).toMap
  private val xdcPin = """set_property PACKAGE_PIN (\S+) \[get_ports \{([^}]+)\}\]""".r
  private val lpfPin = """LOCATE COMP "([^"]+)" SITE "([^"]+)";""".r
  private def lpfPins(lpf: String): Map[String, String] =
    lpfPin.findAllMatchIn(lpf).map(m => m.group(1) -> m.group(2)).toMap

  /** The i5 on the Atari base board: its preset, looked up by name so that,
    * before the preset existed, this failed at run time rather than not
    * compiling. */
  private def i5OnAtariBase = jop.system.JopTopVerilog.resolvePreset("colorlightDbI5Sdram")

  test("every base-board pin resolves on every module it can carry") {
    val pairs = Seq(SystemAssembly.named("colorlight-i5"), SystemAssembly.named("colorlight-db-i9plus"), SystemAssembly.named("colorlight-db-i5"))
    val unresolved = for {
      a <- pairs
      b <- a.boards if !b.hasFpga
      ref <- b.devices.flatMap(_.mapping.values) ++ b.parkedPins.values
      if a.resolvePin(ref).isEmpty
    } yield s"${a.name}: ${b.name} $ref"
    // PinResolver drops a pin that does not resolve, so a missing SODIMM pin
    // would build a design with the port silently unconstrained.
    assert(unresolved.isEmpty, unresolved.mkString("\n"))
  }

  test("the i9+'s SODIMM table has every pin that reaches the FPGA, as the cluster carrier's pin plan does") {
    // The plan's pads.csv was checked against wuxx's table and Vivado's package
    // data. Until 2026-12-30 the module's table stopped at 156, and a base board
    // that used 159-198 could not have named its pins.
    val src = scala.io.Source.fromFile("fpga/cluster-carrier-mesh/plan/pads.csv")
    val plan = try src.getLines().drop(1).map(_.split(",")).map(f => f(0).toInt -> f(1)).toMap finally src.close()
    assert(plan.size == 150 && plan(53) == plan(51), "pin 53 is the second pin of 51's ball")
    val table = Board.named("colorlight-i9plus").connectors("SODIMM")
    val wrong = (plan - 53).toSeq.sorted.filter { case (pin, ball) => !table.get(pin).contains(ball) }
    assert(wrong.isEmpty, wrong.mkString("missing or different: ", " ", ""))
    assert((table.keySet -- plan.keySet).isEmpty)
    assert(table.values.toSet.size == table.size, "a ball has two pins")
  }

  test("i5 on its ext board: DAPLink console J17/H18, the module's LED, parking on 69-79") {
    val lpf = LpfGenerator.generate(Presets("colorlightI5Sdram"))
    val p = lpfPins(lpf)
    assert(p.get("ser_txd").contains("J17") && p.get("ser_rxd").contains("H18"), p)
    assert(p.get("led[0]").contains("U16"), p)
    assert(SystemAssembly.named("colorlight-i5").ledCount == 1 && !SystemAssembly.named("colorlight-i5").ledActiveHigh)
    assert(Seq("sdram_CKE" -> "U18", "sdram_CSn" -> "U17", "sdram_DQM[0]" -> "P18",
      "sdram_DQM[3]" -> "M18").forall { case (k, v) => p.get(k).contains(v) }, p)
    // The ext board has no module fitted (the only i5 is on the Atari base), so no unit.
    assert(jop.setup.Instances.forAssembly(SystemAssembly.named("colorlight-i5")).isEmpty)
  }

  test("i9+ on the Atari base: the base board's console, eight LEDs, reset and aliases") {
    val p = pins(XdcGenerator.generate(Presets("colorlightDbI9PlusSdram")), xdcPin)
    assert(p.get("ser_txd").contains("AB21") && p.get("ser_rxd").contains("Y21"), p)
    assert((0 until 8).map(i => p(s"led[$i]")) == Seq("M1", "L1", "K1", "J1", "H3", "U1", "V5", "U5"), p)
    assert(p.get("resetn").contains("P5"), p)
    val a = SystemAssembly.named("colorlight-db-i9plus")
    assert(a.ledCount == 8 && a.ledActiveHigh)
    // Its unit's probe and console are the instance's, not the design's.
    val unit = jop.setup.Instances.forAssembly(a).map(_.access).get
    assert(unit.probeAlias.contains("colorlight-db") && unit.consoleAlias.contains("colorlight-db-0"))
    assert(a.fpgaBoard.name == "colorlight-i9plus")
  }

  test("i5 on the Atari base: the SAME base board, the i5's balls") {
    // Expected balls: boards/colorlight-i5.toml's SODIMM table at the base board's SODIMM pins
    // (153/155 console, 66..50 LEDs, 42 reset, 57..67 parking), which also
    // match the i5 column of the base board review's pinmap.csv.
    val p = lpfPins(LpfGenerator.generate(i5OnAtariBase))
    assert(p.get("ser_txd").contains("E1") && p.get("ser_rxd").contains("F2"), p)
    assert((0 until 8).map(i => p(s"led[$i]")) == Seq("T3", "M3", "T2", "N3", "N2", "M1", "V1", "W1"), p)
    assert(Seq("sdram_CKE" -> "T18", "sdram_CSn" -> "R18", "sdram_DQM[0]" -> "R17",
      "sdram_DQM[3]" -> "T17").forall { case (k, v) => p.get(k).contains(v) }, p)
    // The module's own LED is NOT driven here -- the base board's eight are.
    assert(!p.values.exists(_ == "U16"), s"the i5's on-module LED leaked in: $p")
    val a = SystemAssembly.named("colorlight-db-i5")
    assert(a.ledCount == 8 && a.ledActiveHigh)
    // The second base board: its own stamp, so its own probe and console --
    // board instance jop-i5-1's, on the same base board design.
    val unit = jop.setup.Instances.forAssembly(a).map(_.access).get
    assert(unit.probeAlias.contains("colorlight-db-i5") && unit.consoleAlias.contains("colorlight-db-i5-0"),
      s"${unit.probeAlias} / ${unit.consoleAlias}")
    assert(i5OnAtariBase.assembly.name == a.name)
  }

  test("the LED source follows ledBoard, not the order the boards are listed in") {
    // Both boards name their LEDs led0..; the pre-split rule merged them by
    // name, and the LAST board's led0 won. With the module listed first that
    // happened to be the base board -- so the tests above pass under the old
    // rule too (checked 2026-10-10). Listed the other way round, the old rule
    // puts the i5's own U16 on led[0].
    val reversed = SystemAssembly("colorlight-db-i5-reversed",
      Seq(Board.named("colorlight-atari800-base-v1.0"), Board.named("colorlight-i5")),
      ledBoard = Some("colorlight-atari800-base-v1.0"))
    val leds = PinResolver.ledPins(reversed).map(p => p.verilogPort -> p.fpgaPin).toMap
    assert((0 until 8).map(i => leds(s"led[$i]")) == Seq("T3", "M3", "T2", "N3", "N2", "M1", "V1", "W1"), leds)
  }

  test("no base-board pin lands on a ball the module itself uses") {
    // A SODIMM pin is free FPGA I/O, never the module's oscillator or SDRAM.
    for (a <- Seq(SystemAssembly.named("colorlight-i5"), SystemAssembly.named("colorlight-db-i9plus"), SystemAssembly.named("colorlight-db-i5"))) {
      val module = a.fpgaBoard.devices.filter(_.part != "LED").flatMap(_.mapping.values).toSet
      val base = a.boards.filterNot(_.hasFpga)
        .flatMap(b => b.devices.flatMap(_.mapping.values) ++ b.parkedPins.values)
        .flatMap(a.resolvePin)
      val clash = base.filter(module)
      assert(clash.isEmpty, s"${a.name}: base-board pins on module balls: $clash")
    }
  }
}
