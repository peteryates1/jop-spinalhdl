// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.lib.io.InOutWrapper
import hw._
import jop.generate._
import jop.system.{JopSpinalConfig, JopTop, JopTopVerilog}
import jop.utils.JopFileLoader

/**
 * The constraint generators state no board fact of their own (status item
 * 104): each comes from the one place the config keeps it.
 *
 *  - the PORT the board clock arrives on: `clk_in` where the vendor's top
 *    takes it explicitly, SpinalHDL's default clock `clk` where it does not
 *    (`Manufacturer.explicitClockPort`). `TimingConstraints` said `clk_in` for
 *    every vendor, so its Vivado rendering constrained a port no Xilinx top has,
 *    and `XdcGenerator` wrote its own `create_clock` beside it.
 *  - the PLL clocks a timing constraint names: the outputs the DESIGN's PLL
 *    has, by its instance and their order (status item 173), not a fixed
 *    numbering of one board's altpll.
 *  - the I/O STANDARD of a pin: the board's per-port standard, else the FPGA
 *    board's default. Quartus's device-wide standard was a literal 3.3 V
 *    beside a comment saying it was the one thing Quartus cannot know, and
 *    Vivado's IOSTANDARD was LVCMOS33 on every pin whatever the board said.
 */
class ConstraintFactsTest extends AnyFunSuite {

  // ------------------------------------------------------------ the clock port

  /** The top-level ports of `cfg`'s top, elaborated. */
  private def topPorts(cfg: JopConfig, tag: String): Set[String] = {
    val rom = JopFileLoader.loadMicrocodeRom(MicrocodePaths.rom(cfg.system.bootMode))
    val ram = JopFileLoader.loadStackRam(MicrocodePaths.ram(cfg.system.bootMode))
    val report = JopSpinalConfig(cfg, BuildLayout.default.standaloneDir(s"ConstraintFactsTest/$tag"))
      .generate(InOutWrapper(JopTop(config = cfg, romInit = rom, ramInit = ram,
        mainMemInit = None, mainMemSize = 64 * 1024)))
    report.toplevel.getAllIo.map(_.getName()).toSet
  }

  /** Every port a constraint file names, bus indices dropped. */
  private def namedPorts(text: String): Set[String] = {
    val braced  = raw"get_ports\s+\{([^}]*)\}".r.findAllMatchIn(text).flatMap(_.group(1).trim.split("\\s+"))
    val bare    = raw"get_ports\s+([^\s{}\]]+)".r.findAllMatchIn(text).map(_.group(1))
    val quartus = raw"(?m)^set_(?:location|instance)_assignment\b.*\s-to\s+(\S+)\s*$$".r
      .findAllMatchIn(text).map(_.group(1))
    val lpf     = raw"""(?:LOCATE COMP|IOBUF\s+PORT|FREQUENCY PORT)\s+"([^"]+)"""".r
      .findAllMatchIn(text).map(_.group(1))
    (braced ++ bare ++ quartus ++ lpf).map(_.takeWhile(_ != '[')).filter(_.nonEmpty).toSet
  }

  /** Every constraint text the flows read for `cfg`, by file. */
  private def constraintTexts(name: String, cfg: JopConfig): Map[String, String] = {
    val tc = TimingConstraints.forConfig(cfg)
    cfg.fpgaFamily.manufacturer match {
      case Manufacturer.Altera => Map("sdc" -> tc.toSdc,
        "project" -> QuartusProject.generate(cfg, "jop", name, Seq(name)))
      case Manufacturer.Xilinx => Map("timing xdc" -> tc.toXdc, "xdc" -> XdcGenerator.generate(cfg))
      case _                   => Map("timing lpf" -> tc.toLpf, "lpf" -> LpfGenerator.generate(cfg))
    }
  }

