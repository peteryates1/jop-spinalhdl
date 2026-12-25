// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{FpgaDevice, IoStandard, Manufacturer}

/** One section of an LPF, as the design lays it out: its comment lines and
  * its records, in the design's order. */
case class LpfSection(comment: Seq[String], pins: Seq[PinBinding])

/**
 * A nextpnr constraint file for an ECP5 (status item 216, step 4.4): the
 * design's header, its timing (TimingModel.toLpf), then its sections. Each
 * record is a LOCATE and an IOBUF: its pull -- the board's, else the design's
 * default -- its standard, and its drive. It knows the LPF's syntax and no
 * design's port names.
 */
object Lpf {
  def render(header: Seq[String], timing: TimingModel, sections: Seq[LpfSection],
             fpga: FpgaDevice, defaultStd: IoStandard, design: String): String = {
    require(fpga.family.manufacturer == Manufacturer.Lattice,
      s"nextpnr constraints are for Lattice parts; $design is on ${fpga.name} (${fpga.family.manufacturer})")
    val sb = new StringBuilder
    header.foreach(h => sb.append(s"# $h\n"))
    sb.append("\n")
    sb.append(timing.toLpf)
    sb.append("\n")
    for (s <- sections) {
      s.comment.foreach(c => sb.append(s"# $c\n"))
      s.pins.foreach(b => sb.append(place(b, defaultStd)))
      sb.append("\n")
    }
    sb.toString
  }

  /** LOCATE and IOBUF for one record. */
  def place(b: PinBinding, defaultStd: IoStandard): String = {
    val attrs = b.pull.orElse(b.defaultPull).map(p => s"PULLMODE=${p.lpfName}").toSeq ++
      Seq(s"IO_TYPE=${b.ioStandard.getOrElse(defaultStd).nameFor(Manufacturer.Lattice)}") ++
      b.drive.map(d => s"DRIVE=$d").toSeq
    s"""LOCATE COMP "${b.port}" SITE "${b.ball}";\n""" +
      s"""IOBUF  PORT "${b.port}" ${attrs.mkString(" ")};\n"""
  }
}
