// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/**
 * Every preset's top-level ports and the pins its build reads agree: each port
 * bit of the elaborated top has a pin, and each pinned name is a port bit of
 * the top (status item 216, step 2's first guard).
 *
 * `ConstraintSnapshotTest` freezes the generated constraint files, one half of
 * the board binding. The other half is the top the RTL generator elaborates
 * from the same configuration. A refactor of the binding can move a port and
 * its pin apart without changing either snapshot; the vendor tool would find
 * it, on a board build. This finds it in the unit suite.
 *
 * THE PINS ARE ALL THE BUILD READS, not only what JOP's generators write:
 *  - the generated constraints (`ConstraintSnapshots.render`);
 *  - a tracked file the generated Quartus project `source`s (the A-E115FB's
 *    `ddr2_pins.qsf`, the DDR2 interface's 110 pins);
 *  - on a MIG DDR3 board, the board directory's tracked `vivado/ip/mig.prj`,
 *    which the MIG IP is built from (`create_mig.tcl`;
 *    `MigPrjGenerator` keeps its pins and changes only clocks and timing).
 *
 * Each preset is elaborated as `JopTopVerilog.generate` does it:
 * `InOutWrapper(JopTop(config, ...))`, with no program image (the ports do not
 * depend on one).
 *
 * PROVED RED 2026-12-24, three ways:
 *  - the top's UART TX port renamed (`setName("ser_txd_x")`): all 55 presets,
 *    "top ports with no pin: ser_txd_x";
 *  - `ser_txd` renamed in `DeviceInstance`'s `verilogPins` only, the table step
 *    2 replaces: all 55, "no pin: ser_txd" and "pins naming no top port:
 *    ser_txdX";
 *  - the EP4CE6 excuse pointed at a pattern no port matches: the excuse check
 *    and the preset's own test fail. (The excuse went with the preset,
 *    removed 2026-12-24.)
 * The seven standalone designs' tops are checked too (2026-12-25), each as
 * its build makes it (StandaloneDesign.elaborate): all agreed with their pins
 * when the check was added. PROVED RED by renaming the UART test top's
 * ser_txd: "top ports with no pin: ser_txd_x".
 * Dropping a board's LED pin does NOT fail it: the `led` port's width follows
 * the board's LED map, so port and pin stay in step (the snapshot catches that
 * change).
 */
class TopPortPinTest extends AnyFunSuite {

  /** Port bits a preset's build deliberately leaves unpinned: preset ->
    * (pattern over port bits, why). Every entry needs its reason. */
  val unpinnedByDesign: Map[String, (String, String)] = Map.empty
  // The one excuse, ep4ce6Sdram (GenericEP4CE6, a placeholder board whose SDRAM
  // had no pin mapping), went with that board on 2026-12-24 (status item 216).

  /** The board directory whose tracked `vivado/ip/mig.prj` the MIG IP is
    * built from, by FPGA board: the directory each board's Makefile runs
    * `create_mig.tcl` in. */
  val migBoardDir: Map[String, String] = Map(
    "qmtech-wukong-xc7a100t" -> "fpga/qmtech-xc7a100t-wukong",
    "qmtech-xc7a100t"        -> "fpga/qmtech-xc7a100t-dbfpga-v5",
    "qmtech-xc7k325t"        -> "fpga/qmtech-xc7k325t",
    "alchitry-au-v2"         -> "fpga/alchitry-au")

  private def read(p: Path): String = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  /** The top's port bits: `name` for a Bool or a 1-bit vector (how the tools
    * and every constraint file here name it), `name[i]` for a wider vector. */
  def portBits(top: Component): Set[String] =
    top.getAllIo.toSeq.flatMap { io =>
      val n = io.getName()
      io match {
        case bv: BitVector if bv.getBitsWidth > 1 => (0 until bv.getBitsWidth).map(i => s"$n[$i]")
        case _ => Seq(n)
      }
    }.toSet

  private val xdcPin = """set_property PACKAGE_PIN \S+ \[get_ports \{([^}]+)\}\]""".r
  private val qsfPin = """set_location_assignment \S+ -to (\S+)""".r
  private val lpfPin = """LOCATE COMP "([^"]+)" SITE""".r
  private val sourced = """(?m)^\s*source\s+(\S+)""".r
  private val migPin = """<Pin [^>]*name="([^"]+)"""".r

  private def qsfNames(body: String): Seq[String] =
    qsfPin.findAllMatchIn(body).map(_.group(1).stripPrefix("{").stripSuffix("}")
      .replace("\\[", "[").replace("\\]", "]")).toSeq

