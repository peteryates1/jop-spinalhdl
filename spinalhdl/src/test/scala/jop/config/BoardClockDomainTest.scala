// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.lib.BufferCC
import hw.Manufacturer
import jop.generate.{TimingConstraints, XdcGenerator}
import jop.system.JopSpinalConfig

/**
 * Every Xilinx design's generated XDC clocks its board input and declares that
 * clock's own domain asynchronous to every other (status items 153, 159).
 *
 * A Xilinx JopTop runs on a PLL output or on MIG's ui_clk. The board input,
 * `sys_clk` on the top's `clk` port, clocks only the heartbeat, the hang
 * detector and the synchronisers that feed them: every signal into that domain
 * crosses through a SpinalHDL `BufferCC`. Nothing declared it, so Vivado timed
 * those crossings as synchronous:
 *
 *  - item 159: at 100 MHz the Wukong's SDR MMCM ran exactly 2x its 50 MHz input,
 *    which gave every crossing a clean capture edge; at 80 (79.927) it demanded
 *    0.091 ns of `fetch/romAddrReg_reg -> io_pc_0_buffercc` and missed by
 *    -3.616 ns. The fix was a hand-written file two SDR flows read
 *    (`wukong_sdr_cdc.xdc`), copied for the i9+ (`sdr_cdc.xdc`); the DDR3 flows
 *    read the same exclusion from `wukong_ddr3.xdc`, and the DB V5 and the
 *    Alchitry Au had none at all.
 *  - item 153: the Alchitry Au's flow read a tracked XDC with no `create_clock`,
 *    so `clk` was not a clock at all -- 197 register pins with no clock, and a
 *    MET verdict over the paths that were left.
 *
 * WHY ONE GROUP AND NO NAMES. `set_clock_groups -asynchronous -group
 * [get_clocks sys_clk]` alone makes `sys_clk` asynchronous to EVERY other
 * clock -- the MMCM's outputs, which Vivado derives from it, and MIG's internal
 * clocks alike. Listing the other side instead needs their names, which differ
 * per design (`clk_sys_sdr_clk`, `clk_pll_i`), and a group naming a clock that
 * does not exist is dropped with only a warning (item 106's shape). This line
 * names only the clock the same file creates.
 *
 * WHAT IT COSTS, AND WHAT PAYS FOR IT. An asynchronous declaration masks any
 * crossing added later WITHOUT a synchroniser -- the reason item 159 scoped its
 * fix to one flow. The board domain is a separate SpinalHDL `ClockDomain`, and
 * SpinalHDL refuses to elaborate a register that reads another domain's signal
 * untagged ("CLOCK CROSSING VIOLATION"); `BufferCC` is what tags it. The last
 * test holds that check live in the project's own `JopSpinalConfig`, so a
 * crossing without a synchroniser fails elaboration before any timing tool
 * could be told to ignore it.
 */
class BoardClockDomainTest extends AnyFunSuite {

  private lazy val xilinxPresets: Seq[String] = ConstraintSnapshots.snapshotted.filter(p =>
    ConstraintSnapshots.resolve(p).fpgaFamily.manufacturer == Manufacturer.Xilinx)

  private def lines(text: String): Seq[String] = text.linesIterator.map(_.trim).toSeq

  /** What is wrong with `preset`'s generated XDC, if anything. */
  private def problems(preset: String): Seq[String] = {
    val cfg = ConstraintSnapshots.resolve(preset)
    val clk = TimingConstraints.boardClock(cfg)
    val xdc = lines(XdcGenerator.generate(cfg))
    val create = xdc.indexOf(clk.toXdc.trim)
    val group = s"set_clock_groups -asynchronous -group [get_clocks ${clk.clockName}]"
    val grouped = xdc.indexOf(group)
    Seq(
      if (create < 0) Some(s"no `${clk.toXdc.trim}`") else None,
      if (grouped < 0) Some(s"no `$group`") else None,
      if (create >= 0 && grouped >= 0 && grouped < create)
        Some(s"`$group` comes before the clock it names is created") else None
    ).flatten
  }

  test("there are Xilinx presets to check") {
    assert(xilinxPresets.size >= 25, s"only ${xilinxPresets.size}: ${xilinxPresets.mkString(", ")}")
  }

  test("every Xilinx preset's XDC creates its board clock and declares its domain asynchronous") {
    val bad = xilinxPresets.flatMap(p => problems(p).map(m => s"$p: $m"))
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  // The item's own cases, by name, so a change to the preset list cannot
  // quietly drop them.
  for (p <- Seq("wukongSdram", "wukongSdrSmp", "colorlightDbI9PlusSdram"))
    test(s"item 159: $p's XDC separates sys_clk from its PLL's clocks") {
      assert(problems(p).isEmpty, problems(p).mkString("\n"))
    }

  test("item 153: auSerial's XDC creates a clock on the top's clk port") {
    val cfg = ConstraintSnapshots.resolve("auSerial")
    assert(cfg.clockPort == "clk")
    assert(XdcGenerator.generate(cfg).contains("create_clock -period 10.000 -name sys_clk [get_ports {clk}]"))
    assert(problems("auSerial").isEmpty, problems("auSerial").mkString("\n"))
  }

  // ------------------------------------------------- what the declaration relies on

  /** The board domain reading a register clocked by another clock, as JopTop's
    * board-clock area reads the core's debug signals. */
  private class Crossing(synchronised: Boolean) extends Component {
    val io = new Bundle {
      val pllClk = in Bool()
      val d = in Bool()
      val q = out Bool()
    }
    val pllArea = new ClockingArea(ClockDomain(io.pllClk)) {
      val r = RegNext(io.d)
    }
    val board = Reg(Bool()) init(False)
    board := (if (synchronised) BufferCC(pllArea.r, init = False) else pllArea.r)
    io.q := board
  }

  /** None if `Crossing` elaborates under the project's SpinalConfig, else
    * what SpinalHDL said. */
  private def elaborationError(synchronised: Boolean): Option[String] = {
    val cfg = ConstraintSnapshots.resolve("wukongSdram")
    val dir = jop.generate.BuildLayout.default.standaloneDir(s"BoardClockDomainTest/$synchronised")
    try { JopSpinalConfig(cfg, dir).generateVerilog(new Crossing(synchronised)); None }
    catch {
      case e: Throwable =>
        Some(Iterator.iterate[Throwable](e)(_.getCause).takeWhile(_ != null)
          .map(t => String.valueOf(t.getMessage)).mkString("\n"))
    }
  }

  test("JopSpinalConfig refuses a crossing into the board domain without a synchroniser") {
    val ok = elaborationError(synchronised = true)
    assert(ok.isEmpty, s"the BufferCC'd crossing must elaborate: $ok")
    val err = elaborationError(synchronised = false)
    assert(err.exists(_.contains("CLOCK CROSSING VIOLATION")),
      "an untagged crossing into the board domain was not refused as a clock crossing " +
        s"(${err.getOrElse("it elaborated")}): the XDC's asynchronous board-clock group could then " +
        "hide a crossing that has no synchroniser")
  }
}
