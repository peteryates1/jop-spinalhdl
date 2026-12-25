// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.binding.{PortDir, PortRequest}
import spinal.lib.memory.sdram.SdramLayout

/**
 * JOP's naming policy: the top-level ports JOP's tops make for a board
 * device's signals, and what JOP calls them (status item 216, the binding,
 * step 3).
 *
 * JopTop makes its ports from these requests (`hw.binding.Request.make`), and
 * PinResolver binds the same requests to balls (`Request.bind`). So a port
 * and its pin cannot be named apart, which DeviceType.verilogPins allowed.
 * Device types not yet requested this way still name their ports there.
 */
object JopPorts {

  /** Whether a UART only transmits: the SD, SPI and config-flash exercisers
    * print results and never take input, so they have no ser_rxd port. */
  def txOnly(params: Map[String, Any]): Boolean =
    params.getOrElse("txOnly", false).asInstanceOf[Boolean]

  /** A UART's ports: TXD out and, unless it only transmits, RXD in. System 0's
    * are `ser_txd` and `ser_rxd`; system n's carry `_n`. */
  def uart(params: Map[String, Any], system: Int = 0): Seq[PortRequest] = {
    val suffix = if (system == 0) "" else s"_$system"
    val tx = PortRequest.bool("TXD", s"ser_txd$suffix", PortDir.Out)
    if (txOnly(params)) Seq(tx) else Seq(tx, PortRequest.bool("RXD", s"ser_rxd$suffix", PortDir.In))
  }

  /** The reset button's port: the board's SWITCH `reset` signal, on the port
    * JopConfig.resetInput names. Only the Altera and Lattice tops without
    * DRAM make it; the Xilinx `resetn` and the DDR2 top's `reset` are the
    * default clock domain's, which SpinalHDL makes and names. */
  def reset(input: ResetInput): PortRequest = PortRequest.bool("reset", input.port, PortDir.In)

  /** The status LEDs: the `led` bus, bit i on the board's `led<i>`. Its width
    * is the assembly's LED count (`SystemAssembly.ledCount`), and the board
    * must offer led0 to led<n-1>. */
  def leds(count: Int): PortRequest = PortRequest.bus("led", PortDir.Out, (0 until count).map(i => s"led$i"))

  /** The SDR SDRAM's clock output: the chip's CLK, on `sdram_clk`. */
  val sdramClock: PortRequest = PortRequest.bool("CLK", "sdram_clk", PortDir.Out)

  /** The SDR SDRAM's ports: spinal.lib's SdramInterface, field by field in
    * its own order, each named `sdram_<field>` and carried on the chip's
    * signals (A<i>, BA<i>, DQ<i>, DQM<i>, CAS_n, CKE, CS_n, RAS_n, WE_n). The
    * widths are the layout's: a 16-bit chip has DQ0-DQ15 and DQM0-DQM1.
    * JopTop names its SdramInterface by these (`Request.adopt`). */
  def sdram(layout: SdramLayout): Seq[(String, PortRequest)] = {
    def bus(field: String, dir: PortDir, prefix: String, n: Int) =
      field -> PortRequest.bus(s"sdram_$field", dir, (0 until n).map(i => s"$prefix$i"))
    def one(field: String, signal: String) = field -> PortRequest.bool(signal, s"sdram_$field", PortDir.Out)
    Seq(
      bus("ADDR", PortDir.Out, "A", layout.chipAddressWidth),
      bus("BA", PortDir.Out, "BA", layout.bankWidth),
      bus("DQ", PortDir.InOut, "DQ", layout.dataWidth),
      bus("DQM", PortDir.Out, "DQM", layout.bytePerWord),
      one("CASn", "CAS_n"), one("CKE", "CKE"), one("CSn", "CS_n"), one("RASn", "RAS_n"), one("WEn", "WE_n"))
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

  /** The requests for a device, if its type is requested this way; None for
    * the types that still name their ports in DeviceType.verilogPins. */
  def of(device: DeviceInstance): Option[Seq[PortRequest]] = device.deviceType match {
    case DeviceType.Uart     => Some(uart(device.params))
    case DeviceType.Ethernet => Some(ethernet(device.params))
    case _                   => None
  }
}
