// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._
import hw._
import hw.binding.{ClockConstraint, TimingModel}

/** JOP's derivation of a design's timing model (hw.binding.TimingModel): its
  * board clock, its PLL outputs by role, its memory and Ethernet. */
object TimingConstraints {

  /** The board clock, at the oscillator's frequency, on the port the design's
    * top takes it in on (`BoardDesign.clockPort`, status item 104).
    *
    * Vivado's clock is NAMED `sys_clk`, the name the hand-written clock-group
    * exclusions used (the Wukong's `wukong_sdr_cdc.xdc` and `wukong_ddr3.xdc`,
    * the i9+'s `sdr_cdc.xdc`); since status item 159 `XdcGenerator` declares
    * that group itself, by this name. The other toolchains name it by its
    * port. */
  def boardClock(config: BoardDesign): ClockConstraint =
    ClockConstraint(config.clockPort, config.inputClock.freq.toBigDecimal,
      name = if (config.fpgaFamily.manufacturer == Manufacturer.Xilinx) Some("sys_clk") else None)

  /** Derive a design's clock constraints from its config. */
  def forConfig(config: BoardDesign): TimingModel = {
    val memType = config.memType

    val boardClock = TimingConstraints.boardClock(config)

    // Which PLL outputs this design uses, named by ROLE: a PLL the design
    // defines (status item 173) numbers its outputs in the order its
    // definition lists them, and the family's builder says how the toolchain
    // names each. The system clock and the SDRAM's copy of it are timed
    // together.
    //
    // VGA IS ITS OWN DOMAIN. The VGA side is built asynchronous -- a reset
    // synchronizer, BufferCC on vBlank -- and grouping its 25 MHz with the
    // system clock had Quartus time every crossing against the 2.5 ns edge
    // relationship of 80 and 25 MHz: ep4cgx150DbFull's 2026-11-01 rebuild
    // missed it by 0.259 ns on the reset synchronizer's own input (status item
    // 65). Named only when a VGA device uses it: a group naming a clock
    // nothing drives is dropped whole.
    val hasVga = config.devices.values.exists(d =>
      d.deviceType.key == DeviceType.VgaText.key || d.deviceType.key == DeviceType.VgaDma.key)
    def designPll(roles: PllRole*): Seq[String] = for {
      d <- config.plls
      v <- config.fpgaFamily.pll.toSeq
      (o, i) <- d.outputs.zipWithIndex
      if roles.contains(o.role)
      path <- v.clockPath(d.instance, i)
    } yield path
    val dramGroup = designPll(PllRole.System, PllRole.Sdram)
    val vgaGroup = if (hasVga) designPll(PllRole.Vga) else Nil
    // The Ethernet PLL and the PHY's receive clock are separate domains -- but
    // only when the DESIGN instantiates Ethernet, not merely when the board
    // carries the chip. The hand-written jop_sdram.sdc keyed off the board and
    // so named e_rxc on a UART-only build, which Quartus reported as
    //   Warning (332174): Ignored filter ... e_rxc could not be matched with a clock
    // and then discarded the whole set_clock_groups. Constrain what exists.
    // "ethernet", not "eth". The DeviceType key is `ethernet`; `eth` is only the
    // conventional MAP key a preset happens to use, so this predicate was never
    // true and the Ethernet clock group was never emitted. With fewer than two
    // groups the whole set_clock_groups is dropped, so the asynchronous
    // StreamCCByToggle paths between the 80 MHz system domain and the 125 MHz
    // Ethernet domain were timed as if synchronous -- -1.812 ns on a design that
    // has no real timing problem there.
    //
    // Note the comment below: a previous fix here stopped naming e_rxc on a
    // UART-only build. That was the same bug from the other side, and the
    // replacement predicate never matched anything.
    val hasEth = config.devices.values.exists(_.deviceType.key == DeviceType.Ethernet.key)
    def ethParam(key: String) = config.devices.values.exists(d =>
      d.deviceType.key == DeviceType.Ethernet.key && d.params.getOrElse(key, false) == true)
    // MII: the PHY drives TX_CLK as well as RX_CLK. GMII transmits on the
    // Ethernet PLL, RGMII on the board PLL's Ethernet output.
    val mii = hasEth && !ethParam("gmii") && !ethParam("rgmii")
    // The GMII transmit clock, named by role like the rest: the 125 MHz PLL a
    // GMII design defines (status item 173). An MII design defines none, so
    // its groups cannot name a clock nothing creates -- which Quartus answers
    // by dropping the whole set_clock_groups.
    val ethGroup = if (hasEth && ethParam("gmii")) designPll(PllRole.Eth) else Nil
    val phyGroup = if (hasEth) Seq("e_rxc") else Nil
    val phyTxGroup = if (mii) Seq("e_txc") else Nil
    // A GROUP THAT NAMES A CLOCK NOTHING CREATES IS DROPPED. This file put
    // e_rxc in the groups above and never created it, which left only
    //   Warning (332174): Ignored filter ... e_rxc could not be matched with a clock
    // and a 125 MHz receive domain nobody timed: on the EP4CGX150 the fitter
    // routed e_rxc locally with 2.8 ns of skew and fixed no hold (-1.763 ns
    // inside the MAC), and every frame came out scrambled behind a CRC check
    // that passed (item 68). The hand-written
    // rtl8211eg_gmii.sdc creates it, but no Quartus project ever read that file.
    // 8 ns for RGMII too: the PHY runs RXC at 125 MHz until autonegotiation
    // settles (XdcGenerator says the same).
    //
    // EXCEPT RGMII ON AN ECP5 (the Colorlight i5): 25 MHz. The 125 MHz RXC
    // exists only while the PHY is still at 1000BASE-T, before EthDriver.init
    // drops it to 100 Mb/s, and all that time MacEth holds its whole receive
    // domain in reset (rx.flush asynchronously asserts it; the MAC starts
    // flushed, and the driver releases it once the link is up at 100). In
    // front of it Rgmii100's capture is pass-through registers that drain in a
    // few cycles. The ECP5's MAC receive path reaches ~100 MHz post-route
    // (colorlightDbI5Eth, 2026-10-27), so 125 cannot pass there, and nothing
    // needs it. The Xilinx RGMII build keeps 8 ns: it meets it, validated so.
    val rgmiiOnLattice = ethParam("rgmii") && config.fpgaFamily.manufacturer == Manufacturer.Lattice
    val phyRxClock =
      if (hasEth) Seq(ClockConstraint("e_rxc",
        if (rgmiiOnLattice) BigDecimal("25000000") else BigDecimal("125000000")))
      else Nil
    // MII's TX_CLK runs at 25 MHz (2.5 at 10 Mb/s); constrained at 8 ns like
    // e_rxc, which costs nothing -- the same MAC logic meets 125 MHz in GMII.
    val phyTxClock =
      if (mii) Seq(ClockConstraint("e_txc", BigDecimal("125000000"))) else Nil

    // A VENDOR DRAM PHY BRINGS ITS OWN CLOCK CONSTRAINTS, and adding ours on
    // top makes things worse, not safer. Altera's DDR2 ALTMEMPHY ships
    // `ddr2_64bit_phy_ddr_timing.sdc`, pulled in by its .qip, which creates the
    // board clock and derives every PLL output in the PHY. Generating a second
    // `create_clock` on the same port plus `derive_pll_clocks` re-derived the
    // PHY's internal clocks under our constraint instead of its own, and the
    // A-E115FB went from the **+0.584 ns** its hand-written project achieved to
    // **-4.807 ns, TNS -14,397** -- on identical RTL and identical pins.
    //
    // So for this case the generated .sdc carries only what the PHY does NOT
    // own: the JOP-side I/O false paths. That is exactly what the hand-written
    // jop_ddr2.sdc contained, and its header says why in one line -- "the
    // memory interface is constrained by the IP's own ...sdc".
    val phyOwnsClocks =
      memType.contains(MemoryType.SDRAM_DDR2) &&
      config.fpgaFamily.manufacturer == Manufacturer.Altera

    // Asynchronous in, status out: a button, the UART receive line, the LEDs
    // and the UART transmit line have no timing relationship worth constraining.
    val ioFalsePaths =
      if (!phyOwnsClocks) Nil
      else Seq(
        "set_false_path -from [get_ports reset] -to *",
        "set_false_path -from [get_ports ser_rxd] -to *",
        "set_false_path -from * -to [get_ports {led[*]}]",
        "set_false_path -from * -to [get_ports ser_txd]")

    // With a vendor DRAM PHY the system clock is one only the PHY's .sdc names,
    // so it cannot be listed in a group -- and a clock left out of a
    // multi-group set_clock_groups stays related to every clock in it. Each
    // Ethernet clock is cut from everything instead, on its own.
    val ethGroups = Seq(ethGroup, phyGroup, phyTxGroup).filter(_.nonEmpty)

    TimingModel(
      generator = "JOP TimingConstraints",
      // A vendor DRAM PHY owns the board clock and its PLL, not the Ethernet
      // PHY's receive clock: e_rxc is ours either way.
      clocks = (if (phyOwnsClocks) Nil else Seq(boardClock)) ++ phyRxClock ++ phyTxClock,
      asyncGroups =
        if (phyOwnsClocks) Nil
        else Seq(dramGroup, vgaGroup, ethGroup, phyGroup, phyTxGroup).filter(_.nonEmpty),
      isolatedGroups = if (phyOwnsClocks) ethGroups else Nil,
      pllClocksFromPhy = phyOwnsClocks,
      derivePllClocks =
        !phyOwnsClocks && config.fpgaFamily.manufacturer == Manufacturer.Altera,
      falsePaths = ioFalsePaths)
  }
}

