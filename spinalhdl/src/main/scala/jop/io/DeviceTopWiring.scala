// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.io.TriState
import spinal.lib.com.eth._
import jop.config._
import hw._
import jop.system.{JopCluster, ResetGenerator}
import jop.system.pll.PllResult

/**
 * Context for top-level device wiring.
 *
 * Provides FPGA-level resources needed by device wiring objects.
 * Populated by JopTop and passed to each DeviceTopWiring phase.
 */
case class TopWiringContext(
  config: JopConfig,
  simulation: Boolean,
  systemReset: Bool = null,
  pllResult: PllResult = null,
  /** The sensor's readings, in a design whose DDR3 controller has made it read already. */
  sensor: Option[hw.periph.XadcReadings] = None
) {
  val manufacturer: Manufacturer = config.fpgaFamily.manufacturer
  val isAltera: Boolean = manufacturer == Manufacturer.Altera
  val isXilinx: Boolean = manufacturer == Manufacturer.Xilinx
}

/**
 * Clock domains created by a device at the top level.
 *
 * Only Ethernet and VGA need external clock domains. Most devices
 * return the default (all None). Merged by JopTop and passed to
 * JopCluster and wireDevice.
 */
case class DeviceClockDomains(
  ethTxCd: Option[ClockDomain] = None,
  ethRxCd: Option[ClockDomain] = None,
  vgaCd: Option[ClockDomain] = None
) {
  /** Each domain this has, else `that`'s: how JopTop merges the devices'.
    * JopTop once merged them field by field and left out one added later,
    * the domain of a BUFIO meant for Rgmii1000's IDDRs, so the BUFIO drove
    * nothing (2026-11-10; the IDDRs run on the BUFR now, and that field is
    * gone). DeviceClockDomainsTest covers every field. */
  def orElse(that: DeviceClockDomains): DeviceClockDomains = DeviceClockDomains(
    ethTxCd = ethTxCd.orElse(that.ethTxCd),
    ethRxCd = ethRxCd.orElse(that.ethRxCd),
    vgaCd = vgaCd.orElse(that.vgaCd))
}

/**
 * Encapsulates top-level wiring for one device type.
 *
 * Each device type that needs non-trivial wiring at the FPGA top level names
 * its wiring (`DeviceType.topWiring`; status item 220, step 3.1). The UART
 * has none: JopTop wires it itself (its hang detector and clock crossing).
 *
 * Two phases:
 *   1. createClockDomains — called after PLL, before mainArea
 *   2. wireDevice — called inside mainArea, wires cluster.devicePins to io pins
 */
trait DeviceTopWiring {
  // The device's top-level ports are its requests (DeviceType.ports; status
  // item 216, step 3): JopTop makes them and the constraints bind them. Until
  // then this trait listed them here, in `topPins`, a second table. One
  // wiring may serve several types: VgaTopWiring is both VGAs'.

  /** Whether a device with parameters `p` has top-level ports. Not one wired to something
    * inside the FPGA, as the chip's sensor is. */
  def hasPorts(p: Map[String, Any]): Boolean = true

  /**
   * Create clock domains needed before mainArea.
   * Default: none. Override for Ethernet/VGA.
   */
  def createClockDomains(
    ctx: TopWiringContext,
    ioPins: Map[String, Data]
  ): DeviceClockDomains = DeviceClockDomains()

  /**
   * Wire cluster device pins to top-level io pins.
   * Called inside mainArea ClockingArea.
   *
   * @param instanceName  Device instance name (map key, e.g. "eth", "sdNative")
   * @param cluster       JopCluster with devicePins
   * @param ioPins        Top-level io pin signals (name -> Data)
   * @param clockDomains  Clock domains from phase 1
   * @param ctx           Wiring context
   */
  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit
}

// ========================================================================
// Concrete wiring objects
// ========================================================================

object EthernetTopWiring extends DeviceTopWiring {

  // Its ports are requested, not listed here: JopPorts.ethernet names them,
  // JopTop makes them and PinResolver binds them (status item 216, step 3).

