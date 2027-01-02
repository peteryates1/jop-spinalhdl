// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

/**
 * Compare the constraints the GENERATORS produce against hand-verified files
 * that serve as their ORACLES -- for every preset that has one (status item 112).
 *
 * WHY THIS EXISTS. Almost no board build reads a hand-written pin file any
 * more: the Quartus projects, XDCs and LPFs are generated from the board
 * definitions. (The exception: the Wukong's dual build reads wukong_dual.xdc.
 * Since 2026-12-09 the Alchitry Au's JOP flow no longer reads
 * alchitry_au_v2.xdc, nor the Wukong's DDR3 builds wukong_ddr3.xdc -- items 149
 * and 153; check-generated-deps.sh declares every tracked read by flow.) The
 * hand-written files that survive are
 * therefore, mostly, not what the build reads; they are the known-good
 * reference the generator is checked against. Keep them for that reason --
 * deleting one as "unused" removes the only thing that would notice the
 * generator drifting from a board that worked.
 *
 * That is not hypothetical. On 2026-08-23 a Wukong DDR3 build was silent on the
 * console for an hour because the config said the UART was the on-board CH340N
 * while `wukong_ddr3_base.xdc` put it on the J11 header. Both were "right";
 * they simply disagreed, and no build failed and no test went red.
 *
 * Until item 112 this compared four Wukong/XC7A100T presets. It now compares
 * every preset of every hardware-verified board, and says of the rest why not
 * (`snapshotOnly`); `ConstraintSnapshotTest` freezes the generated output of
 * ALL of them, which catches change but, unlike this, not error.
 *
 * WHAT IS GENERATED is what the build reads: `ConstraintSnapshots.render`, plus
 * any file the Quartus project `source`s (the A-E115FB's DDR2 pin script).
 *
 * THE ORACLES are of three kinds, all tracked:
 *   - a hand-written constraint file a board was BUILT and RUN with, still in
 *     the tree (the Wukong's, the DB_FPGA's, the Alchitry Au's);
 *   - one deleted when its flow was converted, RESTORED VERBATIM under
 *     `spinalhdl/src/test/resources/constraint-oracles/` with its commit in the
 *     header (CYC5000, A-E115FB, Colorlight i5), or the pin lines of jopmin's
 *     MAX1000 project, the first board JOP ran on;
 *   - a board REFERENCE that describes the board rather than a design: the
 *     QMTECH core and daughter-board .qsf files, the bring-up designs that
 *     first proved a board's pins, the A-E115FB document's connector table.
 *
 * PORT NAMES. A board reference names its pins its own way (`dram_ctrl.addr[3]`,
 * `uart_tx`, `sw_n[0]`). Each oracle carries an explicit `rename`, design port
 * -> oracle name, a whole name or a bus base (`sdram_ADDR` -> `dram_ctrl.addr`
 * maps every bit). The mapping is DATA that is itself tested: every entry must
 * be used by some generated port, must name something the oracle has, and no
 * two ports may map to one name ("every rename ..." below). A rename cannot
 * hide a disagreement: it says which name to look up, and the pins, standards
 * and clocks behind that name are still compared.
 *
 * WHAT IS ASSERTED, per preset:
 *   - a port both sides place on DIFFERENT pins, with a different I/O
 *     standard, or with a clock of a different period         -> failure
 *   - a port in a COMPLETE oracle (a whole design's file) the
 *     generator does not place                                 -> failure
 *   - a generated port NO oracle speaks for, unless the case
 *     lists it in `notInOracles` with the reason              -> failure
 *
 * THIS IS A RATCHET. A known disagreement is listed in `knownGaps` with its
 * reason; the test fails if a NEW one appears, and equally if a listed one
 * DISAPPEARS or a listed exclusion goes stale, so fixing one forces the list
 * to be updated rather than leaving a stale excuse behind.
 *
 * PROVED RED 2026-12-08, each scratch edit alone and reverted:
 *   - EP4CGX150 SDRAM A5 moved N23 -> N25 in Board.scala: the 11 EP4CGX150
 *     presets with SDRAM failed ("pin sdram_ADDR[5]: generated=N25
 *     oracle=N23"), the 4 BRAM ones did not;
 *   - the A-E115FB's clk_in standard 1.8 -> 2.5 V in Board.scala: its 4 presets;
 *   - the board clock doubled in TimingConstraints.boardClock: the 31 Xilinx
 *     and Lattice presets whose oracle creates a clock;
 *   - LVCMOS25 on every led in XdcGenerator: all 28 Xilinx presets;
 *   - the console's TXD/RXD crossed in DeviceInstance (the xc7a100tDbSerial
 *     bug of 2026-09-10): 52 of 54 -- not ep4cgx150DbV5Eth/Mii, whose console
 *     has no oracle (`notInOracles`);
 *   - an unused rename colliding with a used one: the mapping test.
 */
