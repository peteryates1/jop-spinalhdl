// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import spinal.core._
import jop.io._

/**
 * Known I/O device types — sealed enum carrying factory and bus metadata.
 *
 * Each case object defines everything needed to instantiate and wire a device:
 * address space, interrupts, pin mapping, and a factory that creates the
 * SpinalHDL component.  Adding a new device type = adding one case object here.
 */
sealed trait DeviceType {
  def key: String
  def addrBits: Int
  def interruptCount: Int
  def hasDma: Boolean = false
  def registerNames: Seq[(Int, String)] = Seq.empty
  // Its top-level ports are requested: JopPorts.of names them, JopTop makes
  // them and PinResolver binds them (status item 216, step 3).
  def create(cfg: JopCoreConfig, params: Map[String, Any], ctx: DeviceContext): Component with HasBusIo
  override def toString: String = key
}

object DeviceType {

  case object Uart extends DeviceType {
    val key = "uart"
    val addrBits = 1
    val interruptCount = 2
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"))
    // Its ports are requested, not listed here: JopPorts.uart names them,
    // JopTop makes them and PinResolver binds them (status item 216, step 3).
    // `txOnly` for designs that only report -- the SD, SPI and config-flash
    // exercisers print results and never take input, so they have no ser_rxd
    // port. Constraining one is not harmless: the tool assigns a pin to a port
    // that does not exist and says so only in a warning.
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.Uart(
        baudRate = p.getOrElse("baudRate", cfg.uartBaudRate).asInstanceOf[Int],
        clkFreq = cfg.clkFreq)
  }

  case object Ethernet extends DeviceType {
    val key = "ethernet"
    val addrBits = 4
    val interruptCount = 1
    /** `rgmii` (jop.io.Rgmii100): RGMII at 100 Mb/s, TXC driven by the FPGA.
      * With `gigabit` too (jop.io.Rgmii1000): RGMII at 1000, the MAC 8 bits
      * wide, its RX delayed `rxDelayTaps` IDELAYE2 taps.
      * `noPhyReset`: the design leaves the PHY's reset alone, so there is no
      * e_resetn port.
      * `noErPins`: the board routes neither RX_ER nor TX_ER (the A-E115FB's
      * connector), so there is no e_rxer or e_txer port; the MAC sees no
      * receive errors and transmits none.
      * Its ports are requested (JopPorts.ethernet; status item 216, step 3),
      * which JopTop makes and PinResolver binds.
      * `rxCapture`: the MAC's RX capture, a diagnostic (jop.io.Mac).
      * `rxBufferBytes`: the MAC's receive buffer, a power of two (default
      * Mac.RxBufferBytes, 16 KB; 2 KB, one full-size frame, lost the second
      * of two that arrived back to back).
      * `udpEcho`: the MAC's hardware UDP echo, at line rate (jop.io.UdpEcho;
      * an 8-bit MAC). JOP turns it on: EthDriver.udpEcho. */
    /** The MAC's PHY width. RGMII's follows its speed -- a nibble at 100 Mb/s,
      * a byte at 1000 -- so a preset cannot pair the wrong one with it. */
    def macWidth(p: Map[String, Any]): Int =
      if (p.getOrElse("rgmii", false).asInstanceOf[Boolean])
        (if (p.getOrElse("gigabit", false).asInstanceOf[Boolean]) 8 else 4)
      else p.getOrElse("phyDataWidth", 4).asInstanceOf[Int]
    /** The MAC's receive buffer in bytes: `rxBufferBytes`, or the default. */
    def rxBufferBytes(p: Map[String, Any]): Int =
      p.getOrElse("rxBufferBytes", Mac.RxBufferBytes).asInstanceOf[Int]
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      Eth(
        txCd = ctx.ethTxCd.get,
        rxCd = ctx.ethRxCd.get,
        phyTxDataWidth = macWidth(p),
        phyRxDataWidth = macWidth(p),
        mdioClkDivider = p.getOrElse("mdioClkDivider", 40).asInstanceOf[Int],
        rxBufferByteSize = rxBufferBytes(p),
        rxCapture = p.getOrElse("rxCapture", false).asInstanceOf[Boolean],
        udpEcho = p.getOrElse("udpEcho", false).asInstanceOf[Boolean])
  }