  override def createClockDomains(
    ctx: TopWiringContext,
    ioPins: Map[String, Data]
  ): DeviceClockDomains = {
    // A simulation drives the PHY's two clocks and their resets itself, as it does the
    // display's clock, or holds them in reset.
    if (ctx.simulation) {
      def external(name: String) = Some(ClockDomain.external(name))
      return DeviceClockDomains(ethTxCd = external("ethTxCd"), ethRxCd = external("ethRxCd"))
    }

    val sys = ctx.config.system

    // TX clock source. RGMII: the PLL's Ethernet output -- at 100 Mb/s at
    // Rgmii100.TxClockMhz, which Rgmii100.txDomain below slows to the nibble
    // rate; at 1000 at Rgmii1000.TxClockMhz, a byte every cycle.
    val ethTxClk =
      if (sys.ethRgmii) {
        require(ctx.pllResult != null && ctx.pllResult.ethClk.isDefined,
          "RGMII needs an Ethernet clock from the board's PLL (PllResult.ethClk)")
        ctx.pllResult.ethClk.get
      }
      // GMII: the 125 MHz PLL output -- the design's own PLL on Altera (status
      // item 173), the board's clock wizard's on Xilinx.
      else if (sys.ethGmii && ctx.pllResult != null && ctx.pllResult.ethClk.isDefined) ctx.pllResult.ethClk.get
      else ioPins.get("e_txc").map(_.asInstanceOf[Bool]).orNull

    val ethTxCd = {
      val txBootCd = ClockDomain(ethTxClk, config = ClockDomainConfig(resetKind = BOOT))
      val txReset = ResetCtrl.asyncAssertSyncDeassert(
        input = ctx.systemReset,
        clockDomain = txBootCd,
        inputPolarity = HIGH,
        outputPolarity = HIGH
      )
      val raw = ClockDomain(
        clock = ethTxClk,
        reset = txReset,
        config = ClockDomainConfig(resetKind = ASYNC, resetActiveLevel = HIGH)
      )
      if (sys.ethRgmii && !sys.ethRgmii1000) Rgmii100.txDomain(raw) else raw
    }

    // RGMII at 1000 Mb/s: RXC's pin drives a BUFR, the clock of the IDDRs and
    // of the receive logic (jop.io.Rgmii1000 says why). Elsewhere the pin is
    // the clock, and Vivado puts it on a BUFG.
    val rxPin = ioPins("e_rxc").asInstanceOf[Bool]
    val ethRxClk =
      if (sys.ethRgmii1000) {
        val bufr = new XilinxBufr
        bufr.io.I := rxPin
        bufr.io.CE := True
        bufr.io.CLR := False
        bufr.io.O
      } else rxPin
    val ethRxCd = {
      val rxBootCd = ClockDomain(ethRxClk, config = ClockDomainConfig(resetKind = BOOT))
      val rxReset = ResetCtrl.asyncAssertSyncDeassert(
        input = ctx.systemReset,
        clockDomain = rxBootCd,
        inputPolarity = HIGH,
        outputPolarity = HIGH
      )
      ClockDomain(
        clock = ethRxClk,
        reset = rxReset,
        config = ClockDomainConfig(resetKind = ASYNC, resetActiveLevel = HIGH)
      )
    }

    DeviceClockDomains(ethTxCd = Some(ethTxCd), ethRxCd = Some(ethRxCd))
  }

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    if (!cluster.devicePins.contains(instanceName)) return

    val sys = ctx.config.system
    val dataWidth = sys.phyDataWidth

