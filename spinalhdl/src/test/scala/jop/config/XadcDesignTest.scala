// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import java.nio.file.{Files, Path, Paths}
import scala.jdk.CollectionConverters._

import jop.generate.BuildLayout

/**
 * The FPGA's temperature and voltage sensor in a design (status item 238). A
 * 7-series chip has ONE, and a DDR3 design's memory controller follows the
 * temperature with its timing: so the design reads the sensor, and gives the
 * controller the temperature, whether or not JOP has the device.
 */
class XadcDesignTest extends AnyFunSuite {

  private def verilog(name: String, config: JopConfig): String = {
    val top = TopElaboration.elaborate(name, config, "XadcDesignTest")
    new String(Files.readAllBytes(Paths.get(BuildLayout.default.standaloneDir(s"XadcDesignTest-$name"),
      s"${top.definitionName}.v")))
  }
  private def count(v: String, what: String): Int = what.r.findAllMatchIn(v).size
  /** Instances: two sensors would share one module, with the primitive in it. */
  private val sensor = """(?m)^\s*XadcSensor\s+\w+\s*\("""

  for ((name, preset, switches, devices) <- Seq(
      ("k325", "xc7k325tDdr3", Nil, 1),
      ("dbSerial", "xc7a100tDbSerial", Nil, 0),
      ("dbSwitch", "xc7a100tDbSerial", Seq("xadc"), 1),
      ("two-systems", "wukongDualIndependent", Nil, 0)))
    test(s"$name: a DDR3 design has one sensor, and its memory controller the temperature") {
      val config = Presets(preset, switches: _*)
      assert(config.systems.map(_.effectiveDevices.values.count(_.deviceType.key == "xadc")).sum == devices)
      val v = verilog(name, config)
      assert(count(v, sensor) == 1)
      val given = """\.device_temp_i\s*\(([^)]*)\)""".r.findAllMatchIn(v).map(_.group(1).trim).toSeq
      assert(given.size == 1 && given.head.startsWith("sensor"), s"the memory controller's temperature is $given")
      // Nothing resets it: the controller runs on while JOP is in reset, and would
      // shift its timing for the 0 a reset left.
      val inputs = """(?s)module XadcSensor \((.*?)\);""".r.findFirstMatchIn(v).get.group(1)
        .linesIterator.map(_.trim).filter(_.startsWith("input")).toSeq
      assert(inputs.size == 1 && inputs.head.endsWith("ui_clk"), s"the sensor's inputs are $inputs")
    }

  test("a design with no DDR3 has the sensor only with the device") {
    assert(count(verilog("sdr", Presets("wukongSdram")), sensor) == 0)
    assert(count(verilog("sdrSwitch", Presets("wukongSdram", "xadc")), sensor) == 1)
  }

  test("an FPGA without the sensor is refused, by name") {
    for (p <- Seq("ep4cgx150Serial", "colorlightI5Sdram")) {
      val m = intercept[IllegalArgumentException](Presets(p, "xadc")).getMessage
      assert(m.contains("xadc") && m.contains("7-series"), m)
    }
  }

  test("a second one is refused: the chip has one sensor") {
    val c = Presets("xc7k325tDdr3")
    val d = c.system.devices("xadc")
    intercept[IllegalArgumentException](
      c.copy(systems = c.systems.map(s => s.copy(devices = s.devices + ("another" -> d)))))
  }

  /** Vivado makes the controller from the board's mig.prj. With XADC_En on, it
    * takes the sensor for itself and has no device_temp_i. */
  test("no board's memory controller takes the sensor for itself") {
    val repo = Paths.get(".").toAbsolutePath.normalize
    val prjs: Seq[Path] = Files.list(repo.resolve("fpga")).iterator.asScala
      .map(_.resolve("vivado/ip/mig.prj")).filter(Files.exists(_)).toSeq.sortBy(_.toString)
    assert(prjs.size >= 4, prjs)
    for (p <- prjs) {
      val text = new String(Files.readAllBytes(p))
      val left = text.contains("<XADC_En>Disabled</XADC_En>")
      assert(left, p)
    }
  }
}
