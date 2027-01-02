// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.core.sim._
import jop.config._
import jop.sim.SimLoop
import jop.utils.{JopFileLoader, JopSimDefaults, SimApp}

/**
 * The whole top with the switches `leds` and `buttons`, and java/apps/Small's LedsButtonsTest on
 * it: what the program switches on is on at the `leds` pins, and a finger on the `buttons`
 * pins, which bounces, is what the program sees.
 *
 *   make -C java JOP_PRESET="ep4cgx150Bram leds buttons" tools runtime
 *   make -C java/apps/Small JOP_PRESET="ep4cgx150Bram leds buttons" APP_NAME=LedsButtonsTest
 *   sbt "Test / runMain jop.system.JopTopLedsButtonsSim"
 *
 * PROVED RED 2027-01-02: the lights wired the other way round, and the buttons looked at in
 * every other cycle.
 */
object JopTopLedsButtonsSim extends App {
  private val preset = "ep4cgx150Bram"
  private val switches = Seq("leds", "buttons")
  private val settle = 20 // microseconds, for 10 ms would be half a million cycles each time
  private val plain = Presets(preset, switches: _*)
  private val s = plain.systems.head
  private val config = plain.copy(systems = Seq(s.copy(
    // Quartus's own memories are nothing that Verilator has.
    coreConfig = s.coreConfig.copy(memoryStyle = Some(MemoryStyle.Generic)),
    devices = s.devices.map {
      case ("buttons", d) => "buttons" -> d.copy(params = d.params + ("settleMicros" -> settle))
      case other => other
    })))
  private val lights = config.system.devices("leds").int("count")
  private val buttons = config.system.devices("buttons").int("count")
  private val memory = 256 * 1024
  private val maxCycles = 12000000
  private val image = SimApp.jop("Small", "LedsButtonsTest", (preset +: switches).mkString(" "))

  JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(config.system.clkFreq)))
    .compile(JopTop(config, JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom), JopFileLoader.loadStackRam(MicrocodePaths.simulationRam),
      Some(JopFileLoader.jopFileToMemoryInit(image, memory / 4)), memory, simulation = true))
    .doSim(seed = JopSimDefaults.seed()) { dut =>
      val cd = dut.clockDomain
      val leds = dut.ioPinMap("leds").asInstanceOf[Bits]
      val pins = dut.ioPinMap("buttons").asInstanceOf[Bits]
      val bit = (config.system.clkFreq.toBigDecimal / config.system.coreConfigs.head.uartBaudRate).toInt
      val settled = (config.system.clkFreq.toBigDecimal * settle / 1000000).toInt
      pins #= 0
      dut.io.ser_rxd #= true
      if (dut.io.reset_n != null) dut.io.reset_n #= true
      cd.forkStimulus(10)

      val lit = scala.collection.mutable.ArrayBuffer[Int]()
      val line = new StringBuilder
      var verdict = ""
      var left = -1
      var byte = 0
      var cycles = 0

      /** Down, and up again, each with a contact that is anything for most of the settling time. */
      def press(button: Int): Unit = fork {
        for (to <- Seq(1 << button, 0)) {
          for (_ <- 0 until settled * 3 / 4) { pins #= (if (simRandom.nextBoolean()) 1 << button else 0); cd.waitSampling() }
          pins #= to
          cd.waitSampling(4 * settled)
        }
      }

      SimLoop.whileSampling(cd)(verdict.isEmpty && cycles < maxCycles) {
        cycles += 1
        if (lit.lastOption.forall(_ != leds.toInt)) lit += leds.toInt
        val txd = dut.io.ser_txd.toBoolean
        if (left < 0) { if (!txd) { left = bit * 9 + bit / 2; byte = 0 } }
        else {
          left -= 1
          if (left >= bit && left % bit == 0) byte = byte >> 1 | (if (txd) 128 else 0)
          if (left == 0) {
            left = -1
            if (byte == '\n') {
              val l = line.toString; line.clear()
              println(l)
              if (l.startsWith("press button ")) press(l.drop(13).toInt)
              else if (l.startsWith("press any button ")) press(l.drop(17).toInt % buttons)
              else if (l.startsWith("LEDSBUTTONS ")) verdict = l
            } else if (byte >= 32) line += byte.toChar
          }
        }
      }

      val walk = 0 +: ((1 << lights) - 1) +: (0 until lights).map(1 << _) :+ 0
      val why = Seq(
        (verdict != "LEDSBUTTONS OK " + (3 + 2 + buttons + 1)) -> s"the program said '$verdict'",
        (lit != walk) -> s"the lights were ${lit.mkString(" ")}, and not ${walk.mkString(" ")}").collect { case (true, w) => w }
      if (why.nonEmpty) { println(s"FAIL: ${why.mkString("; ")}"); System.exit(1) }
      println(s"PASS: $lights lights one after the other, $buttons buttons")
    }
}
