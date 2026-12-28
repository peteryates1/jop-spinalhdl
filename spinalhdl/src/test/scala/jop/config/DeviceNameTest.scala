// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import jop.system.JopCoreWithBram

/**
 * A DEVICE IS FOUND BY ITS TYPE, NEVER BY THE NAME A PRESET GAVE IT -- status
 * item 106, the family of the "eth"/"ethernet" bug (item 66) and of item 121's
 * Const.java lookup.
 *
 * The map's keys are names the preset chooses. Code that matched a literal
 * name ("uart", "vgaText") did nothing, silently, when the preset chose
 * another: no UART pins, a UART dropped from the map, a VGA driver not removed.
 */
class DeviceNameTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")

  test("no device lookup in the RTL or the generators uses a literal name") {
    val files = Seq("jop/system/JopCore.scala", "jop/system/JopCoreWithSdram.scala", "jop/system/JopCluster.scala",
      "jop/system/JopTop.scala", "jop/io/DeviceTopWiring.scala", "jop/system/JopTopVerilog.scala", "jop/generate/HwVerifyDescriptor.scala",
      "jop/config/JopConfig.scala").map("spinalhdl/src/main/scala/" + _)
    val patterns = Seq(
      """devicePin\[[^\]]*\]\(\s*"""", // devicePin[Bool]("uart", ...)
      """devicePins\.contains\(\s*"""",
      """case \(k, _\) => k == """",
      """devices - """",
      """deviceType\.key == """")
    val hits = for (f <- files; (l, n) <- src(f).split("\n").zipWithIndex; p <- patterns
                    if p.r.findFirstIn(l).isDefined && !l.trim.startsWith("*") && !l.trim.startsWith("//"))
      yield s"$f:${n + 1}: ${l.trim}"
    assert(hits.isEmpty, s"device lookups by literal name:\n${hits.mkString("\n")}")
  }

  test("a core whose UART is named otherwise still drives its TX pin from the UART") {
    val cfg = JopCoreConfig(devices = Map("console" -> DeviceInstance(DeviceType.Uart)))
    val dir = Files.createTempDirectory("devname").toString
    SpinalConfig(targetDirectory = dir).generateVerilog(JopCoreWithBram(config = cfg))
    val v = src(s"$dir/JopCoreWithBram.v")
    assert(!v.matches("""(?s).*assign io_txd = 1'b1;.*"""),
      "io_txd is tied idle: the UART named 'console' was not found")
  }

  test("dropping all but the UART keeps a UART whatever it is named") {
    val sys = Presets("wukongFull").system
    val renamed = sys.copy(devices = sys.devices.map { case (k, d) =>
      (if (d.deviceType == DeviceType.Uart) "console" else k) -> d })
    val kept = JopConfig.uartOnly(renamed)
    assert(kept.values.map(_.deviceType).toSeq == Seq(DeviceType.Uart), s"uartOnly kept $kept")
  }

  test("replacing a device by type works whatever the old one is named") {
    val sys = Presets("ep4cgx150DbFull").system
    val renamed = sys.copy(devices = sys.devices.map { case (k, d) =>
      (if (d.deviceType == DeviceType.VgaText) "vga" else k) -> d })
    val out = JopConfig.replaceDevice(renamed, DeviceType.VgaText,
      "vgaDma" -> DeviceInstance(DeviceType.VgaDma, devicePart = Some("VGA")))
    val vgas = out.values.map(_.deviceType).filter(t => t == DeviceType.VgaText || t == DeviceType.VgaDma)
    assert(vgas.toSeq == Seq(DeviceType.VgaDma), s"after replacing VgaText the VGA devices are $vgas")
    // and the preset built that way has exactly one VGA driver
    val dma = Presets("ep4cgx150DbVgaDma").system.devices.values.map(_.deviceType)
    assert(dma.count(_ == DeviceType.VgaText) == 0 && dma.count(_ == DeviceType.VgaDma) == 1, s"ep4cgx150DbVgaDma: $dma")
  }

  // VgaTopWiring looked for "vgaDma" and "vgaText" and returned for any other
  // name, so the VGA ports had no driver (status item 234).
  test("every device JopTop wires is wired whatever it is named") {
    for (p <- Seq("ep4cgx150DbFull", "ep4cgx150DbVgaDma")) {
      val c = Presets(p)
      val renamed = c.copy(systems = c.systems.map(s => s.copy(devices = s.devices.map { case (k, d) => (k + "X") -> d })))
      TopElaboration.elaborate(p, renamed, "devname")
    }
  }
}
