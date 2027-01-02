// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config.{BoardLights, DeviceRegistry, DeviceType, JopConfig, RegIfDeviceType, SwitchSettings}

/**
 * What a platform's library leaves out: the classes for devices that its design does not
 * have (status item 245). So an editor marks a program that uses one, and it is not found
 * out on the board, where the device does not answer.
 */
object PlatformLibrary {
  /** Left out if the design has none of these: classes, or packages, which end with a point. */
  private case class For(devices: Seq[DeviceType], classes: String*)

  private val drivers = Seq(
    For(Seq(DeviceType.Ethernet), "com.jopdesign.hw.EthMac", "com.jopdesign.hw.Mdio", "com.jopdesign.net.", "java.net."),
    For(Seq(DeviceType.SdNative), "com.jopdesign.hw.SdNative", "com.jopdesign.fat32.SdNativeBlockDevice"),
    For(Seq(DeviceType.SdSpi), "com.jopdesign.hw.SdSpi", "com.jopdesign.fat32.SdSpiBlockDevice"),
    For(Seq(DeviceType.SdNative, DeviceType.SdSpi), "com.jopdesign.fat32."),
    For(Seq(DeviceType.VgaDma), "com.jopdesign.hw.VgaDma"),
    For(Seq(DeviceType.VgaText), "com.jopdesign.hw.VgaText"),
    For(Seq(DeviceType.Xadc), "com.jopdesign.hw.Sensors"))

  /** Each with the device it is for, as the settings name that. */
  def absent(config: JopConfig): Seq[(String, String)] = {
    val there = config.systems.flatMap(_.effectiveDevices.values).map(_.deviceType).toSet
    val made = ConstGenerator.drivers(config).map(_.map.device).toSet
    val generated = DeviceRegistry.builtin.types.collect { case t: RegIfDeviceType if made(t.device) => For(Seq(t), s"com.jopdesign.hw.${t.device}") }
    (for (d <- drivers ++ generated if !d.devices.exists(there); c <- d.classes) yield c -> SwitchSettings.label(d.devices.head)) ++
      (if (BoardLights.ofPrograms(config) == 0) Seq("com.jopdesign.hw.Led" -> "light that a program can switch") else Nil)
  }

  /** absent.tsv: for java/platform.mk, which leaves them out, and for jop, which says why. */
  def tsv(config: JopConfig): String = absent(config).map { case (c, d) => s"$c\t$d\n" }.mkString
}
