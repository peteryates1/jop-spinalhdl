// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.Paths

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.BuildLayout
import jop.system.JopTopVerilog

/**
 * THE MICROCODE IN AN ALTERA BITSTREAM IS THE ONE ITS BOOT MODE NAMES --
 * status item 124.
 *
 * On every Altera family the microcode ROM and stack RAM are `lpm_rom` /
 * `lpm_ram_dp` megafunctions initialised from a `.mif` that the generated
 * Verilog names BY PATH (the `LPM_FILE` generic), relative to the Quartus
 * project. The `.dat` contents SpinalHDL is handed are discarded. So the path
 * decides which microcode variant -- serial, flash or simulation -- is in the
 * bitstream, and the three are not interchangeable: a design that boots from
 * preloaded BRAM, given the serial microcode, sits in the download handshake
 * forever (the `ep4cgx150BramGc` failure).
 *
 * Until 2026-12-08 the path was a class default, `../../build/microcode/serial`
 * -- the serial variant, two levels up, where a generated project sits three
 * -- and exactly one of the three callers of `JopTopVerilog.generate` replaced
 * it. The others built whatever the default said.
 *
 * The path is now derived from the boot mode during resolution, which every
 * generation path goes through; these tests hold that, at the depth of every
 * preset's real Quartus project, through the summary and through `generate`
 * called the way the utilisation sweeps call it.
 */
class MicrocodeVariantTest extends AnyFunSuite {

  private val layout = BuildLayout.default

