// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.{BoardClock, Manufacturer, PortPull}
import hw.binding.{PortDir, PortRequest}
import spinal.lib.memory.sdram.SdramLayout

/**
 * JOP's naming policy: the top-level ports JOP's tops make for a board
 * device's signals, and what JOP calls them (status item 216, the binding,
 * step 3).
 *
 * JopTop makes its ports from these requests (`hw.binding.Request.make`), and
 * PinResolver binds the same requests to balls (`Request.bind`). So a port
 * and its pin cannot be named apart, which the tables these replaced --
 * DeviceType.verilogPins, DeviceTopWiring.topPins, PinResolver.sdramPinMap
 * -- allowed.
 *
 * The requests also carry JOP's electrical choices (status item 216, step
 * 4.2), which the LPF applies; until then they were LpfGenerator's rules on
 * these port names. A memory bus and the UART transmitter drive real loads
 * (8 mA); a strapped-off control or an indicator does not (4 mA). The UART
 * receive line is pulled up, so an idle line reads as silence rather than as
 * framing errors; the clock and the LEDs say NONE rather than leave the pull
 * to the tool.
 */
object JopPorts {

  /** The board clock the design takes in, on its clock port (`clk_in` on
    * Altera and Lattice). A Xilinx top's `clk` is its default clock domain's,
    * which SpinalHDL makes and names; it is bound, not made. */
  def clock(clock: BoardClock, port: String): PortRequest =
    PortRequest.bool(clock.name, port, PortDir.In).copy(defaultPull = Some(PortPull.Off))

  /** The board clock as a resource: its one signal, on its pin. */
  def clockResource(clock: BoardClock): hw.binding.Resource = hw.binding.Resource(s"clock ${clock.name}", Map(clock.name -> clock.pin))

  /** Whether a UART only transmits: the SD, SPI and config-flash exercisers
    * print results and never take input, so they have no ser_rxd port. */
  def txOnly(params: Map[String, Any]): Boolean =
    params.getOrElse("txOnly", false).asInstanceOf[Boolean]

  /** A UART's ports: TXD out and, unless it only transmits, RXD in. System 0's
    * are `ser_txd` and `ser_rxd`; system n's carry `_n`. */
  def uart(params: Map[String, Any], system: Int = 0): Seq[PortRequest] = {
    val suffix = if (system == 0) "" else s"_$system"
    val tx = PortRequest.bool("TXD", s"ser_txd$suffix", PortDir.Out).copy(drive = Some(8))
    val rx = PortRequest.bool("RXD", s"ser_rxd$suffix", PortDir.In).copy(defaultPull = Some(PortPull.Up))
    if (txOnly(params)) Seq(tx) else Seq(tx, rx)
  }

  /** The reset button's port: the board's SWITCH `reset` signal, on the port
    * JopConfig.resetInput names. Only the Altera and Lattice tops without
    * DRAM make it; the Xilinx `resetn` and the DDR2 top's `reset` are the
    * default clock domain's, which SpinalHDL makes and names. */
  def reset(input: ResetInput): PortRequest = PortRequest.bool("reset", input.port, PortDir.In)

  /** The status LEDs: the `led` bus, bit i on the board's `led<i>`. Its width
    * is the assembly's LED count (`SystemAssembly.ledCount`), and the board
    * must offer led0 to led<n-1>. */
  def leds(count: Int): PortRequest =
    PortRequest.bus("led", PortDir.Out, (0 until count).map(i => s"led$i"))
      .copy(drive = Some(4), defaultPull = Some(PortPull.Off))

  /** The SDR SDRAM's clock output: the chip's CLK, on `sdram_clk`. */
  val sdramClock: PortRequest = PortRequest.bool("CLK", "sdram_clk", PortDir.Out).copy(drive = Some(8))

