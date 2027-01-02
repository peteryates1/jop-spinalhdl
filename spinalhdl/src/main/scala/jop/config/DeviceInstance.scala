// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import spinal.core._
import hw.{FpgaFamily, Manufacturer, PllRole, SystemAssembly}
import hw.binding.{PortRequest, Resource}
import jop.io._

/**
 * An I/O device type: what JOP needs to place a device on its I/O bus, make
 * its top-level ports, wire them, and build it.
 *
 * Open since status item 220, step 3.1. A component in another package, or
 * another repository, defines its own type (the tests' thirdparty.gpio.GpioOutType
 * is one), and a design names it in a DeviceInstance, or by key through a
 * DeviceRegistry. Until then the trait was sealed, and a type's ports and
 * wiring were rows in two tables that matched on every type (JopPorts.of,
 * DeviceTopWirings).
 */
trait DeviceType {
  def key: String
  def addrBits: Int
  def interruptCount: Int
  def hasDma: Boolean = false
  /** Placed in the wide I/O window rather than the core's page (status item
    * 220, step 3.4): a device whose driver is a hardware object, to which the
    * address costs nothing. */
  def wide: Boolean = false
  /** Whether a core may have more than one (status item 220, step 3.8). Not a
    * type whose Java has one address, one interrupt and one driver object; a
    * RegIf device's is written for each. */
  def several: Boolean = false
  /** The Java that makes its model in JopSim, a com.jopdesign.tools.SimDevice:
    * `new GpioSim(8)`, or with its package. None: a device JopSim models itself, or
    * not at all (status item 220, step 3.8). */
  def simModel(p: Map[String, Any]): Option[String] = None
  def registerNames: Seq[(Int, String)] = Seq.empty

  /** The parameters it takes, each typed, with its values and its default. */
  def parameters: Seq[DeviceParam] = Seq.empty
  /** Names it no longer takes, each with why; they are refused with the reason. */
  def retired: Map[String, String] = Map.empty
  /** Rules between its parameters: what is wrong with `p`, whose values are
    * each already of their own type and range. */
  protected def combinationRefusals(p: Map[String, Any]): Seq[String] = Seq.empty

  /** Its top-level ports, which it requests of its board device: JopTop makes
    * them and PinResolver binds them (status item 216). None for a type with
    * no pins. */
  def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = Seq.empty
  /** What they are requested of: the board's `part`. */
  def resource(assembly: SystemAssembly, part: String): Resource = Resource.device(assembly, part)
  /** How JopTop wires those ports to the device. None for a type with no
    * pins, and for the UART, whose ports JopTop wires itself (its hang
    * detector and clock crossing). */
  def topWiring: Option[DeviceTopWiring] = None

  /** The clocks it has the design's PLL make, where its mode needs them. */
  def clocks: Set[PllRole] = Set.empty

  /** Why an FPGA of `family` cannot have one, if it cannot. */
  def refusalOn(family: FpgaFamily): Option[String] = None

  def create(cfg: JopCoreConfig, params: Map[String, Any], ctx: DeviceContext): Component with HasBusIo

  /** Everything wrong with `p`: a name it does not take or has retired, a
    * value of the wrong type or out of range, then a rule between them. */
  final def refusals(p: Map[String, Any]): Seq[String] = {
    val known = parameters.map(d => d.name -> d).toMap
    val each = p.toSeq.sortBy(_._1).flatMap { case (name, value) =>
      known.get(name) match {
        case Some(d) => d.refusal(value)
        case None => Some(retired.get(name).fold(
          s"no parameter '$name' (it takes ${if (parameters.isEmpty) "none" else parameters.map(_.name).mkString(", ")})")(
          why => s"'$name' is retired: $why"))
      }
    }
    if (each.nonEmpty) each else combinationRefusals(p)
  }

  /** Refuses `p` if anything is wrong with it, naming this type and each fault. */
  final def check(p: Map[String, Any]): Unit = {
    val faults = refusals(p)
    require(faults.isEmpty, s"$key: ${faults.mkString("; ")}")
  }

  /** A flag's value: off unless given. */
  final def flag(p: Map[String, Any], name: String): Boolean = declared(name) match {
    case _: DeviceParam.Flag => p.get(name).exists(_.asInstanceOf[Boolean])
    case _ => throw new IllegalArgumentException(s"$key's '$name' is not a flag")
  }