class ConstraintDriftTest extends AnyFunSuite {
  import PortFacts._
  import ConstraintDriftTest._

  // ------------------------------------------------------------ the engine

  /** What one case found. Keys of `diffs`: "pin p", "std p", "clock p" for a
    * generated port p, "missing q" for a complete oracle's port q. */
  private case class Outcome(diffs: Map[String, (String, String)], uncovered: Set[String],
                             renamesUsed: Map[Oracle, Set[String]], matched: Map[Oracle, Int])

  private val sourceLine = """(?m)^source\s+(\S+)\s*$""".r

  /** The facts of what `preset`'s build reads: the rendered files, and what a
    * Quartus project sources (read first: the project sources them before it
    * assigns its own pins, so its own assignments win). */
  private def generated(preset: String): PortFacts =
    ConstraintSnapshots.render(preset).foldLeft(PortFacts()) { case (acc, (file, body)) =>
      val fmt = if (file.endsWith(".xdc")) Vivado else if (file.endsWith(".lpf")) Nextpnr else Quartus
      val sourced = sourceLine.findAllMatchIn(body).map { m =>
        val repoPath = m.group(1).replaceAll("^(\\.\\./)+", "")
        parse(readRepoFile(repoPath), Quartus)
      }.foldLeft(PortFacts())(_ ++ _)
      acc ++ sourced ++ parse(body, fmt)
    }

  private val busBit = """^(.*)\[(\d+)\]$""".r

  /** `port`'s name in the oracle, and the rename key that produced it. */
  private def oracleName(o: Oracle, port: String): (String, Option[String]) =
    o.rename.get(port).map(n => (n, Some(port))).getOrElse(port match {
      case busBit(base, i) if o.rename.contains(base) => (s"${o.rename(base)}[$i]", Some(base))
      case _ => (port, None)
    })

  private def inScope(o: Oracle, port: String): Boolean = o.scope.forall(s => s.contains(port) || (port match {
    case busBit(base, _) => s.contains(base)
    case _ => false
  }))

  private def listed(m: Map[String, String], port: String): Boolean = m.contains(port) || (port match {
    case busBit(base, _) => m.contains(base)
    case _ => false
  })

  private def evaluate(c: Case): Outcome = {
    val gen = generated(c.preset)
    var diffs = Map.empty[String, (String, String)]
    var covered = Set.empty[String]
    var used = Map.empty[Oracle, Set[String]]
    var matched = Map.empty[Oracle, Int]
    for (o <- c.oracles) {
      val of = parse(readRepoFile(o.path), o.format)
      var reached = Set.empty[String]
      for ((p, pin) <- gen.pins.toSeq.sortBy(_._1) if inScope(o, p)) {
        val (q, key) = oracleName(o, p)
        of.pins.get(q).foreach { opin =>
          covered += p
          reached += q
          matched += o -> (matched.getOrElse(o, 0) + 1)
          key.foreach(k => used += o -> (used.getOrElse(o, Set.empty) + k))
          if (opin != pin) diffs += s"pin $p" -> (pin, opin)
          of.effectiveStd(q).foreach { ostd =>
            val gstd = gen.effectiveStd(p).getOrElse("<none>")
            if (gstd != ostd) diffs += s"std $p" -> (gstd, ostd)
          }
          of.clocks.get(q).foreach { oclk =>
            gen.clocks.get(p) match {
              case Some(gclk) if gclk.compare(oclk) == 0 =>
              case other => diffs += s"clock $p" -> (other.map(_.toString).getOrElse("<none>"), oclk.toString)
            }
          }
        }
      }
      if (o.complete)
        for ((q, opin) <- of.pins if !reached.contains(q) && !o.notInDesign.contains(q))
          diffs += s"missing $q" -> ("<not generated>", opin)
    }
    Outcome(diffs, gen.pins.keySet -- covered, used, matched)
  }

