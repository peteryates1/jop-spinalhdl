// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import java.io.{File, PrintWriter}
import java.nio.file.{Files, Paths}

import hw.{Manufacturer, MemoryType, MigProfile}
import jop.config.{JopConfig, Presets}

/**
 * How a design becomes a bitstream (status item 247): what the recipe of its FPGA's maker
 * has to be told, from the design itself. fpga/design/Makefile has the recipes, one for each
 * maker's tools, and builds any preset with any switches by them; no board has its own.
 */
case class DesignFlow(
  /** Whose tools: vivado, quartus, or yosys and nextpnr. */
  tool: String,
  top: String,
  /** The FPGA as these tools call it. */
  part: String,
  /** fpga/<folder>, which has what is written by hand for the board. */
  folder: String,
  /** Constraint files, in order; the generated one is $(GEN_XDC). */
  constraints: Seq[String] = Nil,
  /** Run on the netlist between synthesis and placement. */
  postSynth: Option[String] = None,
  /** The setting of the DDR3 controller, if there is one. */
  mig: Option[MigProfile] = None,
  /** The one version of the tools that will do. */
  version: Option[String] = None,
  /** All that is written by hand for the board, from the repository's root: a design is another one when it changes. */
  byHand: Seq[String] = Nil
)

object DesignFlow {
  /** The folder of each assembly's board. */
  private val folders = Map(
    "a-e115fb"               -> "a-e115fb-ddr2",
    "alchitry-au-v2"         -> "alchitry-au",
    "colorlight-i5"          -> "colorlight-i5",
    "colorlight-db-i5"       -> "colorlight-db-i5",
    "colorlight-db-i9plus"   -> "colorlight-db-i9plus",
    "cyc5000"                -> "cyc5000-sdram",
    "max1000"                -> "max1000",
    "qmtech-ep4cgx150-db-v4" -> "qmtech-ep4cgx150-sdram",
    "qmtech-ep4cgx150-db-v5" -> "qmtech-ep4cgx150-sdram",
    "qmtech-xc7a100t-db-v5"  -> "qmtech-xc7a100t-dbfpga-v5",
    "qmtech-xc7k325t"        -> "qmtech-xc7k325t",
    "wukong-xc7a100t"        -> "qmtech-xc7a100t-wukong",
    "wukong-xc7a100t-dual"   -> "qmtech-xc7a100t-wukong")

  val GENERATED = "$(GEN_XDC)"

  def apply(config: JopConfig): DesignFlow = {
    val board = config.assembly.name
    val folder = folders.getOrElse(board, throw new IllegalArgumentException(s"$board has no folder in fpga/ (jop.generate.DesignFlow)"))
    val tool = config.fpgaFamily.manufacturer match {
      case Manufacturer.Xilinx  => "vivado"
      case Manufacturer.Altera  => "quartus"
      case Manufacturer.Lattice => "nextpnr"
    }
    val ddr3 = config.systems.exists(s => config.builtMemType(s) == MemoryType.SDRAM_DDR3)
    val byHand = s"fpga/$folder"
    val (constraints, postSynth) =
      if (tool != "vivado") (Nil, None)
      // Two systems, with the clocks of both and the paths between: written by hand.
      else if (config.systems.size > 1) (Seq(s"$byHand/vivado/constraints/wukong_dual.xdc"), Some(s"$byHand/vivado/constraints/wukong_dual_post_synth.tcl"))
      // Its overheating protection, and a DDR3 without termination resistors.
      else if (board == "qmtech-xc7k325t") (Seq(GENERATED, s"$byHand/constraints/board.xdc"), None)
      else (Seq(GENERATED), None)
    val mig = if (ddr3) Some(config.migProfile.getOrElse(MigProfile.Ddr3_400)) else None
    val written = constraints.filterNot(_ == GENERATED) ++ postSynth ++ mig.map(_ => s"$byHand/vivado/ip/mig.prj") ++
      (if (tool == "quartus") config.assembly.boards.flatMap(_.constraintFiles).distinct else Nil) ++
      // The DDR2 controller is made from its parameters.
      (if (board == "a-e115fb") Seq(s"$byHand/ip-src/ddr2_64bit.params.tsv") else Nil)
    DesignFlow(tool, config.entityName, if (tool == "vivado") config.fpga.vivadoPart.get else config.fpga.name, folder,
      constraints, postSynth, mig,
      // The DDR2 controller is made by it, and later ones have it no more.
      if (board == "a-e115fb") Some("18.1") else None, written)
  }