    // MDIO
    ioPins("e_mdc").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "mdc")
    val mdio = ioPins("e_mdio").asInstanceOf[TriState[Bool]]
    mdio.write := cluster.devicePin[Bool](instanceName, "mdioOut")
    mdio.writeEnable := cluster.devicePin[Bool](instanceName, "mdioOe")
    cluster.devicePin[Bool](instanceName, "mdioIn") := mdio.read

    // PHY hardware reset, unless the design leaves it alone (noPhyReset)
    if (ioPins.contains("e_resetn")) {
      val phyRstCnt = Reg(UInt(20 bits)) init(0)
      val phyRstDone = phyRstCnt.andR
      when(!phyRstDone) { phyRstCnt := phyRstCnt + 1 }
      ioPins("e_resetn").asInstanceOf[Bool] := phyRstDone && cluster.devicePin[Bool](instanceName, "phyReset")
    }

    // PHY interface
    val ethPhyIo = cluster.devicePins(instanceName).elements.find(_._1 == "phy").get._2.asInstanceOf[PhyIo]

    // RGMII at 1000 Mb/s: the whole pin side is Rgmii1000, and its RX delays
    // need an IDELAYCTRL on the PLL's 200 MHz.
    if (sys.ethRgmii1000) {
      val taps = sys.effectiveDevices.get(instanceName).map(_.int("rxDelayTaps")).getOrElse(0)
      val rgmii = Rgmii1000(clockDomains.ethTxCd.get, clockDomains.ethRxCd.get, taps)
      rgmii.io.phy.tx << ethPhyIo.tx
      ethPhyIo.rx << rgmii.io.phy.rx
      ethPhyIo.colision := rgmii.io.phy.colision
      ethPhyIo.busy := rgmii.io.phy.busy
      ioPins("e_txc").asInstanceOf[Bool] := rgmii.io.txc
      ioPins("e_txd").asInstanceOf[Bits] := rgmii.io.txd
      ioPins("e_txctl").asInstanceOf[Bool] := rgmii.io.txCtl
      rgmii.io.rxd := ioPins("e_rxd").asInstanceOf[Bits]
      rgmii.io.rxCtl := ioPins("e_rxctl").asInstanceOf[Bool]

      // IDELAYCTRL must be reset once its reference is stable (UG471): held
      // 32 reference cycles, 160 ns, past the PLL's lock, against a 52 ns
      // minimum pulse.
      val refClk = ctx.pllResult.idelayRefClk.getOrElse(throw new IllegalArgumentException(
        "RGMII at 1000 Mb/s delays its RX pins, and IDELAYCTRL needs the PLL's 200 MHz " +
          "reference (PllRole.IdelayRef): the design's PLL makes none"))
      val refCd = ClockDomain(refClk, reset = !ctx.pllResult.locked,
        config = ClockDomainConfig(resetKind = ASYNC, resetActiveLevel = HIGH))
      val idelayCtrlReset = new ClockingArea(refCd) {
        val count = Reg(UInt(5 bits)) init(0)
        val done = count.andR
        when(!done) { count := count + 1 }
      }
      val idelayCtrl = new XilinxIdelayctrl
      idelayCtrl.io.REFCLK := refClk
      idelayCtrl.io.RST := !idelayCtrlReset.done
      return
    }

    // RGMII: the whole pin side is Rgmii100 (TX inter-frame gap, TXC, the RX
    // framing), clocked by the domains createClockDomains made.
    if (sys.ethRgmii) {
      val rgmii = Rgmii100(clockDomains.ethTxCd.get, clockDomains.ethRxCd.get,
        ctx.config.fpgaFamily.manufacturer)
      rgmii.io.phy.tx << ethPhyIo.tx
      ethPhyIo.rx << rgmii.io.phy.rx
      ethPhyIo.colision := rgmii.io.phy.colision
      ethPhyIo.busy := rgmii.io.phy.busy
      ioPins("e_txc").asInstanceOf[Bool] := rgmii.io.txc
      ioPins("e_txd").asInstanceOf[Bits] := rgmii.io.txd
      ioPins("e_txctl").asInstanceOf[Bool] := rgmii.io.txCtl
      rgmii.io.rxd := ioPins("e_rxd").asInstanceOf[Bits]
      rgmii.io.rxCtl := ioPins("e_rxctl").asInstanceOf[Bool]
      return
    }

    ethPhyIo.colision := False
    ethPhyIo.busy := False

    // GTX clock -- GMII only; an MII design has no e_gtxc port (JopPorts.ethernet)
    if (sys.ethGmii) {
      val ethTxClk =
        if (ctx.pllResult != null && ctx.pllResult.ethClk.isDefined) ctx.pllResult.ethClk.get
        else null
      ioPins("e_gtxc").asInstanceOf[Bool] := ethTxClk
    }

    // TX adapter
    val ethTxCd = clockDomains.ethTxCd.get
    val txArea = new ClockingArea(ethTxCd) {
      val interframe = MacTxInterFrame(dataWidth)
      interframe.io.input << ethPhyIo.tx
      ioPins("e_txen").asInstanceOf[Bool] := RegNext(interframe.io.output.valid) init(False)
      ioPins("e_txd").asInstanceOf[Bits]  := RegNext(interframe.io.output.fragment.data) init(0)
      ioPins.get("e_txer").foreach(_.asInstanceOf[Bool] := False)
    }

    // RX adapter
    val ethRxCd = clockDomains.ethRxCd.get
    val rxArea = new ClockingArea(ethRxCd) {
      val unbuffered = Flow(PhyRx(dataWidth))
      unbuffered.valid := ioPins("e_rxdv").asInstanceOf[Bool]
      unbuffered.data  := ioPins("e_rxd").asInstanceOf[Bits]
      // No RX_ER on the board (noErPins): the PHY's errors still corrupt the
      // frame, and the CRC check catches them there.
      unbuffered.error := ioPins.get("e_rxer").map(_.asInstanceOf[Bool]).getOrElse(False)

      // EVERY PIN FEEDS ONE REGISTER. `captured` is the pins' only load, so it
      // can sit in the I/O element (QsfGenerator.ethRxCapture), and `last` comes
      // from it rather than from the raw RX_DV. Reading the pin here fanned it
      // out through the fabric to the preamble detector, the CRC checker and the
      // RX buffer's cleanup, each at its own delay: re-timed on the EP4CGX150
      // with RX_DV changing on the clock edge, those loads spanned -0.91 to
      // +0.90 ns of hold slack, so they could disagree about where a frame ends.
      // Hygiene, not a measured fix -- that board's 3-5 % CRC loss did not move
      // (status item 166). One more cycle at 125 MHz; GmiiRxCaptureTest.
      val captured = unbuffered.stage()
      val buffered = captured.stage()

      val rxFlow = Flow(Fragment(PhyRx(dataWidth)))
      rxFlow.valid          := buffered.valid
      rxFlow.fragment       := buffered.payload
      rxFlow.last           := !captured.valid && buffered.valid

      ethPhyIo.rx << rxFlow.toStream
    }
  }
}