  private def show(m: Map[String, (String, String)]): String =
    m.toSeq.sortBy(_._1).map { case (k, (g, o)) => s"  $k: generated=$g oracle=$o" }.mkString("\n")

  // ------------------------------------------------------------- the tests

  for (c <- cases) {
    test(s"${c.preset}: generated constraints agree with ${c.oracles.map(_.label).mkString(", ")}") {
      val out = evaluate(c)

      for (o <- c.oracles)
        assert(out.matched.getOrElse(o, 0) > 0,
          s"${c.preset}: no generated port matched anything in ${o.path} -- wrong file, format or rename")

      val gaps = c.knownGaps.map { case (k, g) => k -> (g.generated, g.oracle) }
      val unexpected = out.diffs.filterNot { case (k, v) => gaps.get(k).contains(v) }
      assert(unexpected.isEmpty,
        s"${c.preset}: NEW constraint drift -- the generator and a hand-verified file disagree:\n" +
          show(unexpected) + "\nFix the board definition or generator, or, if the oracle is the one " +
          "that is out of date, add the entry to knownGaps WITH the reason.")

      val vanished = gaps.keySet -- out.diffs.keySet
      assert(vanished.isEmpty,
        s"${c.preset}: known gap(s) GONE -- ${vanished.toSeq.sorted.mkString(", ")}. Good news: remove " +
          "them from knownGaps so the list keeps meaning something.")

      val unlisted = out.uncovered.filterNot(listed(c.notInOracles, _))
      assert(unlisted.isEmpty,
        s"${c.preset}: generated port(s) no oracle speaks for: ${unlisted.toSeq.sorted.mkString(", ")}.\n" +
          "Add an oracle that names them, or list them in notInOracles with the reason.")

      val stale = c.notInOracles.keySet.filterNot(k =>
        out.uncovered.exists(p => p == k || (p match { case busBit(b, _) => b == k; case _ => false })))
      assert(stale.isEmpty,
        s"${c.preset}: notInOracles entries that match no uncovered port: ${stale.toSeq.sorted.mkString(", ")} " +
          "-- an oracle covers them now, or the port is gone. Remove them.")
    }
  }

  test("every rename is used, names something its oracle has, and maps one port only") {
    // One mapping per oracle file, however many scopes it is read with.
    def unscoped(o: Oracle) = o.copy(scope = None)
    val byOracle = cases.flatMap(c => c.oracles.map(o => unscoped(o) -> c)).groupBy(_._1)
      .map { case (o, cs) => o -> cs.map(_._2).distinct }
    val problems = byOracle.toSeq.sortBy(_._1.path).flatMap { case (o, cs) =>
      val used = cs.flatMap(c => evaluate(c).renamesUsed.collect { case (k, v) if unscoped(k) == o => v }.flatten).toSet
      val names = parse(readRepoFile(o.path), o.format).pins.keySet
      val dead = (o.rename.keySet -- used).toSeq.sorted.map(k => s"${o.label}: rename $k -> ${o.rename(k)} is used by no generated port")
      val absent = o.rename.toSeq.sortBy(_._1).collect {
        case (k, v) if !names.contains(v) && !names.exists(_.startsWith(v + "[")) =>
          s"${o.label}: rename $k -> $v names nothing in ${o.path}"
      }
      val shared = o.rename.groupBy(_._2).collect { case (v, ks) if ks.size > 1 =>
        s"${o.label}: ${ks.keys.toSeq.sorted.mkString(", ")} all map to $v" }
      val absentExtra = o.notInDesign.keySet.filterNot(names.contains).toSeq.sorted.map(n =>
        s"${o.label}: notInDesign $n is not in ${o.path}")
      dead ++ absent ++ shared ++ absentExtra
    }
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  test("every preset is either compared to an oracle here or says why not") {
    val compared = cases.map(_.preset)
    val snapshotted = ConstraintSnapshots.snapshotted
    assert(compared.distinct.size == compared.size, s"a preset has two cases: ${compared.diff(compared.distinct)}")
    val both = compared.toSet intersect snapshotOnly.keySet
    assert(both.isEmpty, s"compared AND listed as snapshot-only: ${both.mkString(", ")}")
    val unknown = (compared.toSet ++ snapshotOnly.keySet) -- snapshotted
    assert(unknown.isEmpty, s"not a preset with generated constraints: ${unknown.mkString(", ")}")
    val unclassified = snapshotted.filterNot(p => compared.contains(p) || snapshotOnly.contains(p))
    assert(unclassified.isEmpty,
      s"preset(s) neither compared to an oracle nor listed in snapshotOnly: ${unclassified.mkString(", ")}")
  }

  test("every preset of a hardware-verified board has an independent oracle") {
    val assemblies = ConstraintSnapshots.snapshotted.map(p => p -> ConstraintSnapshots.resolve(p).assembly.name)
    val unknown = hardwareVerified -- assemblies.map(_._2)
    assert(unknown.isEmpty, s"no preset is built on: ${unknown.mkString(", ")} -- renamed?")
    val missing = assemblies.collect { case (p, a) if hardwareVerified.contains(a) && !cases.exists(_.preset == p) => s"$p ($a)" }
    assert(missing.isEmpty, s"no independent oracle for: ${missing.mkString(", ")}")
  }
}

object ConstraintDriftTest {
  import PortFacts._

