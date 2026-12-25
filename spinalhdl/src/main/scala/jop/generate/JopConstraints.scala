// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._
import hw._
import hw.binding.{PinBinding, PinKind, XdcBlock, XdcLine}
import hw.binding.XdcLine._

/**
 * The constraints a JOP design asks for beside its pins, as data the generic
 * renderers write (status item 216, step 4.3): the SDR SDRAM's I/O-block
 * packing, each Ethernet mode's timing, and the Quartus input registers. They
 * were written inline by XdcGenerator and QsfGenerator, from JOP's device
 * parameters; this is where JOP still reads those parameters. The comments are
 * JOP's too, and the renderers print them as given.
 */
object JopConstraints {

  /** The Vivado blocks: the SDRAM's packing after its pins, then each Ethernet
    * mode's timing after the peripherals'. */
  def xdcBlocks(config: BoardDesign, pins: Seq[PinBinding]): Seq[XdcBlock] = {
    // A PHY clock waiver used to be a preset flag; it follows from the pin now
    // (status item 208). A preset still carrying one is refused.
    config.devices.values.filter(_.deviceType == DeviceType.Ethernet).foreach { eth =>
      for (flag <- Seq("rxClkNotClockCapable", "txClkNotClockCapable"))
        require(!eth.params.contains(flag), s"${config.designName}: Ethernet parameter '$flag' is gone -- " +
          "the waiver now follows from the pin (status item 208); remove it from the preset")
    }
    val sdram =
      if (!pins.exists(b => b.kind == PinKind.Sdram || b.kind == PinKind.SdramClock)) Nil
      // Inlined rather than `source`d: two lines that depend only on signal
      // naming. It was a COMMENT once, so a generated file adopted as-is would
      // silently have lost IOB packing.
      else Seq(XdcBlock(PinKind.Sdram, Seq(Blank,
        Comment("SDR SDRAM I/O block packing (deterministic timing)"),
        IoRegister("sdram_DQ[*]"), IoRegister("sdram_DQM[*]"), Blank)))
    sdram ++ ethernet(config).map(XdcBlock(PinKind.Device, _))
  }

  private def param(d: DeviceInstance, key: String) = d.params.getOrElse(key, false) == true

  /** The Vivado clock name of the PLL output that clocks the Ethernet
    * transmitter: Vivado names a clock it derives from a clk_wiz output
    * <port>_<module> (XilinxClkWiz, status item 173). A design whose PLLs make
    * no Ethernet clock is refused: the group would match nothing and Vivado
    * would only warn. */
  private def ethTxClock(config: BoardDesign, mode: String): String = {
    val ethPll = config.plls.find(_.outputs.exists(_.role == PllRole.Eth)).getOrElse(
      throw new IllegalArgumentException(s"${config.designName} has $mode, but none of its PLLs " +
        "makes the transmit clock (PllRole.Eth)"))
    s"${XilinxClkWiz.port(PllRole.Eth)}_${ethPll.module}"
  }