object VgaTopWiring extends DeviceTopWiring {

  override def createClockDomains(
    ctx: TopWiringContext,
    ioPins: Map[String, Data]
  ): DeviceClockDomains = {
    val vgaCd = if (ctx.simulation) {
      ClockDomain.external("vgaCd", withReset = false,
        config = ClockDomainConfig(resetKind = BOOT))
    } else {
      val vgaBootCd = ClockDomain(ctx.pllResult.vgaClk.get, config = ClockDomainConfig(resetKind = BOOT))
      val vgaReset = ResetCtrl.asyncAssertSyncDeassert(
        input = ctx.systemReset,
        clockDomain = vgaBootCd,
        inputPolarity = HIGH,
        outputPolarity = HIGH
      )
      ClockDomain(
        clock = ctx.pllResult.vgaClk.get,
        reset = vgaReset,
        config = ClockDomainConfig(resetKind = ASYNC, resetActiveLevel = HIGH)
      )
    }
    DeviceClockDomains(vgaCd = Some(vgaCd))
  }

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    ioPins("vga_hs").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "vgaHsync")
    ioPins("vga_vs").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "vgaVsync")
    ioPins("vga_r").asInstanceOf[Bits]  := cluster.devicePin[Bits](instanceName, "vgaR")
    ioPins("vga_g").asInstanceOf[Bits]  := cluster.devicePin[Bits](instanceName, "vgaG")
    ioPins("vga_b").asInstanceOf[Bits]  := cluster.devicePin[Bits](instanceName, "vgaB")
  }
}

object SdNativeTopWiring extends DeviceTopWiring {

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    if (!cluster.devicePins.contains(instanceName)) return

    val sdPins = cluster.devicePins(instanceName)
    val sdCmd = sdPins.elements.find(_._1 == "sdCmd").get._2.asInstanceOf[Bundle]
    val sdDat = sdPins.elements.find(_._1 == "sdDat").get._2.asInstanceOf[Bundle]

    ioPins("sd_clk").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "sdClk")

    val ioCmd = ioPins("sd_cmd").asInstanceOf[TriState[Bool]]
    ioCmd.write       := sdCmd.elements.find(_._1 == "write").get._2.asInstanceOf[Bool]
    ioCmd.writeEnable := sdCmd.elements.find(_._1 == "writeEnable").get._2.asInstanceOf[Bool]
    sdCmd.elements.find(_._1 == "read").get._2.asInstanceOf[Bool] := ioCmd.read

    val sdDatWrite   = sdDat.elements.find(_._1 == "write").get._2.asInstanceOf[Bits]
    val sdDatWriteEn = sdDat.elements.find(_._1 == "writeEnable").get._2.asInstanceOf[Bits]
    val sdDatRead    = sdDat.elements.find(_._1 == "read").get._2.asInstanceOf[Bits]

    for (i <- 0 until 4) {
      val dat = ioPins(s"sd_dat_$i").asInstanceOf[TriState[Bool]]
      dat.write       := sdDatWrite(i)
      dat.writeEnable := sdDatWriteEn(i)
    }
    sdDatRead := ioPins("sd_dat_3").asInstanceOf[TriState[Bool]].read ##
                 ioPins("sd_dat_2").asInstanceOf[TriState[Bool]].read ##
                 ioPins("sd_dat_1").asInstanceOf[TriState[Bool]].read ##
                 ioPins("sd_dat_0").asInstanceOf[TriState[Bool]].read

    // CARD DETECT IS ACTIVE LOW: SdNative computes `!BufferCC(io.sdCd, True)`,
    // so driving False means "card present". A board with no detect line cannot
    // report absence, so present is the only useful assumption -- and it must be
    // DRIVEN, not left floating.
    cluster.devicePin[Bool](instanceName, "sdCd") :=
      ioPins.get("sd_cd").map(_.asInstanceOf[Bool]).getOrElse(False)
  }
}

