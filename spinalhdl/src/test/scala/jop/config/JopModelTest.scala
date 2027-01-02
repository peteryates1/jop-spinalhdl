// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

import java.nio.file.Files
import jop.generate.JopModel

/**
 * Every preset with a console can be made a program of (`make -C java model`, status item
 * 231): nothing in it is a vendor's, which Verilator has not. The Altera presets' were: a
 * microcode ROM and a stack RAM of Quartus's own. PROVED RED 2026-12-30 by those fourteen.
 * With the switches `leds` and `buttons` too, whose pins the model ties. PROVED RED 2027-01-02
 * without that: no driver on buttons_io_pressed.
 */
class JopModelTest extends AnyFunSuite {
  test("no preset's model has a black box in it") {
    val to = Files.createTempDirectory("jop-model").toFile
    val wrong = (TestPresets.all :+ ("with lights and buttons" -> Presets("ep4cgx150Serial", "leds", "buttons"))).flatMap { case (name, config) =>
      try {
        val made = SpinalConfig(targetDirectory = to.getPath, defaultClockDomainFrequency = FixedFrequency(config.resolvedSystems.head.clkFreq),
          verbose = false).generateVerilog(JopModel(config, BootMode.Simulation))
        def black(c: Component): Seq[String] = (if (c.isInstanceOf[BlackBox]) Seq(c.definitionName) else Nil) ++ c.children.flatMap(black)
        val all = black(made.toplevel).distinct
        if (all.isEmpty) None else Some(s"$name: ${all.mkString(", ")}")
      } catch {
        case e: IllegalArgumentException if e.getMessage.contains("has no UART") => info(e.getMessage); None
        case e: Throwable => Some(s"$name: $e".take(300))
      }
    }
    assert(wrong.isEmpty, wrong.mkString("\n", "\n", ""))
  }
}