  /** A number's value, else its default; None if it has neither. */
  final def intOption(p: Map[String, Any], name: String): Option[Int] = declared(name) match {
    case n: DeviceParam.Number => p.get(name).map(_.asInstanceOf[Int]).orElse(n.default)
    case _ => throw new IllegalArgumentException(s"$key's '$name' is not a number")
  }

  /** A number's value, else its default. */
  final def int(p: Map[String, Any], name: String): Int = intOption(p, name).getOrElse(
    throw new IllegalArgumentException(s"$key's '$name' has no default: its reader supplies one"))

  private def declared(name: String): DeviceParam = parameters.find(_.name == name).getOrElse(
    throw new IllegalArgumentException(s"$key has no parameter '$name' to read"))

  override def toString: String = key
}

/**
 * A device type whose registers are described with RegIf (status item 220, step
 * 3.3). Every build gets its Java driver, com.jopdesign.hw.<device>, and its
 * constants in Const.java, written from that description: IO_, HAS_ and INT_
 * with the device's name in capitals, and its registers and fields.
 */
trait RegIfDeviceType extends DeviceType {
  /** The device's name in Java: its driver's class, and its constants in capitals. */
  def device: String
  /** The device, which needs only its parameters. */
  def component(p: Map[String, Any]): Component with RegIfDevice
  /** As `component` makes it, unless it is to know its core's clock. */
  def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext): Component with HasBusIo = component(p)
  override def wide: Boolean = true
  override def several: Boolean = true
  /** Whether a design without one may call another device by its name, and its programs then
    * have that one under it. So for a type whose name designs had used before it came. */
  def yieldsName: Boolean = false

  private val maps = scala.collection.concurrent.TrieMap[Map[String, Any], RegIfMap]()

  /** Its registers with the parameters `p`, read off the component. */
  final def registerMap(p: Map[String, Any]): RegIfMap = maps.getOrElseUpdate(p, {
    check(p)
    val m = RegIfMap.of(device)(component(p))
    require(m.words == 1 << addrBits,
      s"$key: its window is ${1 << addrBits} words (addrBits $addrBits), its component's registers have ${m.words}")
    m
  })
}

object DeviceType {
  import DeviceParam.{Between, Flag, Number, OneOf, PowerOfTwo}

