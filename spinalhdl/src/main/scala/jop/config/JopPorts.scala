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

  /** The requests for a device, if its type is requested this way; None for
    * the types that still name their ports in DeviceType.verilogPins. */
  def of(device: DeviceInstance): Option[Seq[PortRequest]] = device.deviceType match {
    case DeviceType.Uart => Some(uart(device.params))
    case _               => None
  }
}
