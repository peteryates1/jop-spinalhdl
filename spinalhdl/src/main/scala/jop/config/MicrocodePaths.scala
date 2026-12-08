// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/**
 * The one place microcode output paths are written down.
 *
 * WHY THIS EXISTS. Before this, `"asm/generated/mem_rom.dat"` and its `mem_ram`
 * twin were literals in SIXTY-THREE simulation files -- 125 of the 159
 * references to the microcode tree in the repository. A location written down
 * 63 times cannot be moved, and that is precisely what the build-tree work needs
 * to do (docs/current-status.md item 60). It is also the defect class that
 * BuildLayout was created to avoid, at a larger scale.
 *
 * The variants are the BOOT MODES, and only those. `asm/Makefile` produces
 * exactly three sets of outputs -- simulation, serial and flash -- which is why
 * this takes a `BootMode` rather than a free-form string.
 *
 * NOT PER CONFIGURATION, so this does NOT live under `build/<config>/`. The
 * tree is keyed by boot mode, and its `JumpTableData.scala` siblings are compile
 * INPUTS to the SpinalHDL build -- `build.sbt` lists them as
 * `unmanagedSourceDirectories`, so a per-config location would be circular.
 *
 * Every mode gets its own directory, simulation included. It used to be written
 * to the tree root while the others got subdirectories, which is why `JopConfig`
 * needed a special case and why the two LPM simulation blackboxes in
 * `fpga/ip/altera_lpm/` referenced `asm/generated/simulation/` -- a path that
 * never existed. They were right about the layout and wrong about reality.
 */
object MicrocodePaths {

  /** Root of the generated microcode tree, relative to the repository root. */
  val root: String = "build/microcode"

  /** Directory holding one boot mode's ROM/RAM/MIF outputs. */
  def dir(mode: BootMode): String = s"$root/${mode.dirName}"

  def rom(mode: BootMode): String = s"${dir(mode)}/mem_rom.dat"
  def ram(mode: BootMode): String = s"${dir(mode)}/mem_ram.dat"
  def romMif(mode: BootMode): String = s"${dir(mode)}/rom.mif"
  def ramMif(mode: BootMode): String = s"${dir(mode)}/ram.mif"

  /** The simulation pair, named because the simulations are what use it. */
  val simulationRom: String = rom(BootMode.Simulation)
  val simulationRam: String = ram(BootMode.Simulation)

  /** The serial directory, which the FPGA flows load their microcode from. */
  val serialDir: String = dir(BootMode.Serial)

  /** `mode`'s directory written relative to a generated Quartus project -- the
    * form an LPM megafunction's LPM_FILE generic takes, which is how an Altera
    * bitstream gets its microcode (`MemoryStyle.AlteraLpm`, status item 124).
    *
    * The depth is the layout's, not written down here: every configuration's
    * project sits at the same depth (`BuildLayout.quartusDirOfAnyConfig`).
    * `JopTopVerilog.generate` checks it against the real project directory. */
  def mifDirFromQuartus(mode: BootMode,
                        layout: jop.generate.BuildLayout = jop.generate.BuildLayout.default): String =
    layout.relativeTo(layout.quartusDirOfAnyConfig, dir(mode))
}