  /** Every name the preset's build gives a pin. */
  def pinnedNames(name: String, config: JopConfig): Set[String] = {
    val files = ConstraintSnapshots.render(name)
    val fromMig =
      if (config.resolvedSystems.head.memory != "ddr3") Seq.empty
      else {
        val board = config.assembly.fpgaBoard.name
        val dir = migBoardDir.getOrElse(board,
          fail(s"$name: a DDR3 design on $board, whose MIG project this test does not know"))
        // mig.prj also places the MIG example design's own signals (sys_rst,
        // init_calib_complete, tg_compare_error). The IP's user-design XDC
        // places only the memory interface; it names sys_rst once, as an
        // internal net. So only the ddr3_* pins bind this top.
        migPin.findAllMatchIn(read(Paths.get(dir, "vivado/ip/mig.prj"))).map(_.group(1))
          .filter(_.startsWith("ddr3_")).toSeq
      }
    pinnedIn(name, files) ++ fromMig
  }

  /** Every name `files` give a pin: the generated constraints, and a tracked
    * file the project `source`s, which resolves from the Quartus project
    * directory, build/<cfg>/quartus. */
  def pinnedIn(cfgName: String, files: Seq[(String, String)]): Set[String] = {
    val generated = files.flatMap { case (_, body) =>
      xdcPin.findAllMatchIn(body).flatMap(_.group(1).split("\\s+")).toSeq ++ qsfNames(body) ++
        lpfPin.findAllMatchIn(body).map(_.group(1)).toSeq
    }
    val quartusDir = Paths.get("build", cfgName, "quartus")
    val fromSourced = files.flatMap { case (_, body) =>
      sourced.findAllMatchIn(body).map(m => quartusDir.resolve(m.group(1)).normalize()).toSeq
    }.flatMap { p =>
      assert(Files.exists(p), s"$cfgName: the project sources $p, which does not exist")
      qsfNames(read(p))
    }
    (generated ++ fromSourced).toSet
  }

  /** The preset's top, elaborated as JopTopVerilog.generate does. */
  def elaborate(name: String, config: JopConfig): Component =
    TopElaboration.elaborate(name, config, "TopPortPinTest")

  for (name <- ConstraintSnapshots.snapshotted) {
    test(s"$name: every top-level port bit has a pin, and every pin names a port bit") {
      val config = ConstraintSnapshots.resolve(name)
      val ports = portBits(elaborate(name, config))
      // A 1-bit vector is pinned as `x` or `x[0]`; both name the port bit `x`.
      val pinned = pinnedNames(name, config).map { n =>
        val base = n.stripSuffix("[0]")
        if (n.endsWith("[0]") && ports.contains(base)) base else n
      }
      val excused = unpinnedByDesign.get(name).map(_._1.r)
      val unpinned = (ports -- pinned).filterNot(p => excused.exists(_.pattern.matcher(p).matches)).toSeq.sorted
      val stray = (pinned -- ports).toSeq.sorted
      assert(unpinned.isEmpty && stray.isEmpty,
        s"\n  top ports with no pin: ${unpinned.mkString(" ")}\n  pins naming no top port: ${stray.mkString(" ")}")
    }
  }

  // The standalone designs (the exercisers and the UART test), whose tops are
  // not JopTop: each top as its build makes it (StandaloneDesign.elaborate),
  // against the pins its build's project gives.
  for (b <- StandaloneConstraintSnapshots.builds) {
    test(s"standalone ${b.cfgName}: every top-level port bit has a pin, and every pin names a port bit") {
      val design = StandaloneConstraintSnapshots.design(b) match {
        case d: jop.system.StandaloneDesign => d
        case _ => fail(s"${b.design} builds a Quartus project but is no StandaloneDesign, so its top is unreachable")
      }
      val dir = jop.generate.BuildLayout.default.standaloneDir(s"TopPortPinTest-standalone-${b.cfgName}")
      val ports = portBits(design.elaborate(dir.toString).toplevel)
      val pinned = pinnedIn(b.cfgName, StandaloneConstraintSnapshots.render(b)).map { n =>
        val base = n.stripSuffix("[0]")
        if (n.endsWith("[0]") && ports.contains(base)) base else n
      }
      val unpinned = (ports -- pinned).toSeq.sorted
      val stray = (pinned -- ports).toSeq.sorted
      assert(unpinned.isEmpty && stray.isEmpty,
        s"\n  top ports with no pin: ${unpinned.mkString(" ")}\n  pins naming no top port: ${stray.mkString(" ")}")
    }
  }

  test("every excused preset still exists and still has an unpinned port of its pattern") {
    for ((name, (pattern, _)) <- unpinnedByDesign) {
      assert(ConstraintSnapshots.snapshotted.contains(name), s"$name is excused but is no preset with constraints")
      val config = ConstraintSnapshots.resolve(name)
      val unpinned = portBits(elaborate(name, config)) -- pinnedNames(name, config)
      assert(unpinned.exists(_.matches(pattern)),
        s"$name no longer leaves any $pattern port unpinned: remove its excuse")
    }
  }
}