  /** The SDR SDRAM's ports: spinal.lib's SdramInterface, field by field in
    * its own order, each named `sdram_<field>` and carried on the chip's
    * signals (A<i>, BA<i>, DQ<i>, DQM<i>, CAS_n, CKE, CS_n, RAS_n, WE_n). The
    * widths are the layout's: a 16-bit chip has DQ0-DQ15 and DQM0-DQM1.
    * JopTop names its SdramInterface by these (`Request.adopt`). */
  def sdram(layout: SdramLayout): Seq[(String, PortRequest)] = {
    def bus(field: String, dir: PortDir, prefix: String, n: Int, mA: Int) =
      field -> PortRequest.bus(s"sdram_$field", dir, (0 until n).map(i => s"$prefix$i")).copy(drive = Some(mA))
    def one(field: String, signal: String, mA: Int) =
      field -> PortRequest.bool(signal, s"sdram_$field", PortDir.Out).copy(drive = Some(mA))
    // The bus and its strobes at 8 mA; DQM, CKE and CSn -- strapped off on
    // the Colorlight modules, where they are parked -- at 4.
    Seq(
      bus("ADDR", PortDir.Out, "A", layout.chipAddressWidth, 8),
      bus("BA", PortDir.Out, "BA", layout.bankWidth, 8),
      bus("DQ", PortDir.InOut, "DQ", layout.dataWidth, 8),
      bus("DQM", PortDir.Out, "DQM", layout.bytePerWord, 4),
      one("CASn", "CAS_n", 8), one("CKE", "CKE", 4), one("CSn", "CS_n", 4), one("RASn", "RAS_n", 8),
      one("WEn", "WE_n", 8))
  }

  /** The Ethernet PHY's ports, `e_*`, as each mode has them (the parameters
    * are DeviceType.Ethernet's). Only the ports a mode uses are requested:
    * a declared port without a pin is placed by the fitter wherever it likes.
    *  - RGMII: TXC driven by the FPGA, TXD 4 wide, TX_CTL; RXC, RXD 4 wide,
    *    RX_CTL. At 1000 Mb/s too: RGMII moves a byte per cycle on 4 lines.
    *  - GMII or MII: TXD and RXD `phyDataWidth` wide (8 with GMII, else 4),
    *    TX_EN, RX_DV, RX_CLK, and the error pins unless `noErPins` (the
    *    A-E115FB's connector routes neither). GMII drives GTX_CLK; MII takes
    *    TX_CLK from the PHY.
    *  - Every mode: MDC, MDIO (tri-state), and the PHY's RESET unless
    *    `noPhyReset`.
    * The order is the order JopTop makes them in. */
  def ethernet(params: Map[String, Any]): Seq[PortRequest] = {
    def flag(k: String) = params.getOrElse(k, false).asInstanceOf[Boolean]
    val gmii = flag("gmii")
    val dataWidth = params.getOrElse("phyDataWidth", if (gmii) 8 else 4).asInstanceOf[Int]
    def out1(port: String, signal: String) = PortRequest.bool(signal, port, PortDir.Out)
    def in1(port: String, signal: String) = PortRequest.bool(signal, port, PortDir.In)
    def bus(port: String, dir: PortDir, prefix: String, n: Int) =
      PortRequest.bus(port, dir, (0 until n).map(i => s"$prefix$i"))
    val reset = if (flag("noPhyReset")) Nil else Seq(out1("e_resetn", "RESET"))
    val mdio = Seq(out1("e_mdc", "MDC"), PortRequest.bool("MDIO", "e_mdio", PortDir.InOut))
    val er = !flag("noErPins")
    if (flag("rgmii")) Seq(
      out1("e_txc", "TXC"), bus("e_txd", PortDir.Out, "TXD", 4), out1("e_txctl", "TX_CTL"),
      in1("e_rxc", "RXC"), bus("e_rxd", PortDir.In, "RXD", 4), in1("e_rxctl", "RX_CTL")) ++ mdio ++ reset
    else Seq(bus("e_txd", PortDir.Out, "TXD", dataWidth), out1("e_txen", "TX_EN")) ++
      (if (er) Seq(out1("e_txer", "TX_ER")) else Nil) ++
      Seq(bus("e_rxd", PortDir.In, "RXD", dataWidth), in1("e_rxdv", "RX_DV")) ++
      (if (er) Seq(in1("e_rxer", "RX_ER")) else Nil) ++
      Seq(in1("e_rxc", "RX_CLK")) ++ mdio ++ reset ++
      (if (gmii) Seq(out1("e_gtxc", "GTX_CLK")) else Seq(in1("e_txc", "TX_CLK")))
  }