/** Print, or write, a design's timing constraints in its toolchain's format. */
object TimingConstraintsMain extends App {
  import jop.system.JopTopVerilog

  private val writeIdx = args.indexOf("--write")
  private val outPath =
    if (writeIdx >= 0 && args.length > writeIdx + 1) Some(args(writeIdx + 1)) else None
  // See XdcGeneratorMain: an absent --write must not filter index 0.
  private val presetArgs =
    if (writeIdx < 0) args
    else args.zipWithIndex.filterNot { case (_, i) => i == writeIdx || i == writeIdx + 1 }.map(_._1)

  val preset = presetArgs.headOption.getOrElse(
  sys.error(
    "no preset given. Pass the preset name as the first argument.\n" +
    "There is deliberately no default: this main writes a constraint or\n" +
    "project file, and a default silently produces a WELL-FORMED file for\n" +
    "the wrong board at the path --write names, which then builds."))
  val config = JopTopVerilog.resolvePreset(preset, presetArgs)
  val tc = TimingConstraints.forConfig(config)

  val body = config.fpgaFamily.manufacturer match {
    case Manufacturer.Altera  => tc.toSdc
    case Manufacturer.Xilinx  => tc.toXdc
    case _                    => tc.toLpf   // Lattice ECP5, open-source flow
  }

  outPath match {
    case Some(path) =>
      val f = new java.io.File(path)
      Option(f.getParentFile).foreach(_.mkdirs())
      val w = new java.io.PrintWriter(f)
      try w.print(body) finally w.close()
      println(s"Wrote $path")
    case None => println(body)
  }
}