object GpioTopWiring extends DeviceTopWiring {

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    if (!cluster.devicePins.contains(instanceName)) return

    val level = cluster.devicePin[Bits](instanceName, "pinsOut")
    val drive = cluster.devicePin[Bits](instanceName, "pinsOe")
    val pads = (0 until widthOf(level)).map(i => ioPins(s"gpio_$i").asInstanceOf[TriState[Bool]])
    for ((pad, i) <- pads.zipWithIndex) {
      pad.write       := level(i)
      pad.writeEnable := drive(i)
    }
    cluster.devicePin[Bits](instanceName, "pinsIn") := pads.map(_.read).asBits
  }
}

/** The lights on pins of their own. Those on `led` are wired with the design's, by BoardLights. */
object LedsTopWiring extends DeviceTopWiring {
  override def hasPorts(p: Map[String, Any]): Boolean = DeviceType.Leds.int(p, "ownPins") > 0

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = for (pins <- ioPins.get("leds").map(_.asInstanceOf[Bits])) {
    val own = cluster.devicePin[Bits](instanceName, "lights").takeHigh(widthOf(pins))
    // In a simulation a 1 is lit, whatever the board is.
    val litBy0 = ctx.config.assembly.otherLeds.take(widthOf(pins)).zipWithIndex.collect { case ((_, false), i) => BigInt(1) << i }.sum
    val inverted = if (ctx.simulation) BigInt(0) else litBy0
    pins := (if (inverted == 0) own else if (inverted.bitCount == widthOf(pins)) ~own else own ^ B(inverted, widthOf(pins) bits))
  }
}

object ButtonsTopWiring extends DeviceTopWiring {
  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    val pins = ioPins("buttons").asInstanceOf[Bits]
    // In a simulation a 1 is pressed, so that one which drives nothing presses nothing.
    cluster.devicePin[Bits](instanceName, "pressed") := (if (ctx.simulation) pins else ~pins)
  }
}

object XadcTopWiring extends DeviceTopWiring {
  override def hasPorts(p: Map[String, Any]): Boolean = false

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    val readings = cluster.devicePin[hw.periph.XadcReadings](instanceName, "readings")
    if (ctx.simulation) Xadc.nominal(readings)
    else readings := ctx.sensor.getOrElse(
      hw.periph.XadcSensor.on(ClockDomain.current.readClockWire, ctx.config.system.clkFreq.toLong))
  }
}

object SdSpiTopWiring extends DeviceTopWiring {

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    if (!cluster.devicePins.contains(instanceName)) return

    ioPins("sd_spi_clk").asInstanceOf[Bool]  := cluster.devicePin[Bool](instanceName, "sclk")
    ioPins("sd_spi_mosi").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "mosi")
    ioPins("sd_spi_cs").asInstanceOf[Bool]   := cluster.devicePin[Bool](instanceName, "cs")
    cluster.devicePin[Bool](instanceName, "miso") := ioPins("sd_spi_miso").asInstanceOf[Bool]
    // Active low, as SdNative above: absent detect line => drive present.
    cluster.devicePin[Bool](instanceName, "cd")   :=
      ioPins.get("sd_spi_cd").map(_.asInstanceOf[Bool]).getOrElse(False)
  }
}

object ConfigFlashTopWiring extends DeviceTopWiring {

  def wireDevice(
    instanceName: String,
    cluster: JopCluster,
    ioPins: Map[String, Data],
    clockDomains: DeviceClockDomains,
    ctx: TopWiringContext
  ): Unit = {
    if (!cluster.devicePins.contains(instanceName)) return

    if (ctx.isAltera) {
      ioPins("cf_dclk").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "dclk")
      ioPins("cf_ncs").asInstanceOf[Bool]  := cluster.devicePin[Bool](instanceName, "ncs")
      ioPins("cf_asdo").asInstanceOf[Bool] := cluster.devicePin[Bool](instanceName, "asdo")
      cluster.devicePin[Bool](instanceName, "data0") := ioPins("cf_data0").asInstanceOf[Bool]
      cluster.devicePin[Bool](instanceName, "flashReady") := True
    } else if (ctx.isXilinx) {
      cluster.devicePin[Bool](instanceName, "data0") := ioPins("cf_miso").asInstanceOf[Bool]
      cluster.devicePin[Bool](instanceName, "flashReady") := True
    }
  }
}
