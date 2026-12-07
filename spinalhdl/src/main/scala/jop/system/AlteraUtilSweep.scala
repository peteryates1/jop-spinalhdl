// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import jop.config._
import hw._

/**
 * Generate Verilog for multiple EP4CGX150 SDR SDRAM configs to measure per-feature LUT cost.
 * All variants use the same entity name (JopTop) — copy/rename between runs.
 *
 * Usage: sbt "runMain jop.system.AlteraUtilSweep <label>"
 *   Labels: baseline, no_icu, no_acache, icu_full, icu_dsp, fcu, lcu, dcu, all_cu,
 *           eth, sd_native, sd_spi, vga_text, vga_dma, eth_sd_native, eth_sd_spi, full,
 *           ocache_32, ocache_64, ocache_16f, acache_32, acache_8e, mcache_32b
 */
object AlteraUtilSweep extends App {

  // Base: EP4CGX150 + SDR SDRAM + UART only (idiv/irem HW = default ICU)
  val base = JopConfig(
    assembly = SystemAssembly.qmtechWithDb,
    systems = Seq(JopSystem(
      name = "main",
      memory = "sdr",
      bootMode = BootMode.Serial,
      clkFreq = 80 MHz,
      plls = Seq(JopConfig.ep4cgx150Pll(80, sdram = true)),
      devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"))))))

  val baseCc = base.system.coreConfig

  def withCc(cc: JopCoreConfig): JopConfig =
    base.copy(systems = Seq(base.system.copy(coreConfig = cc)))

  def withCcAndBc(bc: Map[String, String], extra: JopCoreConfig => JopCoreConfig = identity): JopConfig =
    withCc(extra(baseCc.copy(bytecodes = baseCc.bytecodes ++ bc)))

  // A design's PLLs have the outputs its devices use (status item 173): a VGA
  // variant's has the 25 MHz pixel clock, a GMII one the 125 MHz PLL.
  private def pllFor(devs: Map[String, DeviceInstance]) =
    Seq(JopConfig.ep4cgx150Pll(80, sdram = true,
      vga = devs.values.exists(d => d.deviceType == DeviceType.VgaText || d.deviceType == DeviceType.VgaDma))) ++
    (if (devs.values.exists(d => d.deviceType == DeviceType.Ethernet && d.params.get("gmii").contains(true)))
       Seq(JopConfig.gmii125Pll("CLK50M")) else Nil)

  def withDevices(devs: Map[String, DeviceInstance]): JopConfig =
    base.copy(systems = Seq(base.system.copy(devices = devs, plls = pllFor(devs))))

  def withCcAndDevices(cc: JopCoreConfig, devs: Map[String, DeviceInstance]): JopConfig =
    base.copy(systems = Seq(base.system.copy(coreConfig = cc, devices = devs, plls = pllFor(devs))))

  // Common device instances for QMTECH daughter board
  private val uartDev = "uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"))
  private val ethDev = "eth" -> DeviceInstance(DeviceType.Ethernet,
    params = Map("gmii" -> true, "phyDataWidth" -> 8),
    devicePart = Some("RTL8211EG"))
  private val sdNativeDev = "sdNative" -> DeviceInstance(DeviceType.SdNative,
    devicePart = Some("SD_CARD"))
  private val sdSpiDev = "sdSpi" -> DeviceInstance(DeviceType.SdSpi,
    devicePart = Some("SD_CARD"))
  private val vgaTextDev = "vga" -> DeviceInstance(DeviceType.VgaText, devicePart = Some("VGA"))
  private val vgaDmaDev = "vga" -> DeviceInstance(DeviceType.VgaDma, devicePart = Some("VGA"))

  val allCuCc = baseCc.copy(useDspMul = true, bytecodes = Map("*" -> "hw"))

  val configs: Map[String, JopConfig] = Map(
    "baseline" -> base,

    "no_icu" -> withCcAndBc(Map("idiv" -> "mc", "irem" -> "mc")),

    "no_acache" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(useAcache = false))),

    "icu_full" -> withCcAndBc(Map("imul" -> "hw")),

    "icu_dsp" -> withCcAndBc(Map("imul" -> "hw"), _.copy(useDspMul = true)),

    "fcu" -> withCcAndBc(Map("float" -> "hw")),

    "lcu" -> withCcAndBc(Map("long" -> "hw")),

    "dcu" -> withCcAndBc(Map("double" -> "hw")),

    "all_cu" -> withCc(allCuCc),

    "eth" -> withDevices(Map(uartDev, ethDev)),

    "sd_native" -> withDevices(Map(uartDev, sdNativeDev)),

    "sd_spi" -> withDevices(Map(uartDev, sdSpiDev)),

    "vga_text" -> withDevices(Map(uartDev, vgaTextDev)),

    "vga_dma" -> withDevices(Map(uartDev, vgaDmaDev)),

    "eth_sd_native" -> withDevices(Map(uartDev, ethDev, sdNativeDev)),

    "eth_sd_spi" -> withDevices(Map(uartDev, ethDev, sdSpiDev)),

    "full" -> withCcAndDevices(allCuCc,
      Map(uartDev, ethDev, sdNativeDev, vgaTextDev)),

    // --- Cache size sweep variants ---
    "ocache_32" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(ocacheWayBits = 5))),

    "ocache_64" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(ocacheWayBits = 6))),

    "ocache_16f" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(ocacheIndexBits = 4))),

    "acache_32" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(acacheWayBits = 5))),

    "acache_8e" -> withCc(baseCc.copy(
      memConfig = baseCc.memConfig.copy(acacheFieldBits = 3))),

    "mcache_32b" -> withCc(baseCc.copy(blockBits = 5))
  )

  val label = args.headOption.getOrElse {
    println("Available labels: " + configs.keys.toSeq.sorted.mkString(", "))
    sys.exit(1)
    ""
  }

  val config = configs.getOrElse(label, {
    println(s"Unknown label: $label")
    println("Available: " + configs.keys.toSeq.sorted.mkString(", "))
    sys.exit(1)
    null
  })

  println(s"=== Generating: $label ===")
  // ONE DIRECTORY PER LABEL -- see the note in UtilSweep. Without a preset name
  // every variant shares an output directory.
  JopTopVerilog.generate(config, presetName = s"utilsweep-$label")
  println(s"=== Done: $label -> ${config.entityName} ===")
}
