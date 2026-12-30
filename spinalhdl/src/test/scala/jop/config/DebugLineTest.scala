// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import jop.generate.{PinResolver, XdcGenerator}

/**
 * The debugger's own serial line (status item 242): `debug=<part>` names the
 * board's second serial channel, and `debug` alone shares the console's.
 */
class DebugLineTest extends AnyFunSuite {

  private def pins(preset: String, switches: String*): Map[String, String] =
    PinResolver.bindings(Presets(preset, switches: _*)).map(b => b.port -> b.ball).toMap

  /** Preset, the part, and the FPGA's own transmit and receive pins: what a
    * loopback on each board proved on 2026-12-30. */
  private val lines = Seq(
    ("xc7k325tDdr3", "PICO_UART0", "A20", "A18"),
    ("wukongDdr3", "PICO_UART0", "A5", "A4"),
    ("xc7a100tDbSerial", "RP2040", "P25", "R25"),
    ("colorlightDbI9PlusSdram", "STAMP_CDC1", "R14", "P14"))

  for ((preset, part, txd, rxd) <- lines) test(s"$preset debug=$part: the debugger is on $txd and $rxd, the console where it was") {
    val without = pins(preset)
    val own = pins(preset, s"debug=$part")
    assert(own.get("dbg_txd").contains(txd) && own.get("dbg_rxd").contains(rxd), own.filter(_._1.startsWith("dbg")))
    assert(own.removedAll(Seq("dbg_txd", "dbg_rxd")) == without, "nothing else moved")
    assert(own.values.toSet.size == own.size, "a pin is used twice")
    val xdc = XdcGenerator.generate(Presets(preset, s"debug=$part"))
    for ((port, ball) <- Seq("dbg_txd" -> txd, "dbg_rxd" -> rxd))
      assert(xdc.contains(s"set_property PACKAGE_PIN $ball [get_ports {$port}]"), port)
  }

  test("debug alone shares the console's line, on every board, with no pin more") {
    for ((preset, _, _, _) <- lines) assert(pins(preset, "debug") == pins(preset), preset)
    assert(Presets("wukongDdr3", "debug").systems.head.coreConfig.debug.contains(jop.debug.DebugConfig()))
    assert(Presets("wukongDdr3", "debug=4").systems.head.coreConfig.debug.contains(jop.debug.DebugConfig(breakpoints = 4)))
  }

  private def refused(preset: String, switches: String*): String =
    intercept[IllegalArgumentException](Presets(preset, switches: _*)).getMessage

  test("a line the board has not is refused, and so is the console's own") {
    assert(refused("wukongDdr3", "debug=NOSUCH").contains("PICO_UART0, PICO_UART1"), "it says which there are")
    assert(refused("wukongDdr3", "debug=CH340N").contains("console"))
    assert(refused("wukongDdr3", "uart=PICO_UART0", "debug=PICO_UART0").contains("console"), "the console, moved there")
    // The console's pins under another name: the adapter on J11 is where the Pico's first UART is.
    val onJ11 = UartPartOverride(Presets("wukongDdr3").copy(assembly = hw.SystemAssembly.named("wukong-xc7a100t-dual")), "J11_UART")
    assert(DebugOverride(onJ11, "PICO_UART1").debugLine.nonEmpty)
    assert(intercept[IllegalArgumentException](DebugOverride(onJ11, "PICO_UART0")).getMessage.contains("console"))
    assert(refused("ep4cgx150Serial", "debug=CP2102N").contains("console"))
    assert(refused("wukongDdr3", "debug=9").contains("breakpoints are 1 to 8"))
  }
}
