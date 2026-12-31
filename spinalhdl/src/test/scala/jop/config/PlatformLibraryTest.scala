// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Path, Paths}

import org.scalatest.funsuite.AnyFunSuite
import scala.jdk.CollectionConverters._

import jop.generate.PlatformLibrary

/** A platform's library has the drivers of its design's devices, and no others (status item 245). */
class PlatformLibraryTest extends AnyFunSuite {
  private def absent(c: JopConfig) = PlatformLibrary.absent(c).map(_._1)
  private def has(c: JopConfig, t: DeviceType) = c.systems.exists(_.effectiveDevices.values.exists(_.deviceType == t))

  test("on every preset a driver is there if its device is") {
    val of = Seq(DeviceType.Ethernet -> "EthMac", DeviceType.Ethernet -> "Mdio", DeviceType.SdNative -> "SdNative", DeviceType.SdSpi -> "SdSpi",
      DeviceType.VgaDma -> "VgaDma", DeviceType.VgaText -> "VgaText", DeviceType.Gpio -> "Gpio", DeviceType.Xadc -> "Xadc", DeviceType.Xadc -> "Sensors")
    // No preset has a card by SPI.
    val plain = Presets("xc7k325tDdr3")
    val spi = plain.copy(systems = Seq(plain.systems.head.copy(devices = plain.systems.head.devices + ("sdSpi" -> DeviceInstance(DeviceType.SdSpi)))))
    val all = AllConfigs.presets.toSeq :+ ("with sdspi" -> spi)
    for ((name, c) <- all; (t, driver) <- of)
      assert(absent(c).contains(s"com.jopdesign.hw.$driver") != has(c, t), s"$name: $driver")
    // Or that says nothing.
    for ((t, _) <- of) assert(all.exists(p => has(p._2, t)) && all.exists(p => !has(p._2, t)), t)
  }

  test("the network's package goes with the network, the file system with the last SD card") {
    for ((name, c) <- AllConfigs.presets) {
      assert(absent(c).contains("java.net.") != has(c, DeviceType.Ethernet), name)
      assert(absent(c).contains("com.jopdesign.fat32.") != (has(c, DeviceType.SdNative) || has(c, DeviceType.SdSpi)), name)
    }
  }

  /** A driver that is new has to be put somewhere: with its device, or with what every design has. */
  test("every driver in the sources is for a device, or for what all have") {
    val always = Set("HardwareObject", "SerialPort", "SysDevice", "Timer")
    val none = AllConfigs.presets.map(p => absent(p._2)).reduce(_ ++ _).toSet
    val dir: Path = Seq("java", "../java").map(Paths.get(_)).find(Files.isDirectory(_)).get.resolve("runtime/src/jop/com/jopdesign/hw")
    val all = Files.list(dir).iterator.asScala.map(_.getFileName.toString.stripSuffix(".java")).toSeq
    assert(all.size > 8)
    for (d <- all) assert(always(d) != none(s"com.jopdesign.hw.$d"), d)
  }

  /** By the presets as they are wired: the i5's one light is the design's own. */
  test("Led is there where a program has a light") {
    def leds(name: String) = BoardLights.ofPrograms(Presets(name))
    assert(leds("xc7k325tDdr3") == 1 && leds("xc7k325tSmp") == 2 && leds("colorlightI5Sdram") == 0)
    for ((name, c) <- AllConfigs.presets) assert(absent(c).contains("com.jopdesign.hw.Led") == (BoardLights.ofPrograms(c) == 0), name)
  }

  test("what is left out is named by its device") {
    val c = Presets("xc7k325tDdr3")
    assert(PlatformLibrary.tsv(c).contains("com.jopdesign.hw.EthMac\tEthernet\n"))
  }
}
