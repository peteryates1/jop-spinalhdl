// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{FpgaDevice, IoStandard, Manufacturer, SystemAssembly}

/** One section of an XDC, as the design lays it out: its comment lines, its
  * records' pins in the design's order, and its own Vivado lines after them. */
case class XdcSection(comment: Seq[String], pins: Seq[PinBinding], lines: Seq[XdcLine] = Nil,
                      blankAfter: Boolean = true)

/**
 * A Vivado constraint file (status item 216, step 4.4). The design gives its
 * header and its sections in order -- which pins go together, under what
 * comment, with what timing after them is the design's layout. This adds the
 * boards' internal pulls (Board.portPulls, carried by the records) and the
 * configuration settings, from the FPGA board. It knows Vivado's syntax and no
 * design's port names.
 */
object Xdc {
  /** `compress` is the design's choice of a compressed bitstream
    * (BITSTREAM.GENERAL.COMPRESS TRUE). */
  def render(header: Seq[String], sections: Seq[XdcSection], assembly: SystemAssembly,
             fpga: FpgaDevice, design: String, compress: Boolean): String = {
    require(fpga.family.manufacturer == Manufacturer.Xilinx,
      s"Vivado constraints are for Xilinx parts; $design is on ${fpga.name} (${fpga.family.manufacturer})")
    val sb = new StringBuilder
    header.foreach(h => sb.append(s"# $h\n"))
    sb.append("\n")
    val placed = sections.flatMap(_.pins)
    val defaultStd = assembly.fpgaBoard.ioStandard
    for (s <- sections) {
      s.comment.foreach(c => sb.append(s"# $c\n"))
      s.pins.foreach(b => sb.append(pin(b, defaultStd)))
      sb.append(XdcLine.render(s.lines, fpga, port => placed.find(_.port == port).map(_.ball), design))
      if (s.blankAfter) sb.append("\n")
    }
    // Internal pulls for inputs the board leaves floating -- Board.portPulls,
    // carried by the records. Only for ports this file places: a pull on a
    // port the design lacks is an unread Vivado warning.
    val pulls = placed.flatMap(b => b.pull.map(b.port -> _))
    if (pulls.nonEmpty) {
      sb.append("# Internal pulls -- see Board.portPulls\n")
      pulls.sortBy(_._1).foreach { case (port, pull) =>
        sb.append(s"set_property PULLTYPE ${pull.vivadoName} [get_ports {$port}]\n")
      }
      sb.append("\n")
    }
    val v = assembly.fpgaBoard.configVoltage.getOrElse(throw new IllegalArgumentException(
      s"$design: ${assembly.fpgaBoard.name} states no configuration-bank voltage (Board.configVoltage), " +
        "which Vivado's CFGBVS and CONFIG_VOLTAGE need"))
    sb.append("# Configuration\n")
    sb.append(s"set_property CFGBVS ${if (v >= BigDecimal("2.5")) "VCCO" else "GND"} [current_design]\n")
    sb.append(s"set_property CONFIG_VOLTAGE $v [current_design]\n")
    if (compress) sb.append("set_property BITSTREAM.GENERAL.COMPRESS TRUE [current_design]\n")
    // Vivado pulls unused pins DOWN by default. Where another chip drives
    // FPGA balls the design does not use, that pull fights it -- see
    // Board.unusedPinsFloat.
    if (assembly.boards.exists(_.unusedPinsFloat))
      sb.append("set_property BITSTREAM.CONFIG.UNUSEDPIN PULLNONE [current_design]\n")
    sb.toString
  }

  /** PACKAGE_PIN + IOSTANDARD for one record: its standard, else the FPGA
    * board's default. */
  def pin(b: PinBinding, defaultStd: IoStandard): String = {
    val std = b.ioStandard.getOrElse(defaultStd)
    s"set_property PACKAGE_PIN ${b.ball} [get_ports {${b.port}}]\n" +
      s"set_property IOSTANDARD ${std.nameFor(Manufacturer.Xilinx)} [get_ports {${b.port}}]\n"
  }
}
