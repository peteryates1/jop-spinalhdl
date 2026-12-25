// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

/**
 * A device's parameters are typed (status item 220, step 3.1). Each device
 * type declares the parameters it takes, with a range and a default, and the
 * rules between them; a DeviceInstance that breaks one is refused when it is
 * made, by name.
 *
 * Until then they were an untyped map read at some 30 sites, each with its own
 * default: a misspelt name was silently ignored, and a GMII PHY with no width
 * got 8-bit ports and a 4-bit MAC.
 */
class DeviceParamTest extends AnyFunSuite {

  private def refused(dt: DeviceType, params: (String, Any)*): String =
    intercept[IllegalArgumentException](DeviceInstance(dt, params = params.toMap)).getMessage

  test("an unknown parameter is refused by name") {
    val m = refused(DeviceType.Ethernet, "gmii" -> true, "phyDataWidht" -> 8)
    assert(m.contains("phyDataWidht") && m.contains("ethernet"), m)
  }

  test("a value of the wrong type is refused") {
    val m = refused(DeviceType.Uart, "baudRate" -> "115200")
    assert(m.contains("baudRate"), m)
    assert(refused(DeviceType.SdSpi, "noCardDetect" -> 1).contains("noCardDetect"))
  }

  test("a value out of range is refused") {
    assert(refused(DeviceType.Ethernet, "phyAddr" -> 32).contains("phyAddr"))
    assert(refused(DeviceType.Ethernet, "rgmii" -> true, "gigabit" -> true, "rxDelayTaps" -> 32)
      .contains("rxDelayTaps"))
    assert(refused(DeviceType.Ethernet, "rxBufferBytes" -> 3000).contains("rxBufferBytes"))
    // The SD-native divider is a 10-bit register; SPI's and the flash's 16.
    assert(refused(DeviceType.SdNative, "clkDivInit" -> 1024).contains("clkDivInit"))
    DeviceInstance(DeviceType.SdSpi, params = Map("clkDivInit" -> 1024))
    assert(refused(DeviceType.VgaDma, "fifoDepth" -> 500).contains("fifoDepth"))
  }

  test("a retired parameter is refused with its reason") {
    for (flag <- Seq("rxClkNotClockCapable", "txClkNotClockCapable")) {
      val m = refused(DeviceType.Ethernet, "gmii" -> true, flag -> true)
      assert(m.contains(flag) && m.contains("item 208"), m)
    }
  }

  test("an Ethernet PHY has one interface: GMII, RGMII or MII") {
    assert(refused(DeviceType.Ethernet, "gmii" -> true, "rgmii" -> true).contains("gmii"))
  }

  test("a parameter the Ethernet's mode would ignore is refused") {
    // gigabit is RGMII's: GMII is gigabit already, MII never is.
    assert(refused(DeviceType.Ethernet, "gigabit" -> true).contains("gigabit"))
    assert(refused(DeviceType.Ethernet, "gmii" -> true, "gigabit" -> true).contains("gigabit"))
    // Only RGMII at 1000 Mb/s has IDELAYs.
    assert(refused(DeviceType.Ethernet, "rgmii" -> true, "rxDelayTaps" -> 9).contains("rxDelayTaps"))
    assert(refused(DeviceType.Ethernet, "gmii" -> true, "rxDelayTaps" -> 9).contains("rxDelayTaps"))
    // RGMII has neither error pins nor a choice of width.
    assert(refused(DeviceType.Ethernet, "rgmii" -> true, "noErPins" -> true).contains("noErPins"))
    assert(refused(DeviceType.Ethernet, "rgmii" -> true, "phyDataWidth" -> 4).contains("phyDataWidth"))
  }

  test("an Ethernet PHY's width is its mode's: 8 with GMII, 4 with MII") {
    assert(refused(DeviceType.Ethernet, "gmii" -> true, "phyDataWidth" -> 4).contains("phyDataWidth"))
    assert(refused(DeviceType.Ethernet, "phyDataWidth" -> 8).contains("phyDataWidth"))
    DeviceInstance(DeviceType.Ethernet, params = Map("gmii" -> true, "phyDataWidth" -> 8))
    DeviceInstance(DeviceType.Ethernet, params = Map("phyDataWidth" -> 4))
  }

  test("GMII with no width given: the ports and the MAC agree at 8") {
    val p = Map[String, Any]("gmii" -> true)
    val txd = JopPorts.ethernet(p).find(_.port == "e_txd").get
    assert(txd.signals.size == 8)
    assert(DeviceType.Ethernet.macWidth(p) == 8)
    assert(DeviceType.Ethernet.macWidth(Map.empty) == 4)
  }

  test("the MAC's UDP echo needs a byte-wide MAC, and not its RX capture") {
    assert(refused(DeviceType.Ethernet, "udpEcho" -> true).contains("udpEcho"))
    assert(refused(DeviceType.Ethernet, "gmii" -> true, "udpEcho" -> true, "rxCapture" -> true)
      .contains("udpEcho"))
    DeviceInstance(DeviceType.Ethernet, params = Map("gmii" -> true, "udpEcho" -> true))
    DeviceInstance(DeviceType.Ethernet, params = Map("rgmii" -> true, "gigabit" -> true, "udpEcho" -> true))
  }

  test("every built-in parameter a preset sets is accepted") {
    DeviceInstance(DeviceType.Uart, params = Map("baudRate" -> 2000000, "txOnly" -> true))
    DeviceInstance(DeviceType.Ethernet, params = Map("rgmii" -> true, "gigabit" -> true, "rxDelayTaps" -> 9,
      "phyAddr" -> 1, "noPhyReset" -> true, "udpEcho" -> true))
    DeviceInstance(DeviceType.Ethernet, params = Map("gmii" -> true, "phyDataWidth" -> 8, "noErPins" -> true,
      "rxCapture" -> true, "rxBufferBytes" -> 2048, "mdioClkDivider" -> 40))
    DeviceInstance(DeviceType.SdNative, params = Map("noCardDetect" -> true, "clkDivInit" -> 99))
    DeviceInstance(DeviceType.VgaDma, params = Map("fifoDepth" -> 512))
    DeviceInstance(DeviceType.CfgFlash, params = Map("clkDivInit" -> 3))
  }
}