  /** Each Ethernet mode's Vivado timing, in the order the modes are written. */
  private def ethernet(config: BoardDesign): Seq[Seq[XdcLine]] = {
    val eths = config.devices.values.filter(_.deviceType == DeviceType.Ethernet).toSeq
    val eight = BigDecimal("8.000")

    // RGMII at 100 Mb/s (jop.io.Rgmii100). Its TX clock is the board PLL's
    // Ethernet output, which Vivado derives; RXC comes in from the PHY and is
    // asynchronous to everything (the MAC crosses it with CC FIFOs). A single
    // -group makes it asynchronous to every other clock without naming the
    // PLL's, which differ per board.
    val rgmii100 =
      if (!eths.exists(d => param(d, "rgmii") && !param(d, "gigabit"))) Nil
      else Seq(Seq(
        Comment("Ethernet: RGMII at 100 Mb/s (jop.io.Rgmii100)"),
        Comment("RXC is constrained at 8 ns, not 40: with no link, or before"),
        Comment("autonegotiation settles, the PHY runs it at 125 MHz."),
        CreateClock("e_rxc", eight, "e_rxc"), AsyncClock("e_rxc"), ClockRouteWaiver("e_rxc"),
        Comment("TXD/TX_CTL launch, and RXD/RX_CTL are captured, in IOB flops"),
        IoRegister("e_txd[*]"), IoRegister("e_txctl"), IoRegister("e_rxd[*]"), IoRegister("e_rxctl"), Blank))

    // RGMII at 1000 Mb/s (jop.io.Rgmii1000). Unlike every other mode here, the
    // RX pins are TIMED, not false-pathed: at 1000 Mb/s a nibble lasts 4 ns,
    // and the IDELAYE2 taps in front of the IDDRs (`rxDelayTaps`) are chosen
    // from what this lets Vivado report. RXC comes from an RGMII-ID PHY (the
    // i9+'s B50612Ds), centred in the data, which RGMII v2.0 holds valid at
    // least 1.2 ns either side of each edge at the PHY's pins (TsetupT,
    // TholdT). Centre-aligned DDR as Vivado's template writes it: -max is half
    // the period less the setup, -min is the hold, once for each edge. TX:
    // every pin, TXC too, leaves an ODDR on the PLL's 125 MHz output, and the
    // PHY delays TXC itself; Rgmii1000Test holds that structure, and the
    // outputs are false-pathed as GMII's are.
    val rgmii1000 = eths.find(d => param(d, "rgmii") && param(d, "gigabit")).toSeq.map { _ =>
      val period = BigDecimal(1000) / jop.io.Rgmii1000.TxClockMhz
      val valid = BigDecimal("1.2")
      val rx = Seq("e_rxd[*]", "e_rxctl")
      Seq(
        Comment("Ethernet: RGMII at 1000 Mb/s (jop.io.Rgmii1000); RXC from an RGMII-ID PHY,"),
        Comment(s"centred in data valid ${valid.setScale(3, BigDecimal.RoundingMode.HALF_UP)} ns either side of each edge"),
        CreateClock("e_rxc", period, "e_rxc"), AsyncClock("e_rxc"), ClockRouteWaiver("e_rxc"),
        InputDelay("e_rxc", max = true, period / 2 - valid, fallingEdge = false, addDelay = false, rx),
        InputDelay("e_rxc", max = false, valid, fallingEdge = false, addDelay = false, rx),
        InputDelay("e_rxc", max = true, period / 2 - valid, fallingEdge = true, addDelay = true, rx),
        InputDelay("e_rxc", max = false, valid, fallingEdge = true, addDelay = true, rx),
        AsyncClock(ethTxClock(config, "RGMII at 1000 Mb/s")),
        FalsePath(from = false, Seq("e_txc", "e_txd[*]", "e_txctl")), Blank)
    }

    // GMII (RTL8211EG: the Wukong, the DB_FPGA boards). The PHY's
    // source-synchronous timing is not modelled: the inputs are captured in
    // IOB flops and false-pathed, the outputs leave with the PLL's GTX clock.
    // The MAC transmits on the PLL's Ethernet output through CC FIFOs, so that
    // clock is asynchronous to everything too; ungrouped, the V5 timed those
    // crossings as synchronous and missed by 2.591 ns (xc7a100tDbEth).
    val gmii = eths.find(d => param(d, "gmii")).toSeq.map { eth =>
      val er = !param(eth, "noErPins")
      Seq(Comment("Ethernet: GMII at 1 Gb/s (RTL8211EG)"),
        CreateClock("e_rxc", eight, "e_rxc"), AsyncClock("e_rxc"),
        AsyncClock(ethTxClock(config, "GMII Ethernet")), ClockRouteWaiver("e_rxc"),
        FalsePath(from = true, Seq("e_rxd[*]", "e_rxdv") ++ (if (er) Seq("e_rxer") else Nil)),
        FalsePath(from = false, Seq("e_gtxc", "e_txd[*]", "e_txen") ++ (if (er) Seq("e_txer") else Nil)),
        IoRegister("e_rxd[*]"), IoRegister("e_rxdv")) ++
        (if (er) Seq(IoRegister("e_rxer")) else Nil) :+ Blank
    }

    // MII at 100 Mb/s (status items 166, 170): an Ethernet that is neither
    // GMII nor RGMII. Both clocks come from the PHY, each asynchronous to
    // everything; there is no clock wizard output to group. 8 ns, not 40: the
    // PHY runs its clocks at 125 MHz until autonegotiation settles.
    val mii = eths.find(d => !param(d, "gmii") && !param(d, "rgmii")).toSeq.map { eth =>
      val er = !param(eth, "noErPins")
      Seq(Comment("Ethernet: MII at 100 Mb/s (RTL8211EG), both clocks from the PHY")) ++
        Seq("e_rxc", "e_txc").flatMap(c => Seq(CreateClock(c, eight, c), AsyncClock(c))) ++
        Seq(ClockRouteWaiver("e_rxc"), ClockRouteWaiver("e_txc"),
          FalsePath(from = true, Seq("e_rxd[*]", "e_rxdv") ++ (if (er) Seq("e_rxer") else Nil)),
          FalsePath(from = false, Seq("e_txd[*]", "e_txen") ++ (if (er) Seq("e_txer") else Nil)),
          IoRegister("e_rxd[*]"), IoRegister("e_rxdv")) ++
        (if (er) Seq(IoRegister("e_rxer")) else Nil) :+ Blank
    }

    rgmii100 ++ rgmii1000 ++ gmii ++ mii
  }

  /** The Quartus ports captured in their I/O element (FAST_INPUT_REGISTER):
    * a GMII or MII PHY's receive inputs, which the PHY launches on RX_CLK and
    * the MAC captures on the next edge -- a source-synchronous bus whose
    * margin is whatever the capture path does not spend. In record order. */
  def qsfInputRegisters(config: BoardDesign, pins: Seq[PinBinding]): Seq[String] = {
    val singleEdgeRx = config.devices.values.exists(d =>
      d.deviceType == DeviceType.Ethernet && d.params.getOrElse("rgmii", false) != true)
    if (!singleEdgeRx) Nil
    else pins.map(_.port).filter(p => p.startsWith("e_rxd[") || p == "e_rxdv" || p == "e_rxer")
  }
}
