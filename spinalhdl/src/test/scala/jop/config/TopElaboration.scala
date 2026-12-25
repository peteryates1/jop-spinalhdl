// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.MemoryType
import jop.generate.BuildLayout
import jop.system.{JopSpinalConfig, JopTop}
import jop.utils.JopFileLoader
import spinal.core._
import spinal.lib.io.InOutWrapper

/**
 * A preset's top, elaborated as `JopTopVerilog.generate` does it, for the tests
 * that read it: `InOutWrapper(JopTop(config, ...))`, with the first system's
 * microcode for every system, and no program image (the ports do not depend
 * on one).
 *
 * Each caller names its own output directory, `build/standalone/<by>-<preset>`,
 * so two suites that sbt runs in parallel never write the same files. The
 * Verilog left there is what step 3 of the binding (status item 216) compares
 * before and after each change.
 */
object TopElaboration {
  def elaborate(name: String, config: JopConfig, by: String): Component = {
    val sys = config.resolvedSystems.head
    val isBram = config.builtMemType(sys) == MemoryType.BRAM
    val rom = JopFileLoader.loadMicrocodeRom(sys.romPath)
    val ram = JopFileLoader.loadStackRam(sys.ramPath)
    val dir = BuildLayout.default.standaloneDir(s"$by-$name")
    JopSpinalConfig(config, dir).generate(InOutWrapper(JopTop(config = config, romInit = rom, ramInit = ram,
      mainMemInit = None,
      mainMemSize = if (isBram) sys.coreConfig.memConfig.mainMemSize.toInt else 64 * 1024))).toplevel
  }
}
