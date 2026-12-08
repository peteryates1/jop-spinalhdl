// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Paths}

import jop.system.JopTopVerilog

/**
 * WHICH PROGRAM A BITSTREAM CONTAINS -- the generator's record of it, which the
 * board flows turn into the RTL's dependency on a .jop (status item 102).
 *
 * Every preset's RTL stamp depended on `apps/Smallest/HelloWorld.jop`. A
 * serial-boot design contains no program, so rebuilding that app refitted a
 * bitstream for nothing; and ep4cgx150BramGc, which does embed one, embeds
 * `apps/Small`, so a change there left its bitstream stale.
 *
 * `JopTopVerilog` now writes `rtl/embedded-image.mk` beside the RTL, naming
 * the image it read, and `fpga/app.mk` reads it. This holds the two ends:
 * the decision is the one the RTL uses (`embedsImage` gates the BRAM preload),
 * and the record for two presets is byte-for-byte the fixture
 * `check-bitstream-prereqs.sh` puts through every board's rule database.
 */
class EmbeddedImageTest extends AnyFunSuite {

  private def record(preset: String): String = {
    val cfg = JopTopVerilog.resolvePreset(preset, Array(preset))
    JopTopVerilog.embeddedImageMk(
      if (JopTopVerilog.embedsImage(cfg)) Some(JopTopVerilog.appImage(preset, Nil)) else None)
  }

  /** The repository root, wherever sbt runs this from. */
  private val root = Iterator.iterate(Paths.get("").toAbsolutePath)(_.getParent)
    .takeWhile(_ != null).find(p => Files.isDirectory(p.resolve(".github/scripts/fixtures"))).get

  test("the guard's fixtures are what the generator writes") {
    for (preset <- Seq("ep4cgx150Serial", "ep4cgx150BramGc")) {
      val fixture = root.resolve(s".github/scripts/fixtures/embedded-image/$preset/rtl/embedded-image.mk")
      assert(new String(Files.readAllBytes(fixture), "UTF-8") == record(preset),
        s"regenerate $fixture: the generator no longer writes it")
    }
  }

  test("the boot mode decides, not BRAM: the distinguishing cases") {
    // Two BRAM presets on one board: one preloads, one downloads.
    assert(record("ep4cgx150Bram").contains("build/ep4cgx150Bram/java/apps/Smallest/HelloWorld.jop"))
    assert(record("ep4cgx150BramSerial").linesIterator.contains("JOP_EMBEDDED_IMAGE :="))
    // Inherits Simulation boot from ep4cgx150Bram, overriding only the
    // memory size and clock -- and embeds a different app.
    assert(record("ep4cgx150BramGc").contains("build/ep4cgx150BramGc/java/apps/Small/HelloWorld.jop"))
    // The common case: SDRAM, serial boot.
    for (p <- Seq("ep4cgx150Serial", "auSerial", "wukongDdr3", "cyc5000Serial"))
      assert(record(p).linesIterator.contains("JOP_EMBEDDED_IMAGE :="), p)
  }

  test("a record names one image or none, on one line make reads") {
    val lines = record("ep4cgx150BramGc").linesIterator.filterNot(_.startsWith("#")).toList
    assert(lines == List("JOP_EMBEDDED_IMAGE := build/ep4cgx150BramGc/java/apps/Small/HelloWorld.jop"))
    assert(record("ep4cgx150BramGc").startsWith("# SPDX-License-Identifier: "))
  }
}