  // One per vendor, and the DDR2 build, whose .sdc names its I/O ports itself.
  for (name <- Seq("max1000Sdram", "ae115fbDdr2", "wukongSdram", "colorlightI5Sdram"))
    test(s"$name: every port its constraints name is a port its top has") {
      val cfg = JopTopVerilog.resolvePreset(name, Array(name))
      val ports = topPorts(cfg, name)
      val texts = constraintTexts(name, cfg)
      val stray = for ((file, text) <- texts.toSeq.sortBy(_._1); p <- namedPorts(text).toSeq.sorted
                       if !ports(p)) yield s"$file names $p"
      assert(stray.isEmpty,
        s"$name: constraints name ports the top does not have (it has ${ports.toSeq.sorted.mkString(", ")}):\n" +
          stray.mkString("\n"))
      // And the board clock is constrained, where the design takes one in.
      if (!TimingConstraints.forConfig(cfg).pllClocksFromPhy)
        assert(texts.values.exists(t => t.contains("create_clock") || t.contains("FREQUENCY PORT")), name)
    }

  // ------------------------------------------------------------ the PLL clocks

  private lazy val alteraDesigns: Seq[(String, BoardDesign)] = {
    val presets = JopConfig.getClass.getMethods.toSeq
      .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig])
      .map(m => m.getName -> (m.invoke(JopConfig).asInstanceOf[JopConfig]: BoardDesign))
    val designs = presets ++ Seq[(String, BoardDesign)](
      "ConfigFlashExerciserDesign" -> jop.system.ConfigFlashExerciserDesign,
      "Ddr2ExerciserDesign"        -> jop.system.Ddr2ExerciserDesign,
      "FlashProgrammerDesign"      -> jop.system.FlashProgrammerDesign,
      "SdNativeExerciserDesign"    -> jop.system.SdNativeExerciserDesign,
      "SdSpiExerciserDesign"       -> jop.system.SdSpiExerciserDesign,
      "SdramExerciserDesign"       -> jop.system.SdramExerciserDesign,
      "UartTestDesign"             -> jop.system.UartTestDesign)
    designs.filter(_._2.fpgaFamily.manufacturer == Manufacturer.Altera).sortBy(_._1)
  }

  /** `<instance>|altpll_component|auto_generated|pll1|clk[n]`, or on Cyclone V
    * `...|generic_pll<n+1>~PLL_OUTPUT_COUNTER|divclk`: (instance, n). */
  private def pllOutputOf(clock: String): Option[(String, Int)] = {
    val pll1 = raw"([^|]+)\|altpll_component\|auto_generated\|pll1\|clk\[(\d+)\]".r
    val cv   = raw"([^|]+)\|altpll_component\|auto_generated\|generic_pll(\d+)~PLL_OUTPUT_COUNTER\|divclk".r
    clock match {
      case pll1(inst, n) => Some((inst, n.toInt))
      case cv(inst, n)   => Some((inst, n.toInt - 1))
      case _             => None
    }
  }

  test("every PLL clock an Altera design's .sdc names is an output its own PLL has") {
    // MAX1000, CYC5000 and the EP4CGX150 each among them: until status item
    // 173 every Altera design was named as the EP4CGX150's altpll, outputs
    // 1..3 of an instance called `pll`, whatever its own PLL was.
    val boards = alteraDesigns.map(_._2.assembly.fpgaBoard.name).toSet
    for (b <- Seq("max1000", "cyc5000", "qmtech-ep4cgx150"))
      assert(boards(b), s"no Altera design on $b among ${boards.mkString(", ")}")
    for ((name, d) <- alteraDesigns) {
      val tc = TimingConstraints.forConfig(d)
      val grouped = (tc.asyncGroups ++ tc.isolatedGroups).flatten.filter(_.contains("|"))
      for (clk <- grouped) {
        val (inst, n) = pllOutputOf(clk).getOrElse(fail(s"$name: $clk is not a PLL output this family names"))
        val pll = d.plls.find(_.instance == inst)
          .getOrElse(fail(s"$name: $clk names PLL instance '$inst'; the design's are ${d.plls.map(_.instance).mkString(", ")}"))
        assert(n < pll.outputs.size, s"$name: $clk is output $n of $inst, which has ${pll.outputs.size}")
      }
      // Its system clock is among them: a design that defines a System
      // output has it timed, with the SDRAM's copy beside it.
      for (pll <- d.plls; (o, n) <- pll.outputs.zipWithIndex
           if o.role == PllRole.System || o.role == PllRole.Sdram)
        assert(grouped.exists(c => pllOutputOf(c).contains((pll.instance, n))),
          s"$name: ${pll.instance}'s ${o.role} output ($n) is in no clock group: $grouped")
    }
  }

  // ---------------------------------------------------------- the I/O standard

  /** `c` with its FPGA board changed by `f`. */
  private def onFpgaBoard(c: JopConfig)(f: Board => Board): JopConfig =
    c.copy(assembly = c.assembly.copy(boards = c.assembly.boards.map(b => if (b.hasFpga) f(b) else b)))

  private def xdcStandards(xdc: String): Map[String, String] =
    raw"set_property IOSTANDARD (\S+) \[get_ports \{([^}]+)\}\]".r
      .findAllMatchIn(xdc).map(m => m.group(2) -> m.group(1)).toMap

  test("a Xilinx board's I/O standard reaches every pin of its XDC") {
    val c = onFpgaBoard(JopConfig.wukongSdram)(_.copy(ioStandard = IoStandard.Lvcmos25))
    val stds = xdcStandards(XdcGenerator.generate(c))
    assert(stds.nonEmpty)
    assert(stds.values.toSet == Set("LVCMOS25"), stds)
  }

  test("a per-port I/O standard reaches the XDC, and only that port's pins") {
    val c = onFpgaBoard(JopConfig.wukongSdram)(_.copy(portIoStandards = Map("led" -> IoStandard.Lvcmos18)))
    val stds = xdcStandards(XdcGenerator.generate(c))
    val (led, other) = stds.partition(_._1.startsWith("led["))
    assert(led.nonEmpty && led.values.toSet == Set("LVCMOS18"), stds)
    assert(other.values.toSet == Set("LVCMOS33"), stds)
  }

  test("an Altera board's I/O standard is the project's device-wide standard") {
    val c = onFpgaBoard(JopConfig.max1000Sdram)(_.copy(ioStandard = IoStandard.Lvcmos25))
    val want = """STRATIX_DEVICE_IO_STANDARD "2.5 V""""
    assert(QuartusProject.generate(c, "jop", "max1000Sdram", Seq("max1000Sdram")).contains(want))
    assert(QsfGenerator.generate(c).contains(want))
    // Unchanged where the board says 3.3 V, which every Altera board does.
    assert(QuartusProject.generate(JopConfig.max1000Sdram, "jop", "max1000Sdram", Seq("max1000Sdram"))
      .contains("""STRATIX_DEVICE_IO_STANDARD "3.3-V LVCMOS""""))
  }

  test("a per-port I/O standard reaches the LPF") {
    val c = onFpgaBoard(JopConfig.colorlightI5Sdram)(_.copy(portIoStandards = Map("ser_txd" -> IoStandard.Lvcmos25)))
    val lpf = LpfGenerator.generate(c)
    val txd = lpf.linesIterator.find(_.startsWith("""IOBUF  PORT "ser_txd""""))
    assert(txd.exists(_.contains("IO_TYPE=LVCMOS25")), lpf)
    val rxd = lpf.linesIterator.find(_.startsWith("""IOBUF  PORT "ser_rxd""""))
    assert(rxd.exists(_.contains("IO_TYPE=LVCMOS33")), lpf)
  }

  test("the A-E115FB's per-port standards still reach its project, in Quartus's names") {
    val tcl = QuartusProject.generate(JopConfig.ae115fbDdr2, "jop", "ae115fbDdr2", Seq("ae115fbDdr2"))
    for (port <- Seq("ser_txd", "ser_rxd", "led[0]"))
      assert(tcl.contains(s"""set_instance_assignment -name IO_STANDARD "2.5 V" -to $port"""), s"$port\n$tcl")
  }
}