  /** An oracle file. `rename`: design port (or bus base) -> the oracle's name.
    * `complete`: the file is one whole DESIGN's, so every port it places must be
    * generated, bar `notInDesign` (oracle name -> why). `scope`: the generated
    * ports (or bus bases) this oracle speaks for; all when None. */
  final case class Oracle(path: String, format: Format,
                          rename: Map[String, String] = Map.empty,
                          complete: Boolean = false,
                          notInDesign: Map[String, String] = Map.empty,
                          scope: Option[Set[String]] = None) {
    def label: String = path.split('/').last
  }

  final case class Gap(generated: String, oracle: String, why: String)

  final case class Case(preset: String, oracles: Seq[Oracle],
                        notInOracles: Map[String, String] = Map.empty,
                        knownGaps: Map[String, Gap] = Map.empty)

  private val restored = "spinalhdl/src/test/resources/constraint-oracles"

  // ------------------------------------------------------------- Altera

  /** The original VHDL JOP's top-level SDRAM names, which QMTECH's reference
    * .qsf and jopmin both use, -> the SpinalHDL top's. */
  private val jopVhdlSdram = Map(
    "sdram_clk" -> "dram_ctrl.clk", "sdram_CSn" -> "dram_ctrl.cs_n", "sdram_CKE" -> "dram_ctrl.cke",
    "sdram_WEn" -> "dram_ctrl.we_n", "sdram_RASn" -> "dram_ctrl.ras_n", "sdram_CASn" -> "dram_ctrl.cas_n",
    "sdram_BA" -> "dram_ctrl.ba", "sdram_ADDR" -> "dram_ctrl.addr", "sdram_DQM" -> "dram_ctrl.dqm",
    "sdram_DQ" -> "dram_data")

  /** QMTECH's EP4CGX150 core-board reference: clock, LEDs, keys, SDRAM. The
    * reset is the second key (boards/qmtech-ep4cgx150.toml's "reset" -> AD24). */
  private val ep4Core = Oracle("fpga/qmtech-ep4cgx150-core.qsf", Quartus,
    rename = jopVhdlSdram + ("reset_n" -> "switch[1]"))
  /** QMTECH's DB_FPGA V4 daughter-board reference: CP2102N, RTL8211EG, SD, VGA. */
  private val ep4DbV4 = Oracle("fpga/qmtech-ep4cgx150-db.qsf", Quartus,
    rename = Map("e_resetn" -> "e_reset", "sd_cmd" -> "sd_cmd_din", "sd_dat_0" -> "sd_d[0]_dout",
      "sd_dat_1" -> "sd_d[1]", "sd_dat_2" -> "sd_d[2]", "sd_dat_3" -> "sd_d[3]_cs"))

  /** ep4cgx150Gpio's pins as the V4's reference names the display's: segments
    * A-G, the decimal point, then the digit selects (Board's SEVEN_SEG_GPIO). */
  private val ep4DisplayGpio: Map[String, String] =
    (0 to 6).map(i => s"gpio_$i" -> s"SS_Seg[$i]").toMap + ("gpio_7" -> "SS_DP") ++
      (0 to 2).map(i => s"gpio_${8 + i}" -> s"SS_Scan[$i]")
  /** ep4cgx150TwoGpio's second GPIO: the reference's led[2] to led[6]. */
  private val ep4LedGpio: Map[String, String] = (0 to 4).map(i => s"leds_$i" -> s"led[${2 + i}]").toMap

