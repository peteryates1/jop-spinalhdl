// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._

import jop.config._
import jop.io.VgaText
import jop.sim.SimDisplay
import jop.utils.{JopFileLoader, JopSimDefaults, SimApp}

/**
 * JOP's text display in simulation: `VgaTest` on the EP4CGX150's design with a display,
 * `ep4cgx150DbFull`, its memory in block RAM. A window shows the screen where there is a
 * desktop; and the text is read back off it, pixel by pixel, so the run has a verdict
 * without one (status item 235).
 *
 *   make -C java JOP_PRESET=ep4cgx150DbFull tools runtime
 *   make -C java/apps/Small APP_NAME=VgaTest JOP_PRESET=ep4cgx150DbFull
 *   sbt "Test / runMain jop.system.JopVgaBramSim"
 */
object JopVgaBramSim extends App {
  private val preset = "ep4cgx150DbFull"
  // The program is linked for the preset: its display is where the preset's is.
  private val image = SimApp.jop("Small", "VgaTest", preset)
  require(new java.io.File(image).exists, s"$image is missing: make -C java/apps/Small APP_NAME=VgaTest JOP_PRESET=$preset")
  private val bramSize = 256 * 1024

  private val config = {
    val c = Presets(preset)
    c.copy(systems = c.systems.map(s => s.copy(memory = "bram", bootMode = BootMode.Simulation,
      coreConfig = s.coreConfig.copy(memoryStyle = Some(MemoryStyle.Generic),
        memConfig = s.coreConfig.memConfig.copy(hasBackendFill = false)))))
  }

  /** What VgaTest writes, by row. */
  private val written = Map(0 -> "ABCDEFGHIJKLM", 1 -> "NOPQRSTUVWXYZ", 2 -> "abcdefghijklm", 3 -> "nopqrstuvwxyz",
    4 -> "0123456789", 6 -> "Hello World", 7 -> "JOP VGA Test", 9 -> "RED ON WHITE", 10 -> "WHITE ON BLUE",
    12 -> "A B C D E F G H I J K L M", 13 -> "N O P Q R S T U V W X Y Z")
  private val expected = (0 until 30).map(written.getOrElse(_, ""))

  JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(config.system.clkFreq)))
    .compile(JopTop(
      config = config,
      romInit = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom),
      ramInit = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam),
      mainMemInit = Some(JopFileLoader.jopFileToMemoryInit(image, bramSize / 4)),
      mainMemSize = bramSize,
      simulation = true))
    .doSim { dut =>
      dut.clockDomain.forkStimulus(10)
      val pixels = dut.deviceClockDomains.vgaCd.get
      pixels.forkStimulus(32)                    // 25 MHz beside the 80
      dut.io.ser_rxd #= true
      // No Ethernet: its clocks stand still.
      for (cd <- Seq(dut.deviceClockDomains.ethTxCd, dut.deviceClockDomains.ethRxCd).flatten) { cd.fallingEdge(); cd.assertReset() }

      var font: Seq[BigInt] = Nil
      dut.walkComponents { case v: VgaText => font = v.fontData; case _ => }
      val display = new SimDisplay(scale = 2)
      val Seq(hs, vs) = Seq("vga_hs", "vga_vs").map(dut.ioPinMap(_).asInstanceOf[Bool])
      val Seq(r, g, b) = Seq("vga_r", "vga_g", "vga_b").map(dut.ioPinMap(_).asInstanceOf[Bits])
      pixels.onSamplings(display.tick(hs.toBoolean, vs.toBoolean, r.toInt, g.toInt, b.toInt))

      // A frame is 420,000 pixels, 1.34 million cycles; the program writes within the first two.
      var screen = Seq.empty[String]
      val frames = 5
      while (screen != expected && display.frames < frames) {
        val before = display.frames
        waitUntil(display.frames > before)
        screen = display.text(font)
        println(s"frame ${display.frames}: ${screen.count(_.nonEmpty)} lines")
      }
      println(screen.reverse.dropWhile(_.isEmpty).reverse.map("  | " + _).mkString("\n"))
      display.close()
      if (screen == expected) println(s"PASS: the screen shows what VgaTest writes, in frame ${display.frames}")
      else simFailure(s"FAIL: after $frames frames the screen does not show what VgaTest writes")
    }
}