  case object SdSpi extends DeviceType {
    val key = "sdspi"
    val addrBits = 2
    val interruptCount = 1
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"), (2, "CLK_DIV"))
    /** `noCardDetect` for a board that does not route the socket's detect
      * switch to the FPGA -- the DB_FPGA V5 is one: its SD block was copied
      * from V4, but V5 moved the console onto the pin V4 used for CD. Leaving
      * the entry in put sd_spi_cd and ser_txd on the same FPGA pin. Dropping
      * only the CONSTRAINT would leave the port declared and unconstrained,
      * i.e. floating, so the request (JopPorts.sdSpi) drops the port too.
      * Same shape as `txOnly`. */
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.SdSpi(clkDivInit = p.getOrElse("clkDivInit", 199).asInstanceOf[Int])
  }

  case object SdNative extends DeviceType {
    val key = "sdnative"
    val addrBits = 4
    val interruptCount = 1
    /** `tristateIndexed` for a design whose bidirectional pins go through
      * `InOutWrapper`: it turns each `TriState(Bool)` into `inout wire [0:0]`,
      * so the port Quartus wants is `sd_cmd[0]`, not `sd_cmd`. That is a
      * property of how the DESIGN declares its ports, not of the SD card, which
      * is why it is an instance parameter and not baked in here. See the SdSpi
      * note for `noCardDetect`. The ports: JopPorts.sdNative. */
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.SdNative(clkDivInit = p.getOrElse("clkDivInit", 99).asInstanceOf[Int])
  }

  case object VgaDma extends DeviceType {
    val key = "vgadma"
    val addrBits = 2
    val interruptCount = 1
    override val hasDma = true
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      VgaBmbDma(
        bmbParam = cfg.memConfig.bmbParameter,
        vgaCd = ctx.vgaCd.get,
        fifoDepth = p.getOrElse("fifoDepth", 512).asInstanceOf[Int])
  }

  case object VgaText extends DeviceType {
    val key = "vgatext"
    val addrBits = 4
    val interruptCount = 1
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.VgaText(vgaCd = ctx.vgaCd.get)
  }

  case object CfgFlash extends DeviceType {
    val key = "cfgflash"
    val addrBits = 1
    val interruptCount = 0
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"))
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      ConfigFlash(clkDivInit = p.getOrElse("clkDivInit", 3).asInstanceOf[Int])
  }

  /** Custom device type for external peripherals not defined in jop-spinalhdl.
   *  Allows board-specific packages to register I/O devices with JopCore. */
  case class Custom(
    key: String,
    addrBits: Int,
    interruptCount: Int = 0,
    override val registerNames: Seq[(Int, String)] = Seq.empty,
    factory: (JopCoreConfig, Map[String, Any], DeviceContext) => Component with HasBusIo
  ) extends DeviceType {
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      factory(cfg, p, ctx)
  }

  val all: Seq[DeviceType] = Seq(Uart, Ethernet, SdNative, SdSpi, VgaDma, VgaText, CfgFlash)

  def byKey(key: String): Option[DeviceType] = all.find(_.key == key)
}

/**
 * A named device instance within a core or cluster.
 *
 * @param deviceType  I/O device type (carries factory, address space, pin map)
 * @param mapping     Signal → board connector pin (e.g., "txd" -> "j10.1")
 * @param params      Device-specific parameters (baud rate, clock divider, etc.)
 * @param devicePart  Physical device part name on the board (e.g., "CP2102N", "RTL8211EG").
 *                    Used by PinResolver to look up pin mappings from BoardDevice.
 */
case class DeviceInstance(
  deviceType: DeviceType,
  mapping: Map[String, String] = Map.empty,
  params: Map[String, Any] = Map.empty,
  devicePart: Option[String] = None
)