  case object Uart extends DeviceType {
    val key = "uart"
    val addrBits = 1
    val interruptCount = 2
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"))
    override val parameters = Seq(
      Number("baudRate", Between(1, Int.MaxValue), None,
        "the line rate; absent, the core's uartBaudRate (JopConfig sets one on every UART it resolves)"),
      // The SD, SPI and config-flash exercisers print results and never take
      // input. Constraining a port that does not exist is not harmless: the
      // tool assigns a pin to it and says so only in a warning.
      Flag("txOnly", "it only transmits: no ser_rxd port"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.uart(p)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.Uart(
        baudRate = intOption(p, "baudRate").getOrElse(cfg.uartBaudRate),
        clkFreq = cfg.clkFreq,
        debug = cfg.debug.exists(_.console) && cfg.cpuId == 0)
  }

  case object Ethernet extends DeviceType {
    val key = "ethernet"
    val addrBits = 4
    val interruptCount = 1
    override val parameters = Seq(
      Flag("gmii", "GMII at 1000 Mb/s: 8 data lines each way, GTX_CLK driven by the FPGA " +
        "(the RTL8211EG of the Wukong and the DB_FPGA boards). With neither this nor rgmii, MII at 100 Mb/s"),
      Flag("rgmii", "RGMII, TXC driven by the FPGA: at 100 Mb/s (jop.io.Rgmii100) unless gigabit"),
      Flag("gigabit", "with rgmii: RGMII at 1000 Mb/s (jop.io.Rgmii1000), the MAC 8 bits wide"),
      Number("phyDataWidth", OneOf(Seq(4, 8)), None,
        "the PHY's data lines each way with GMII or MII, which the mode sets: 8 with GMII, 4 with MII"),
      Number("rxDelayTaps", Between(0, 31), Some(0),
        "with RGMII at 1000 Mb/s, the IDELAYE2 taps in front of the RX IDDRs"),
      Number("phyAddr", Between(0, 31), None,
        "the PHY's MDIO address; absent, the driver scans and takes the first PHY to answer"),
      Flag("noPhyReset", "the design leaves the PHY's reset alone: no e_resetn port"),
      Flag("noErPins", "the board routes neither RX_ER nor TX_ER (the A-E115FB's connector): no e_rxer " +
        "or e_txer port; the MAC sees no receive errors and transmits none"),
      Flag("rxCapture", "the MAC's RX capture, a diagnostic (jop.io.Mac)"),
      Number("rxBufferBytes", PowerOfTwo(2048, 1 << 30), Some(Mac.RxBufferBytes),
        "the MAC's receive buffer (2 KB, one full-size frame, lost the second of two that arrived back to back)"),
      Flag("udpEcho", "the MAC's hardware UDP echo, at line rate (jop.io.UdpEcho); JOP turns it on: EthDriver.udpEcho"),
      Number("mdioClkDivider", Between(1, Int.MaxValue), Some(40), "MDC is the system clock / (2 x this)"))
    // A PHY clock's waiver used to be a preset flag (status item 208).
    override val retired = Seq("rxClkNotClockCapable", "txClkNotClockCapable").map(_ ->
      "the clock's route waiver follows from its pin now (status item 208); remove it from the preset").toMap

    /** The PHY's data lines each way with GMII or MII: the mode's. Until
      * 2026-12-25 the ports took 8 with GMII by default and the MAC 4; every
      * preset gave the width, so no build met it. */
    def lineWidth(p: Map[String, Any]): Int = if (flag(p, "gmii")) 8 else 4
    /** The MAC's width. RGMII's follows its speed -- a nibble at 100 Mb/s, a
      * byte at 1000 -- so a preset cannot pair the wrong one with it. */
    def macWidth(p: Map[String, Any]): Int =
      if (flag(p, "rgmii")) (if (flag(p, "gigabit")) 8 else 4) else lineWidth(p)
    /** The MAC's receive buffer in bytes. */
    def rxBufferBytes(p: Map[String, Any]): Int = int(p, "rxBufferBytes")

    /** A parameter the mode would ignore is refused, as two modes at once are. */
    override protected def combinationRefusals(p: Map[String, Any]): Seq[String] = {
      val gmii = flag(p, "gmii")
      val rgmii = flag(p, "rgmii")
      val gigabit = flag(p, "gigabit")
      Seq(
        (gmii && rgmii) -> "'gmii' and 'rgmii' both: a PHY has one interface (GMII, RGMII, or MII with neither)",
        (gigabit && !rgmii) -> "'gigabit' is RGMII's: GMII runs at 1000 Mb/s already, and MII never does",
        (p.contains("rxDelayTaps") && !(rgmii && gigabit)) ->
          "'rxDelayTaps' sets the IDELAYs of RGMII at 1000 Mb/s, and this PHY is not that",
        (p.contains("noErPins") && rgmii) -> "'noErPins': RGMII has no error pins",
        (p.contains("phyDataWidth") && rgmii) -> "'phyDataWidth': RGMII's width follows its speed",
        (!rgmii && p.get("phyDataWidth").exists(_ != lineWidth(p))) ->
          s"'phyDataWidth' is ${lineWidth(p)} with ${if (gmii) "GMII" else "MII"}, the mode's width",
        (flag(p, "udpEcho") && macWidth(p) != 8) -> "'udpEcho' needs a byte-wide MAC: GMII, or RGMII with gigabit",
        (flag(p, "udpEcho") && flag(p, "rxCapture")) -> "'udpEcho' and 'rxCapture' both use the MAC's registers 5 to 7"
      ).collect { case (true, why) => why }
    }

    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.ethernet(p)
    override def topWiring: Option[DeviceTopWiring] = Some(EthernetTopWiring)
    override def clocks: Set[PllRole] = Set(PllRole.Eth, PllRole.IdelayRef)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      Eth(
        txCd = ctx.ethTxCd.get,
        rxCd = ctx.ethRxCd.get,
        phyTxDataWidth = macWidth(p),
        phyRxDataWidth = macWidth(p),
        mdioClkDivider = int(p, "mdioClkDivider"),
        rxBufferByteSize = rxBufferBytes(p),
        rxCapture = flag(p, "rxCapture"),
        udpEcho = flag(p, "udpEcho"))
  }

  /** `noCardDetect` is for a board that does not route the socket's detect
    * switch to the FPGA -- the DB_FPGA V5 is one: its SD block was copied from
    * V4, but V5 moved the console onto the pin V4 used for CD. Leaving the
    * entry in put sd_spi_cd and ser_txd on the same FPGA pin. Dropping only the
    * CONSTRAINT would leave the port declared and unconstrained, i.e.
    * floating, so the request drops the port too. Same shape as `txOnly`. */
  private val noCardDetect = Flag("noCardDetect", "the board does not route the card-detect switch: no CD port")

  case object SdSpi extends DeviceType {
    val key = "sdspi"
    val addrBits = 2
    val interruptCount = 1
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"), (2, "CLK_DIV"))
    override val parameters = Seq(
      Number("clkDivInit", Between(0, 0xFFFF), Some(199), "the SPI clock divider at reset (a 16-bit register)"),
      noCardDetect)
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.sdSpi(p)
    override def topWiring: Option[DeviceTopWiring] = Some(SdSpiTopWiring)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.SdSpi(clkDivInit = int(p, "clkDivInit"))
  }

  case object SdNative extends DeviceType {
    val key = "sdnative"
    val addrBits = 4
    val interruptCount = 1
    /** Its tri-states (CMD, DAT0-3) bind bare -- `sd_cmd`, though
      * InOutWrapper makes each an `inout [0:0]`. Until 2026-12-25 the SD
      * exerciser bound `sd_cmd[0]` (a `tristateIndexed` parameter), copied
      * from its hand-written project as "what Quartus wants"; Quartus placed
      * both forms identically (status item 216). See `noCardDetect` above. */
    override val parameters = Seq(
      Number("clkDivInit", Between(0, 1023), Some(99),
        "the SD clock divider at reset (a 10-bit register; 99 gives 400 kHz at 80 MHz)"),
      noCardDetect)
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.sdNative(p)
    override def topWiring: Option[DeviceTopWiring] = Some(SdNativeTopWiring)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.SdNative(clkDivInit = int(p, "clkDivInit"))
  }

  case object VgaDma extends DeviceType {
    val key = "vgadma"
    val addrBits = 2
    val interruptCount = 1
    override val hasDma = true
    override val parameters = Seq(
      Number("fifoDepth", PowerOfTwo(2, 1 << 30), Some(512), "the pixel FIFO across the clock domains, in 32-bit words"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.vga
    override def topWiring: Option[DeviceTopWiring] = Some(VgaTopWiring)
    override def clocks: Set[PllRole] = Set(PllRole.Vga)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      VgaBmbDma(
        bmbParam = cfg.memConfig.bmbParameter,
        vgaCd = ctx.vgaCd.get,
        fifoDepth = int(p, "fifoDepth"))
  }

  case object VgaText extends DeviceType {
    val key = "vgatext"
    val addrBits = 4
    val interruptCount = 1
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.vga
    override def topWiring: Option[DeviceTopWiring] = Some(VgaTopWiring)
    override def clocks: Set[PllRole] = Set(PllRole.Vga)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.VgaText(vgaCd = ctx.vgaCd.get)
  }

  case object CfgFlash extends DeviceType {
    val key = "cfgflash"
    val addrBits = 1
    val interruptCount = 0
    override val registerNames = Seq((0, "STATUS"), (1, "DATA"))
    override val parameters = Seq(
      Number("clkDivInit", Between(0, 0xFFFF), Some(3), "the flash clock divider at reset (a 16-bit register)"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.cfgFlash(manufacturer)
    override def topWiring: Option[DeviceTopWiring] = Some(ConfigFlashTopWiring)
    def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      ConfigFlash(clkDivInit = int(p, "clkDivInit"))
  }

  /** General-purpose pins, described with RegIf (status item 220, step 3.3).
    * It asks its board device for IO0 .. IO<width-1>. */
  case object Gpio extends RegIfDeviceType {
    val key = "gpio"
    val device = "Gpio"
    val addrBits: Int = jop.io.Gpio.ADDR_BITS
    val interruptCount = 1
    override val parameters = Seq(
      Number("width", Between(1, 32), Some(8), "the number of pins"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = JopPorts.gpio(p)
    override def topWiring: Option[DeviceTopWiring] = Some(GpioTopWiring)
    def component(p: Map[String, Any]) = jop.io.Gpio(width = int(p, "width"))
    override def simModel(p: Map[String, Any]) = Some(s"new GpioSim(${int(p, "width")})")
  }

  /** The board's lights that the design leaves to its programs; the switch `leds`
    * (LedsOverride) counts them. The first are bits of the design's own `led`, as
    * BoardLights has them, and the last `ownPins` are other boards' LEDs. */
  case object Leds extends RegIfDeviceType {
    val key = "leds"
    val device = "Leds"
    override def yieldsName: Boolean = true
    val addrBits: Int = jop.io.Leds.ADDR_BITS
    val interruptCount = 0
    override def several: Boolean = false
    override val parameters = Seq(
      Number("count", Between(1, 32), Some(8), "the number of lights"),
      Number("ownPins", Between(0, 32), Some(0), "how many of them, the last, are not on the design's `led`"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] =
      Some(int(p, "ownPins")).filter(_ > 0).map(JopPorts.programLeds).toSeq
    override def resource(assembly: SystemAssembly, part: String): Resource =
      Resource("the other boards' LEDs", assembly.otherLeds.zipWithIndex.map { case ((ref, _), i) => s"light$i" -> ref }.toMap)
    override def topWiring: Option[DeviceTopWiring] = Some(LedsTopWiring)
    def component(p: Map[String, Any]) = jop.io.Leds(int(p, "count"))
    override def simModel(p: Map[String, Any]) = Some(s"new LedsSim(${int(p, "count")})")
  }

  /** The board's buttons but the reset; the switch `buttons` (ButtonsOverride) counts them. */
  case object Buttons extends RegIfDeviceType {
    val key = "buttons"
    val device = "Buttons"
    override def yieldsName: Boolean = true
    val addrBits: Int = jop.io.Buttons.ADDR_BITS
    val interruptCount = 1
    override def several: Boolean = false
    override val parameters = Seq(
      Number("count", Between(1, 32), Some(8), "the number of buttons"),
      Number("settleMicros", Between(1, 100000), Some(10000), "how often they are looked at, in microseconds: longer than they bounce"))
    override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] = Seq(JopPorts.buttons(int(p, "count")))
    override def resource(assembly: SystemAssembly, part: String): Resource =
      Resource("the boards' BUTTONS", assembly.buttons.zipWithIndex.map { case (ref, i) => s"button$i" -> ref }.toMap)
    override def topWiring: Option[DeviceTopWiring] = Some(ButtonsTopWiring)
    /** For its registers, which no clock changes. */
    def component(p: Map[String, Any]) = jop.io.Buttons(int(p, "count"), sampleCycles = 2)
    override def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext) =
      jop.io.Buttons(int(p, "count"), jop.io.Buttons.cycles(cfg.clkFreq, int(p, "settleMicros")))
    override def simModel(p: Map[String, Any]) = Some(s"new ButtonsSim(${int(p, "count")})")
  }

  /** The FPGA's temperature and supply voltages (status item 238). It has no
    * pins: the top gives it what the chip's one sensor reads. */
  case object Xadc extends RegIfDeviceType {
    val key = "xadc"
    val device = "Xadc"
    val addrBits: Int = jop.io.Xadc.ADDR_BITS
    val interruptCount = 0
    override def several: Boolean = false
    override def topWiring: Option[DeviceTopWiring] = Some(XadcTopWiring)
    override def refusalOn(family: FpgaFamily): Option[String] = family match {
      case FpgaFamily.Artix7 | FpgaFamily.Kintex7 => None
      case _ => Some("it is the sensor of a Xilinx 7-series FPGA")
    }
    def component(p: Map[String, Any]) = jop.io.Xadc()
    override def simModel(p: Map[String, Any]) = Some("new XadcSim()")
  }
}

/**
 * A named device instance within a core or cluster.
 *
 * @param deviceType  I/O device type (its factory, address space, parameters, ports, wiring)
 * @param params      Its type's parameters (baud rate, clock divider, etc.), checked when made
 * @param devicePart  Physical device part name on the board (e.g., "CP2102N", "RTL8211EG").
 *                    Used by PinResolver to look up pin mappings from BoardDevice.
 */
case class DeviceInstance(
  deviceType: DeviceType,
  params: Map[String, Any] = Map.empty,
  devicePart: Option[String] = None
) {
  // Its parameters are its type's, each of its type and in its range (status
  // item 220, step 3.1): a misspelt or retired name is refused here, by name.
  deviceType.check(params)

  /** A flag parameter: off unless given. */
  def flag(name: String): Boolean = deviceType.flag(params, name)
  /** A number parameter, else its type's default. */
  def int(name: String): Int = deviceType.int(params, name)
  /** A number parameter, else its type's default; None if it has neither. */
  def intOption(name: String): Option[Int] = deviceType.intOption(params, name)
  /** Its top-level ports, requested of its board device. */
  def ports(manufacturer: Manufacturer): Seq[PortRequest] = deviceType.ports(params, manufacturer)
}