  private val cyc5000 = Oracle(s"$restored/jop_cyc5000.qsf", Quartus, complete = true)
  private val max1000 = Oracle(s"$restored/jopmin_max1000_pins.qsf", Quartus,
    rename = jopVhdlSdram + ("led" -> "leds"))

  private val ae115fbProject = Oracle(s"$restored/jop_ddr2.qsf", Quartus, complete = true)
  private val ae115fbDoc = Oracle("docs/boards/ep4ce115-ddr2-board.md",
    DocTable("#### JTAG-Side DOWN Connector (80 pins)"),
    rename = Map("ser_txd" -> "FPGA TX→CH340", "ser_rxd" -> "CH340 TX→FPGA",
      "e_mdc" -> "MDC", "e_mdio" -> "MDIO", "e_resetn" -> "PHY_RST_N", "e_gtxc" -> "GTX_CLK",
      "e_txen" -> "TX_EN", "e_txd" -> "TXD", "e_rxc" -> "RX_CLK", "e_rxdv" -> "RX_DV", "e_rxd" -> "RXD"))
  private val ae115fbUartLoopback = Oracle("fpga/bringup/a-e115fb-uart-loopback/uart-loopback.qsf", Quartus,
    rename = Map("ser_rxd" -> "rx", "ser_txd" -> "tx"))
  /** Measured, and the restored project predates the measurement. */
  private val ae115fbJumperGaps: Map[String, Gap] = {
    val why = "bank 8 and banks 1/2 are jumpered to 2.5 V, measured 2026-10-12 (boards/a-e115fb.toml); " +
      "jop_ddr2.qsf predates the measurement"
    (0 to 3).map(i => s"std led[$i]" -> Gap("2.5 V", "1.8 V", why)).toMap ++
      Seq("ser_txd", "ser_rxd").map(p => s"std $p" -> Gap("2.5 V", "3.3-V LVTTL", why))
  }

  // -------------------------------------------------------------- Lattice

  private val i5Bram = Oracle(s"$restored/jop_i5.lpf", Nextpnr, complete = true)
  private val i5Sdram = Oracle(s"$restored/jop_i5_sdram.lpf", Nextpnr, complete = true)
  /** The module's own SDRAM balls, on any carrier -- not the strapped CKE, CS
    * and DQM, which each carrier parks on header pins of its own. */
  private val i5ModuleSdram = i5Sdram.copy(complete = false, scope = Some(Set(
    "sdram_clk", "sdram_RASn", "sdram_CASn", "sdram_WEn", "sdram_BA", "sdram_ADDR", "sdram_DQ")))

  /** The bring-up design that first ran the i5 on the fpga-db-colorlight-i5
    * base board's Ethernet (2026-10-27). Two PHYs, indexed; JOP drives [1]. */
  private val i5DbEth = Oracle("fpga/bringup/colorlight-db-i5-eth/EthRgmiiTest.lpf", Nextpnr,
    rename = Map("clk_in" -> "clk25", "reset_n" -> "sw_n[0]", "ser_txd" -> "uart_tx",
      "e_mdc" -> "mdc", "e_mdio" -> "mdio", "e_txc" -> "txc[1]", "e_txctl" -> "tx_ctl[1]", "e_txd" -> "txd1",
      "e_rxc" -> "rxc[1]", "e_rxctl" -> "rx_ctl[1]", "e_rxd" -> "rxd1"))
  private val i5DbUnverified: Map[String, String] = {
    val parked = "the module straps it; this base board parks it on its own header pins " +
      "(Board.parkedPins), which no hand-written file names"
    Map("sdram_CKE" -> parked, "sdram_CSn" -> parked, "sdram_DQM" -> parked,
      "ser_rxd" -> ("no bring-up design on this base board received anything; " +
        "the i9+'s colorlight_db_i9plus.xdc has the same net, on the i9+'s ball"))
  }

  // --------------------------------------------------------------- Xilinx

