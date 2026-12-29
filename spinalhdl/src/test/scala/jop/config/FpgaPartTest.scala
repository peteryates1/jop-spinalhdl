// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import java.io.File
import scala.io.Source
import hw._

/**
 * A VIVADO FLOW MUST TIME FOR THE PART ITS BOARD DECLARES.
 *
 * Found 2026-10-28, rebuilding `xc7a100tDbEth` for status item 168: the build
 * summary said `FPGA: XC7A100T-1FGG676C` while Vivado built and timed for
 * `xc7a100tfgg676-2`. Parts.scala had ONE XC7A100T, speed grade -1, shared by
 * the Wukong and the QMTECH core board, whose board docs both say -2, and each
 * flow carried its own PART constant. Three of the four Vivado boards
 * disagreed with their Board. That is not cosmetic: a timing pass at -2 says
 * nothing about a -1 chip.
 *
 * Every fpga/<dir>/Makefile that sets PART is listed here against its Board,
 * and the list must name every such Makefile, so a new Vivado board cannot
 * slip past.
 */
class FpgaPartTest extends AnyFunSuite {

  private val vivadoFlows: Map[String, Board] = Map(
    "alchitry-au"               -> Board.named("alchitry-au-v2"),
    "alchitry-au-ddr3-test"     -> Board.named("alchitry-au-v2"),
    "colorlight-db-i9plus"      -> Board.named("colorlight-i9plus"),
    "cluster-carrier-mesh"      -> Board.named("colorlight-i9plus"),
    "qmtech-xc7a100t-dbfpga-v5" -> Board.named("qmtech-xc7a100t"),
    "qmtech-xc7k325t"           -> Board.named("qmtech-xc7k325t"),
    "qmtech-xc7a100t-wukong"    -> Board.named("qmtech-wukong-xc7a100t"))

  private val PartLine = """^PART\s*[:?]?=\s*(\S+)\s*$""".r

  private def makefilePart(dir: String): Option[String] = {
    val f = new File(s"fpga/$dir/Makefile")
    if (!f.isFile) None
    else {
      val src = Source.fromFile(f)
      try src.getLines().collectFirst { case PartLine(p) => p } finally src.close()
    }
  }

  private def vivadoPartOf(board: Board): String = {
    val fpga = board.fpga.getOrElse(fail(s"${board.name} declares no FPGA"))
    fpga.vivadoPart.getOrElse(fail(s"${board.name}: ${fpga.name} is not a Xilinx device"))
  }

  test("every Makefile that sets PART is mapped to its board here") {
    val dirs = new File("fpga").listFiles.filter(_.isDirectory).map(_.getName)
      .filter(d => makefilePart(d).nonEmpty).toSet
    assert(dirs.nonEmpty, "no fpga/*/Makefile sets PART -- is the working directory the repo root?")
    assert(dirs == vivadoFlows.keySet,
      s"unmapped: ${(dirs -- vivadoFlows.keySet).toSeq.sorted}, stale: ${(vivadoFlows.keySet -- dirs).toSeq.sorted}")
  }

  test("every Vivado flow builds and times for the part its board declares") {
    val wrong = vivadoFlows.toSeq.sortBy(_._1).flatMap { case (dir, board) =>
      val part = makefilePart(dir).get
      val declared = vivadoPartOf(board)
      if (part == declared) None
      else Some(s"fpga/$dir: Makefile PART $part, but ${board.name} declares ${board.fpga.get.name} ($declared)")
    }
    assert(wrong.isEmpty, wrong.mkString("\n", "\n", ""))
  }

  // THE ORDERING CODES, every board. Quartus takes `name` verbatim as DEVICE, so
  // an Altera name that moved would build a different chip; the three Xilinx
  // boards are -2 since 2026-10-28, from their board docs and flows.
  test("every board names its chip exactly") {
    val expected = Seq(
      Board.named("qmtech-ep4cgx150") -> "EP4CGX150DF27I7",
      Board.named("cyc5000")         -> "5CEBA2U15C8",
      Board.named("colorlight-i5")    -> "LFE5U-25F-6BG381C",
      Board.named("colorlight-i9plus") -> "XC7A50T-1FGG484C",
      Board.named("alchitry-au-v2")    -> "XC7A35T-2FTG256C",
      Board.named("a-e115fb")         -> "EP4CE115F23I7",
      Board.named("qmtech-wukong-xc7a100t")  -> "XC7A100T-2FGG676C",
      Board.named("qmtech-xc7a100t")  -> "XC7A100T-2FGG676C",
      Board.named("qmtech-xc7k325t")  -> "XC7K325T-1FFG676C",
      Board.named("max1000")         -> "10M08SAU169C8G")
    for ((board, code) <- expected)
      assert(board.fpga.map(_.name).contains(code), s"${board.name}: ${board.fpga.map(_.name)}")
  }

  test("a device defaults to its slowest grade, and a board overrides it") {
    // Xilinx and Lattice count up to faster, Altera up to slower.
    assert(FpgaDevice.XC7A100T.name == "XC7A100T-1FGG676C")
    assert(FpgaDevice.LFE5U25F.name == "LFE5U-25F-6BG381C")
    assert(FpgaDevice.EP4CGX150DF27.name == "EP4CGX150DF27C8")
    assert(FpgaDevice.XC7A100T.withGrade(2).vivadoPart.contains("xc7a100tfgg676-2"))
    assert(FpgaDevice.EP4CGX150DF27.withGrade(7, 'I').name == "EP4CGX150DF27I7")
    assert(FpgaDevice.EP4CGX150DF27.vivadoPart.isEmpty, "Vivado builds Xilinx parts only")
  }

  test("a grade the device is not sold in is refused") {
    val e = intercept[IllegalArgumentException](FpgaDevice.XC7A100T.withGrade(4))
    assert(e.getMessage.contains("not sold in grade C4"), e.getMessage)
    intercept[IllegalArgumentException](FpgaDevice.EP4CGX150DF27.withGrade(6))
    intercept[IllegalArgumentException](FpgaDevice.LFE5U25F.withGrade(5))
  }

  test("every part states its JTAG ID, and each probe of the setup expects its board's") {
    for (d <- FpgaDevice.all) assert(d.idcode != 0, s"${d.name} has no idcode")
    val t = org.tomlj.Toml.parse(java.nio.file.Paths.get("setup/probes.toml"))
    assert(!t.hasErrors, t.errors)
    val checked = for (u <- jop.setup.Instances.all; a <- u.assemblies; p <- u.access.probeAlias.toSeq;
                       id <- Option(t.getString(java.util.List.of(p, "idcode")))) yield {
      assert(a.fpga.answersTo(java.lang.Long.parseLong(id, 16)), s"${u.name}: its probe $p expects $id, ${a.fpga.name} answers ${a.fpga.idcode.toHexString}")
      p
    }
    assert(checked.distinct.size >= 5, checked.distinct.mkString(", "))
    // The revision differs between chips of one part, and nothing else may.
    assert(FpgaDevice.XC7A100T.answersTo(0x13631093L) && !FpgaDevice.XC7A100T.answersTo(0x0362d093L))
  }
}