  /** Every preset, found as PresetIsBuiltTest finds them: there is no registry. */
  private val presets: Seq[(String, JopConfig)] = JopConfig.getClass.getMethods.toSeq
    .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig])
    .map(m => m.getName -> m.invoke(JopConfig).asInstanceOf[JopConfig])
    .sortBy(_._1)

  private def isAltera(c: JopConfig) = c.fpgaFamily.manufacturer == hw.Manufacturer.Altera

  /** Where a path written relative to `dir` lands, relative to the repo root. */
  private def resolve(dir: String, rel: String): String =
    Paths.get(dir).resolve(rel).normalize.toString

  /** `mode`'s microcode directory as written from a generated Quartus project
    * (any configuration's: they share a depth). Computed here from the layout,
    * not taken from the code under test. */
  private def lpmDirFor(mode: BootMode): String =
    layout.relativeTo(layout.quartusDir("anyConfig", Nil), MicrocodePaths.dir(mode))

  /** Every core configuration a system builds with. */
  private def coreConfigs(sys: JopSystem): Seq[JopCoreConfig] =
    sys.coreConfig +: sys.perCoreConfigs.toSeq.flatten

  test("the presets include LPM designs in more than one boot mode") {
    // Without a non-serial LPM preset the variant half of the next test would
    // be vacuous: the old default WAS the serial variant.
    val modes = for {
      (_, config) <- presets
      sys <- config.resolvedSystems
      if sys.coreConfig.resolvedMemoryStyle.isInstanceOf[MemoryStyle.AlteraLpm]
    } yield sys.bootMode
    assert(modes.contains(BootMode.Serial) && modes.contains(BootMode.Simulation), s"LPM boot modes: ${modes.distinct}")
  }

  test("every Altera preset's LPM_FILE names its boot mode's variant, from its Quartus project") {
    val wrong = for {
      (name, config) <- presets
      sys <- config.resolvedSystems
      cc <- coreConfigs(sys)
      problem <- (cc.resolvedMemoryStyle match {
        case lpm: MemoryStyle.AlteraLpm =>
          val prj = layout.quartusDir(name, Nil)
          Seq("rom.mif" -> MicrocodePaths.romMif(sys.bootMode), "ram.mif" -> MicrocodePaths.ramMif(sys.bootMode))
            .flatMap { case (f, want) =>
              val got = resolve(prj, s"${lpm.mifBasePath}/$f")
              if (got == want) None
              else Some(s"${lpm.mifBasePath}/$f from $prj is $got, wants $want (${sys.bootMode})")
            }
        // Generic initialises from sys.romPath, which is the boot mode's .dat.
        case _ => Nil
      })
    } yield s"$name [${sys.name}]: $problem"
    assert(wrong.isEmpty, s"${wrong.size} wrong:\n  " + wrong.mkString("\n  "))
  }

  /** The LPM directory each core of `c`'s first system is built with. */
  private def lpmDirs(c: JopConfig): Seq[String] =
    coreConfigs(c.resolvedSystems.head).map(_.resolvedMemoryStyle).collect {
      case lpm: MemoryStyle.AlteraLpm => lpm.mifBasePath
    }

  test("a resolved system copied to another boot mode is built with that mode's microcode") {
    // `config.system` is the RESOLVED system, LPM path included, and the JVM
    // test harness (JopConfigJvmTestsSim) copies it with a new boot mode.
    val base = JopConfig.ep4cgx150Serial
    for (mode <- Seq(BootMode.Simulation, BootMode.Flash)) {
      val moved = base.copy(systems = Seq(base.system.copy(bootMode = mode)))
      assert(lpmDirs(moved) == Seq(lpmDirFor(mode)), s"$mode: ${lpmDirs(moved)}")
    }
  }

  test("an LPM path set by hand is not the one built") {
    // ep4cgx150BramGc boots from preloaded BRAM. The path is right in every
    // respect except the variant: three levels, the serial directory.
    val base = JopConfig.ep4cgx150BramGc
    assert(base.system.bootMode == BootMode.Simulation)
    val serialMif = layout.relativeTo(layout.quartusDir("ep4cgx150BramGc", Nil), MicrocodePaths.serialDir)
    val forced = base.copy(systems = Seq(base.system.copy(coreConfig =
      base.system.coreConfig.copy(memoryStyle = Some(MemoryStyle.AlteraLpm(serialMif))))))
    assert(lpmDirs(forced) == Seq(lpmDirFor(BootMode.Simulation)), lpmDirs(forced).toString)
  }

  test("the summary names each system's microcode variant, and on Altera the .mif the bitstream reads") {
    val wrong = for {
      (name, config) <- presets
      summary = JopTopVerilog.configSummary(name, config)
      sys <- config.resolvedSystems
      p = if (config.resolvedSystems.length > 1) s"[${sys.name}] " else ""
      lines = summary.linesIterator.toSeq
      problem <- {
        val variant =
          if (lines.exists(_.contains(s"${p}Microcode:   ${sys.bootMode.dirName} (${MicrocodePaths.dir(sys.bootMode)})"))) Nil
          else Seq(s"no '${p}Microcode:   ${sys.bootMode.dirName}' line")
        val mif = sys.coreConfig.resolvedMemoryStyle match {
          case lpm: MemoryStyle.AlteraLpm =>
            if (lines.exists(l => l.contains(s"${p}MIF:") && l.contains(s"${lpm.mifBasePath}/rom.mif"))) Nil
            else Seq(s"no '${p}MIF:' line naming ${lpm.mifBasePath}/rom.mif")
          case _ => Nil
        }
        variant ++ mif
      }
    } yield s"$name: $problem"
    assert(wrong.isEmpty, s"${wrong.size} summary line(s) missing:\n  " + wrong.mkString("\n  "))
  }

  test("no generated Quartus project has a SEARCH_PATH") {
    // Quartus resolves an LPM_FILE literal against every SEARCH_PATH directory
    // as well as the project's (measured, quartus_map 25.1): the repo-root
    // entry made a nested checkout load its PARENT checkout's .mif, exit 0.
    // The literal is right by construction now; a search path can only make a
    // wrong or missing file resolve somewhere else.
    val withSearchPath = for {
      (name, config) <- presets if isAltera(config)
      tcl = jop.generate.QuartusProject.generate(config, "rev", name, Seq(name))
      l <- tcl.linesIterator if l.contains("SEARCH_PATH")
    } yield s"$name: ${l.trim}"
    assert(presets.exists(p => isAltera(p._2)))
    assert(withSearchPath.isEmpty, withSearchPath.mkString("\n  ", "\n  ", ""))
  }

  test("generate, called as the utilisation sweeps call it, writes the boot mode's LPM_FILE") {
    // AlteraUtilSweep and UtilSweep call generate with a config and a preset
    // name and nothing else. FLASH, so the variant can be neither the old
    // default's nor the one most presets use; SDR, so no .jop is embedded.
    val name = "item124-flash"
    val base = JopConfig.ep4cgx150Serial
    val config = base.copy(systems = Seq(base.system.copy(bootMode = BootMode.Flash)))
    JopTopVerilog.generate(config, presetName = name)

    val rtl = layout.rtlDir(name, Nil)
    val verilog = scala.io.Source.fromFile(s"$rtl/${config.entityName}.v")
    val files = try {
      """\.LPM_FILE\s*\(\s*"([^"]*)"\s*\)""".r.findAllMatchIn(verilog.mkString).map(_.group(1)).toSeq
    } finally verilog.close()
    assert(files.nonEmpty, s"no LPM_FILE in $rtl/${config.entityName}.v")
    val prj = layout.quartusDir(name, Nil)
    val want = Set(MicrocodePaths.romMif(BootMode.Flash), MicrocodePaths.ramMif(BootMode.Flash))
    val got = files.map(resolve(prj, _)).toSet
    assert(got == want, s"LPM_FILE ${files.distinct.mkString(", ")} from $prj resolve to $got, want $want")

    val summary = scala.io.Source.fromFile(s"$rtl/${config.entityName}.summary.txt")
    val text = try summary.mkString finally summary.close()
    assert(text.contains(s"Microcode:   flash (${MicrocodePaths.dir(BootMode.Flash)})"), text)
  }
}