  private val wukongDir = "fpga/qmtech-xc7a100t-wukong/vivado/constraints"
  private val wukongDdr3Base = Oracle(s"$wukongDir/wukong_ddr3_base.xdc", Vivado, complete = true)
  private val wukongSdr = Oracle(s"$wukongDir/wukong_jop_sdram.xdc", Vivado, complete = true)
  private val wukongBramXdc = Oracle(s"$wukongDir/wukong_jop_bram.xdc", Vivado, complete = true)
  private val dbV5Base = Oracle("fpga/qmtech-xc7a100t-dbfpga-v5/vivado/constraints/xc7a100t_dbv5_base.xdc",
    Vivado, complete = true)
  private val dbV5Unverified = "no hand-written file ever placed the DB_FPGA V5's peripherals on THIS " +
    "core board (f7e435f9: \"the DB_FPGA V5 had none\"); the EP4CGX150 presets check the daughter board's side"
  private val dbV5Gmii = Seq("e_mdc", "e_mdio", "e_resetn", "e_rxc", "e_rxd", "e_rxdv", "e_rxer", "e_txd",
    "e_txen", "e_txer")
  private val dbV5SdVga = Seq("sd_clk", "sd_cmd", "sd_dat_0", "sd_dat_1", "sd_dat_2", "sd_dat_3",
    "vga_hs", "vga_vs", "vga_r", "vga_g", "vga_b")

  /** The DDR3 builds' hand-written XDC, read BESIDE the generated one until
    * 2026-12-09 (item 149): it carries a copy of the Ethernet and SD pins. */
  private val wukongDdr3Xdc = Oracle(s"$wukongDir/wukong_ddr3.xdc", Vivado)
  /** The Wukong's Ethernet and SD pins, extracted from wukong_ddr3.xdc for the
    * SDR flow (dropped from the build 2026-09-10, item 57). Names from a top
    * whose single-bit ports were vectors. */
  private val wukongPeripherals = Oracle(s"$wukongDir/wukong_peripherals.xdc", Vivado, complete = true,
    rename = Map("e_mdio" -> "e_mdio[0]", "sd_cmd" -> "sd_cmd[0]", "sd_dat_0" -> "sd_dat_0[0]",
      "sd_dat_1" -> "sd_dat_1[0]", "sd_dat_2" -> "sd_dat_2[0]", "sd_dat_3" -> "sd_dat_3[0]"))

  /** The Alchitry Au's JOP build read this file until 2026-12-09 (items 149,
    * 153) and now reads the generator's; the stand-alone flash programmer
    * still reads it. */
  private val alchitryAu = Oracle("fpga/alchitry-au/vivado/constraints/alchitry_au_v2.xdc", Vivado,
    complete = true, notInDesign = Map(
      "usb_rx" -> "an alias of ser_rxd on the same ball, for tops that name it so",
      "usb_tx" -> "an alias of ser_txd on the same ball"))

  /** The XC7K325T board's: its clock and LEDs are the vendor's, its J11 pins measured: pin 1 heard the
    * Pico and pin 2 answered it, 2026-12-29. */
  private val k325Probe = Oracle("fpga/bringup/qmtech-xc7k325t-uart-probe/uart_probe.xdc", Vivado,
    rename = Map("clk" -> "clk_in", "ser_rxd" -> "j11[0]", "ser_txd" -> "j11[1]"))

  /** The bring-up design that first ran the i9+ on the fpga-db-colorlight-i5
    * base board (2026-10-10), from the board's netlist. */
  private val i9Db = Oracle("fpga/bringup/colorlight-db-i9plus/colorlight_db_i9plus.xdc", Vivado,
    rename = Map("clk" -> "clk25", "resetn" -> "sw_n[0]", "ser_rxd" -> "uart_rx", "ser_txd" -> "uart_tx"))
  /** ... and its Ethernet bring-up (2026-10-11). Two PHYs, indexed; JOP drives [1]. */
  private val i9DbEth = Oracle("fpga/bringup/colorlight-db-i9plus-eth/eth_rgmii_test.xdc", Vivado,
    rename = Map("clk" -> "clk25", "ser_txd" -> "uart_tx",
      "e_mdc" -> "mdc", "e_mdio" -> "mdio", "e_txc" -> "txc[1]", "e_txctl" -> "tx_ctl[1]", "e_txd" -> "txd1",
      "e_rxc" -> "rxc[1]", "e_rxctl" -> "rx_ctl[1]", "e_rxd" -> "rxd1"))
  private val i9SdramUnverified = "no hand-written file names the i9+ module's SDRAM balls; " +
    "ColorlightDbI9PlusXdcTest holds the six parked ones"

  // ------------------------------------------------------------- the cases