  /** For make, which includes it. */
  def mk(name: String, f: DesignFlow): String = {
    val folder = f.mig.map(p => s"build/ip/${f.folder}-${p.name}")
    Seq("FLOW" -> f.tool, "TOP" -> f.top, "PART" -> f.part, "BOARD_FOLDER" -> f.folder,
      "XDC" -> f.constraints.map(x => if (x == GENERATED) x else "$(REPO_ROOT)/" + x).mkString(" "),
      "POST_SYNTH" -> f.postSynth.map("$(REPO_ROOT)/" + _).getOrElse(""),
      "TOOL_VERSION" -> f.version.getOrElse(""),
      "BY_HAND" -> f.byHand.map("$(REPO_ROOT)/" + _).mkString(" "),
      "MIG_DIR" -> folder.map("$(REPO_ROOT)/" + _).getOrElse(""))
      // "=", for what they name is known to make only after it has read this.
      .map { case (k, v) => s"$k = $v".stripTrailing }
      .mkString(s"# $name, by jop.generate.DesignFlow; do not edit.\n", "\n", "\n")
  }
}

/**
 * `runMain jop.generate.DesignFlowMain <preset> [switches]`: what fpga/design/Makefile needs of a
 * design beside its Verilog, in build/<config>/: design.mk, the constraints, and the DDR3
 * controller's settings, for its own folder in build/ip/.
 */
object DesignFlowMain extends App {
  private val config = Presets.resolve(args.headOption.getOrElse(sys.error("no preset given")), args)
  private val flow = DesignFlow(config)
  private val dir = BuildLayout.default.configDir(args.head, args.tail.toSeq)

  private def write(to: String, text: String): Unit = {
    // As it was: then make has nothing to do again.
    val p = Paths.get(to)
    if (!Files.exists(p) || new String(Files.readAllBytes(p), "UTF-8") != text) {
      new File(to).getAbsoluteFile.getParentFile.mkdirs()
      val w = new PrintWriter(to, "UTF-8")
      try w.print(text) finally w.close()
      println(s"Wrote $to")
    }
  }

  if (flow.constraints.contains(DesignFlow.GENERATED)) write(s"$dir/vivado/design.xdc", XdcGenerator.generate(config))
  for (p <- flow.mig if flow.tool == "vivado")
    write(s"build/ip/${flow.folder}-${p.name}/mig.prj", MigPrjGenerator.text(s"fpga/${flow.folder}/vivado/ip/mig.prj", p))
  if (flow.tool == "nextpnr") {
    write(s"$dir/nextpnr/${flow.top}.lpf", LpfGenerator.generate(config))
    // The other makers' PLLs are written with the Verilog (DesignPlls). The tool is found as the
    // recipe finds its own; one that is not there has been named by then.
    val find = new ProcessBuilder("fpga/scripts/find_tool.py", "ecppll").redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val ecppll = scala.io.Source.fromInputStream(find.getInputStream).mkString.trim
    if (find.waitFor() != 0) sys.exit(1)
    sys.props("jop.ecppll") = ecppll
    for (sys <- config.systems; pll <- sys.plls; vendor <- config.fpgaFamily.pll) {
      new File(s"$dir/ip").mkdirs()
      println(s"Wrote ${vendor.generate(pll.spec(config.assembly), pll.module, s"$dir/ip")}")
    }
  }
  if (flow.tool == "quartus") {
    write(s"$dir/quartus/design.sdc", TimingConstraints.forConfig(config).toSdc)
    write(s"$dir/quartus/setup_proj.tcl", QuartusProject.generate(config, "design", args.head, args.tail.toSeq))
  }
  write(s"$dir/design.mk", DesignFlow.mk(args.mkString(" "), flow))
}
