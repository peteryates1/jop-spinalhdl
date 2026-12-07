// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.lib.io.InOutWrapper
import jop.config._
import jop.generate._

/** Emit everything Quartus needs for the SD native (4-bit) exerciser.
  * Sibling of SdSpiExerciserBuild -- same board, same card, wider bus. */
object SdNativeExerciserBuild extends App {
  val design   = SdNativeExerciserDesign
  /** Clock override, for bisecting a hardware failure against the frequency the
    * hand-written project used. `sbt "runMain ... 60"` */
  val clkMhz   = args.headOption.map(_.toInt).getOrElse(design.clkMhz)
  // The design declares its PLL at its own clock (status item 173), and the
  // generators write that one: another clock here would instantiate a module
  // no file defines.
  require(clkMhz == design.clkMhz,
    s"SdNativeExerciserDesign's PLL is defined at ${design.clkMhz} MHz; change its clkMhz, not the argument")
  val cfgName  = "sdNativeExerciser"
  val revision = "sd_native_exerciser"
  val layout   = BuildLayout.default
  val cfgDir   = layout.configDir(cfgName, Seq.empty)
  val board    = design.assembly.fpgaBoard

  SpinalConfig(
    mode = Verilog,
    targetDirectory = layout.rtlDir(cfgName, Seq.empty),
    defaultClockDomainFrequency = FixedFrequency(HertzNumber(clkMhz * 1000000L))
  ).generate(InOutWrapper(SdNativeExerciserTop(board, clkMhz)))

  DesignPlls.emit(design, layout.ipDir(cfgName, Seq.empty))

  def write(path: String, body: String): Unit = {
    val f = new java.io.File(path)
    Option(f.getParentFile).foreach(_.mkdirs())
    val w = new java.io.PrintWriter(f)
    try w.print(body) finally w.close()
    println(s"Wrote $path")
  }

  write(s"$cfgDir/quartus/$revision.sdc", TimingConstraints.forConfig(design).toSdc)
  write(s"$cfgDir/quartus/setup_proj.tcl",
        QuartusProject.generate(design, revision, cfgName, Seq.empty))
}