  private def same(presets: Seq[String], oracles: Seq[Oracle], knownGaps: Map[String, Gap] = Map.empty,
                   notInOracles: Map[String, String] = Map.empty): Seq[Case] =
    presets.map(p => Case(p, oracles, notInOracles, knownGaps))

  // HISTORY of the cases that were here before item 112, kept because each one
  // is the reason its oracle is still in the tree:
  //
  //  * wukongSdram: measured pin-identical 2026-08-23, 45 pins each.
  //  * wukongDdr3: a GAP CLOSED 2026-08-23. The preset said the UART was the
  //    CH340N (E3/F3) while every DDR3 build read wukong_ddr3_base.xdc, which
  //    routed it to J11 -> the Pico. Fixed in the config; this test caught the
  //    closure itself, failing with "a known gap is GONE" until the entries
  //    were removed. (The same day both moved back to the CH340N together,
  //    c64801c4, which is what agreeing with an oracle is for.)
  //  * wukongSmp (item 149): measured identical, which made it safe to point
  //    `ddr3-smp-bitstream` at the GENERATED file.
  //  * xc7a100tDbSerial: GAPS CLOSED 2026-09-10, the day they were recorded.
  //    Generating for this board crossed the console TX/RX (the RP2040 UART was
  //    named from the RP2040's side) and omitted resetn (the key was "sw2", not
  //    "reset"). The gap entries forced the conversion to be reconsidered.
  //  * The EP4CGX150 case was RETIRED when its project took generated pins:
  //    jop_sdram.qsf stopped listing any, so it "parsed no pins". It is back,
  //    against QMTECH's board references rather than a project file -- which,
  //    unlike a project file, a conversion cannot empty.
  val cases: Seq[Case] =
    // EP4CGX150 with the DB_FPGA V4: the core board's and the daughter board's references.
    same(Seq("ep4cgx150Serial", "ep4cgx150Bram", "ep4cgx150BramGc", "ep4cgx150BramSerial",
      "ep4cgx150HwMath", "ep4cgx150HwFloat", "ep4cgx150McFallback", "ep4cgx150BramSmp",
      "ep4cgx150NoCache", "ep4cgx150Smp", "minimum", "ep4cgx150DbFull", "ep4cgx150DbVgaDma"),
      Seq(ep4Core, ep4DbV4)) ++
    // ... with a GPIO on the V4's seven-segment display.
    same(Seq("ep4cgx150Gpio"), Seq(ep4Core, ep4DbV4.copy(rename = ep4DisplayGpio))) ++
    same(Seq("ep4cgx150TwoGpio"), Seq(ep4Core, ep4DbV4.copy(rename = ep4DisplayGpio ++ ep4LedGpio))) ++
    // ... and the DB_FPGA V5, the same connectors with the console moved.
    same(Seq("ep4cgx150DbV5Eth", "ep4cgx150DbV5Mii"), Seq(ep4Core, ep4DbV4.copy(scope = Some(Set(
      "e_gtxc", "e_mdc", "e_mdio", "e_resetn", "e_rxc", "e_rxd", "e_rxdv", "e_rxer", "e_txc", "e_txd",
      "e_txen", "e_txer", "sd_clk", "sd_cmd", "sd_dat_0", "sd_dat_1", "sd_dat_2", "sd_dat_3",
      "vga_hs", "vga_vs", "vga_r", "vga_g", "vga_b")))),
      notInOracles = Map(
        "ser_txd" -> ("the V5 replaced V4's CP2102N with an RP2040 on another connector " +
          "(boards/qmtech-fpga-db-v5.toml); qmtech-ep4cgx150-db.qsf is the V4's, and C21/B22 are its switch[2]/SD pins"),
        "ser_rxd" -> "as ser_txd")) ++
    same(Seq("cyc5000Serial", "cyc5000Smp"), Seq(cyc5000)) ++
    same(Seq("max1000Sdram", "max1000Small"), Seq(max1000)) ++
    same(Seq("ae115fbDdr2", "ae115fbDdr2Smp", "ae115fbDdr2SmpMshr", "ae115fbDdr2Eth"),
      Seq(ae115fbProject, ae115fbDoc, ae115fbUartLoopback), knownGaps = ae115fbJumperGaps) ++
    same(Seq("colorlightI5Bram"), Seq(i5Bram)) ++
    same(Seq("colorlightI5Sdram"), Seq(i5Sdram)) ++
    same(Seq("colorlightDbI5Sdram"), Seq(i5ModuleSdram, i5DbEth), notInOracles = i5DbUnverified) ++
    same(Seq("colorlightDbI5Eth"), Seq(i5ModuleSdram, i5DbEth), notInOracles = i5DbUnverified,
      knownGaps = Map("clock e_rxc" -> Gap("40.000", "8.000",
        "DELIBERATE: TimingConstraints, \"EXCEPT RGMII ON AN ECP5\" -- RXC runs at 125 MHz only until " +
          "EthDriver.init forces 100 Mb/s, and MacEth holds its receive domain in reset all that time; " +
          "the bring-up design captured at 125"))) ++
    same(Seq("wukongSdram", "wukongSdrAllCu", "wukongSdrSmp", "wukongSdrSmpSim"), Seq(wukongSdr)) ++
    same(Seq("wukongSdrFull"), Seq(wukongSdr, wukongPeripherals)) ++
    same(Seq("wukongDdr3", "wukongSmp", "wukongDdr3AllCu", "wukongDdr3Smp", "wukongDdr3SmpMshr",
      "wukongDdr3DspMul", "wukongDdr3Fcu", "wukongDdr3Lcu", "wukongSmpMinimal", "wukongNoDcu", "wukongAuMatch"),
      Seq(wukongDdr3Base)) ++
    same(Seq("wukongFull", "wukongFullSmp"), Seq(wukongDdr3Base, wukongDdr3Xdc, wukongPeripherals)) ++
    same(Seq("wukongBram"), Seq(wukongBramXdc)) ++
    same(Seq("xc7a100tDbSerial", "xc7a100tDbSmp"), Seq(dbV5Base)) ++
    Seq("xc7a100tDbEth" -> (dbV5Gmii ++ Seq("e_gtxc")), "xc7a100tDbMii" -> (dbV5Gmii ++ Seq("e_txc")),
      // MII since item 170: its PHY clocks are e_rxc and e_txc, as xc7a100tDbMii's
      "xc7a100tDbFull" -> (dbV5Gmii ++ Seq("e_txc") ++ dbV5SdVga)).map { case (p, ports) =>
      Case(p, Seq(dbV5Base), notInOracles = ports.map(_ -> dbV5Unverified).toMap)
    } ++
    same(Seq("auSerial"), Seq(alchitryAu)) ++
    same(Seq("xc7k325tDdr3", "xc7k325tSmp"), Seq(k325Probe), notInOracles = Map(
      "resetn" -> "the jig has no reset; U26 is sys_rst_n in the vendor's Test01_led_key")) ++
    same(Seq("colorlightDbI9PlusSdram", "colorlightDbI9PlusEth", "colorlightDbI9PlusEth1000"),
      Seq(i9Db, i9DbEth), notInOracles = Map("sdram_clk" -> i9SdramUnverified, "sdram_RASn" -> i9SdramUnverified,
        "sdram_CASn" -> i9SdramUnverified, "sdram_WEn" -> i9SdramUnverified, "sdram_BA" -> i9SdramUnverified,
        "sdram_ADDR" -> i9SdramUnverified, "sdram_DQ" -> i9SdramUnverified, "sdram_CKE" -> i9SdramUnverified,
        "sdram_CSn" -> i9SdramUnverified, "sdram_DQM" -> i9SdramUnverified))

  /** Presets with a snapshot but no independent oracle: preset -> why. */
  val snapshotOnly: Map[String, String] = Map.empty  // ep4ce6Sdram, the last, was removed 2026-12-24 (item 216)

  /** The assemblies that have run JOP -- the primary five (Colorlight i5 on
    * either carrier, i9+, EP4CGX150, Wukong DDR3 and SDR, A-E115FB DDR2) and the
    * CYC5000, MAX1000, Alchitry Au, XC7A100T + DB_FPGA V5 and XC7K325T. Every preset built
    * on one of them must be compared to an oracle here. */
  val hardwareVerified: Set[String] = Set(
    "colorlight-i5", "colorlight-db-i5", "colorlight-db-i9plus",
    "qmtech-ep4cgx150-db-v4", "qmtech-ep4cgx150-db-v5", "wukong-xc7a100t", "a-e115fb",
    "cyc5000", "max1000", "alchitry-au-v2", "qmtech-xc7a100t-db-v5", "qmtech-xc7k325t")
}
