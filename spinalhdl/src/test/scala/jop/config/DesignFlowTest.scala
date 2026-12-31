// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Paths}

import org.scalatest.funsuite.AnyFunSuite

import hw.{MemoryType, MigProfile}
import jop.generate.{DesignFlow, MigPrjGenerator}

/** Every preset can be built by fpga/design/Makefile: what that is told of each is all there (status item 247). */
class DesignFlowTest extends AnyFunSuite {
  private val flows = AllConfigs.presets.toSeq.sortBy(_._1).map { case (name, c) => (name, c, DesignFlow(c)) }

  test("every preset has a flow, a folder, and what is written by hand for it") {
    assert(flows.size > 50)
    for ((name, _, f) <- flows) {
      assert(Files.isDirectory(Paths.get("fpga", f.folder)), name)
      for (x <- f.constraints ++ f.postSynth if x != DesignFlow.GENERATED) assert(Files.isRegularFile(Paths.get(x)), s"$name: $x")
      assert(f.top.matches("Jop\\w+Top") && f.part.nonEmpty, s"$name: ${f.top} on ${f.part}")
    }
    assert(flows.map(_._3.tool).toSet == Set("vivado", "quartus", "nextpnr"))
  }

  test("the part is the one the board's own Makefile builds for") {
    val part = """(?m)^PART\s*[:?]?=\s*(\S+)""".r
    var seen = 0
    for ((name, _, f) <- flows if f.tool == "vivado") {
      val mk = new String(Files.readAllBytes(Paths.get("fpga", f.folder, "Makefile")), "UTF-8")
      for (m <- part.findFirstMatchIn(mk)) { assert(f.part == m.group(1), name); seen += 1 }
    }
    assert(seen > 20)
  }

  test("a design has a DDR3 controller if its memory is DDR3, with the setting it was timed for") {
    for ((name, c, f) <- flows) assert(f.mig.isDefined == c.systems.exists(s => c.builtMemType(s) == MemoryType.SDRAM_DDR3), name)
    assert(DesignFlow(Presets("wukongDdr3Smp", "mig=Ddr3_366")).mig.contains(MigProfile.Ddr3_366))
    // What is asked of the controller is in its project file, and only that is changed there.
    for ((name, _, f) <- flows; p <- f.mig if f.tool == "vivado") {
      val from = s"fpga/${f.folder}/vivado/ip/mig.prj"
      val text = MigPrjGenerator.text(from, p)
      assert(text.contains(s"<TimePeriod>${p.timePeriodPs}<") && text.contains(s"<InputClkFreq>${p.migInputMhz}<"), name)
      val plain = "<(TimePeriod|InputClkFreq)>[^<]*<"
      assert(text.replaceAll(plain, "") == new String(Files.readAllBytes(Paths.get(from)), "UTF-8").replaceAll(plain, ""), name)
    }
  }
}