  private def flag(params: Map[String, Any], k: String) = params.getOrElse(k, false).asInstanceOf[Boolean]
  private def out1(port: String, signal: String) = PortRequest.bool(signal, port, PortDir.Out)
  private def in1(port: String, signal: String) = PortRequest.bool(signal, port, PortDir.In)
  private def bus(port: String, dir: PortDir, prefix: String, n: Int) =
    PortRequest.bus(port, dir, (0 until n).map(i => s"$prefix$i"))

  /** An SD card in SPI mode: CLK, MOSI on CMD, MISO on DAT0, CS on DAT3, and
    * the card detect unless `noCardDetect` (a board that does not route the
    * socket's detect switch to the FPGA has no sd_spi_cd port). */
  def sdSpi(params: Map[String, Any]): Seq[PortRequest] =
    Seq(out1("sd_spi_clk", "CLK"), out1("sd_spi_mosi", "CMD"), in1("sd_spi_miso", "DAT0"),
      out1("sd_spi_cs", "DAT3")) ++
      (if (flag(params, "noCardDetect")) Nil else Seq(in1("sd_spi_cd", "CD")))

  /** An SD card on its native 4-bit bus: CLK, then CMD and DAT0-DAT3 as
    * tri-states, and the card detect unless `noCardDetect`. The board pulls
    * CMD and DAT0-3 up itself (the DB_FPGA's 4.7 kOhm R69-R74). */
  def sdNative(params: Map[String, Any]): Seq[PortRequest] = {
    def io(port: String, signal: String) = PortRequest.bool(signal, port, PortDir.InOut)
    Seq(out1("sd_clk", "CLK"), io("sd_cmd", "CMD")) ++ (0 to 3).map(i => io(s"sd_dat_$i", s"DAT$i")) ++
      (if (flag(params, "noCardDetect")) Nil else Seq(in1("sd_cd", "CD")))
  }

  /** A VGA output, text or DMA: HS, VS and 5-6-5 RGB. */
  val vga: Seq[PortRequest] =
    Seq(out1("vga_hs", "HS"), out1("vga_vs", "VS"),
      bus("vga_r", PortDir.Out, "R", 5), bus("vga_g", PortDir.Out, "G", 6), bus("vga_b", PortDir.Out, "B", 5))

  /** The configuration flash. On Altera, the EPCS's DCLK, nCS, ASDO and
    * DATA0. On Xilinx, only MISO is a user pin (STARTUPE2 drives the clock),
    * and no Xilinx board declares its flash yet, so binding one is refused
    * until a board does. No other family has one. */
  def cfgFlash(manufacturer: Manufacturer): Seq[PortRequest] = manufacturer match {
    case Manufacturer.Altera =>
      Seq(out1("cf_dclk", "DCLK"), out1("cf_ncs", "NCS"), out1("cf_asdo", "ASDO"), in1("cf_data0", "DATA0"))
    case Manufacturer.Xilinx => Seq(in1("cf_miso", "MISO"))
    case _ => Nil
  }

  /** A device's requests, by its type; None for a type without top-level
    * pins (a Custom type, which a board's own package wires). */
  def of(device: DeviceInstance, manufacturer: Manufacturer): Option[Seq[PortRequest]] = device.deviceType match {
    case DeviceType.Uart                       => Some(uart(device.params))
    case DeviceType.Ethernet                   => Some(ethernet(device.params))
    case DeviceType.SdSpi                      => Some(sdSpi(device.params))
    case DeviceType.SdNative                   => Some(sdNative(device.params))
    case DeviceType.VgaDma | DeviceType.VgaText => Some(vga)
    case DeviceType.CfgFlash                   => Some(cfgFlash(manufacturer))
    case _                                     => None
  }
}
