// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}

/**
 * A constraint file reduced to the facts `ConstraintDriftTest` compares, per
 * PORT: the pin it is placed on, its I/O standard, and the period of a clock
 * created on it (status item 112).
 *
 * `defaultStd` is a Quartus project's device-wide standard
 * (STRATIX_DEVICE_IO_STANDARD), which every port without its own takes.
 * Pins are compared without Quartus's `PIN_` prefix; standards as each
 * toolchain spells them, since both sides of a comparison are one toolchain's.
 */
final case class PortFacts(
  pins: Map[String, String] = Map.empty,
  stds: Map[String, String] = Map.empty,
  clocks: Map[String, BigDecimal] = Map.empty,
  defaultStd: Option[String] = None
) {
  /** The standard `port` is built with: its own, else the device-wide one. */
  def effectiveStd(port: String): Option[String] = stds.get(port).orElse(defaultStd)

  /** Later facts win, as a tool reading the files in this order would. */
  def ++(o: PortFacts): PortFacts =
    PortFacts(pins ++ o.pins, stds ++ o.stds, clocks ++ o.clocks, o.defaultStd.orElse(defaultStd))
}

object PortFacts {

  sealed trait Format
  case object Quartus extends Format   // .qsf, the project Tcl, .sdc
  case object Vivado  extends Format   // .xdc
  case object Nextpnr extends Format   // .lpf
  /** A board document's connector table: `| pin | FPGA | Signal | ... |`
    * rows under one heading, read as Signal -> FPGA ball. */
  final case class DocTable(heading: String) extends Format

  def readRepoFile(path: String): String = {
    val p = Paths.get(path)
    require(Files.exists(p), s"$path not found (the test expects to run from the repo root)")
    new String(Files.readAllBytes(p), StandardCharsets.UTF_8)
  }

  def normPin(p: String): String = p.trim.stripPrefix("\"").stripSuffix("\"").stripPrefix("PIN_")
  private def unquote(s: String): String = s.trim.stripPrefix("\"").stripSuffix("\"")

  def parse(text: String, format: Format): PortFacts = format match {
    case Quartus     => quartus(text)
    case Vivado      => vivado(text)
    case Nextpnr     => nextpnr(text)
    case DocTable(h) => docTable(text, h)
  }

  /** `#` to end of line. No constraint line in these files quotes a `#`. */
  private def uncomment(text: String): String =
    text.linesIterator.map(l => l.indexOf('#') match { case -1 => l; case i => l.substring(0, i) }).mkString("\n")

  private val qsfPin = """set_location_assignment\s+(\S+)\s+-to\s+(\S+)""".r
  private val qsfStd = """set_instance_assignment\s+-name\s+IO_STANDARD\s+("[^"]*"|\S+)\s+-to\s+(\S+)""".r
  private val qsfDefault = """set_global_assignment\s+-name\s+STRATIX_DEVICE_IO_STANDARD\s+("[^"]*"|\S+)""".r
  /** `create_clock ... -period P ... [get_ports {p}]` (SDC and XDC). */
  private val createClock = """create_clock\s+([^\[\n]*)\[get_ports\s+(\{[^}]*\}|[^\]\s]+)\s*\]""".r
  private val period = """-period\s+([0-9.]+)""".r

  private def portList(s: String): Seq[String] =
    s.trim.stripPrefix("{").stripSuffix("}").split("\\s+").toSeq.filter(_.nonEmpty).filterNot(_.contains("*"))

  private def clocksIn(text: String): Map[String, BigDecimal] =
    createClock.findAllMatchIn(text).flatMap { m =>
      period.findFirstMatchIn(m.group(1)).toSeq.flatMap(p => portList(m.group(2)).map(_ -> BigDecimal(p.group(1))))
    }.toMap

  private def quartus(raw: String): PortFacts = {
    val text = uncomment(raw)
    PortFacts(
      pins = qsfPin.findAllMatchIn(text).map(m => unquote(m.group(2)) -> normPin(m.group(1))).toMap,
      stds = qsfStd.findAllMatchIn(text).map(m => unquote(m.group(2)) -> unquote(m.group(1))).toMap,
      clocks = clocksIn(text),
      defaultStd = qsfDefault.findAllMatchIn(text).map(m => unquote(m.group(1))).toSeq.lastOption)
  }

  private val ports = """\[get_ports\s+(\{[^}]*\}|[^\]\s]+)\s*\]"""
  private val xdcPin = ("""set_property\s+PACKAGE_PIN\s+(\S+)\s+""" + ports).r
  private val xdcStd = ("""set_property\s+IOSTANDARD\s+(\S+)\s+""" + ports).r
  private val xdcDict = ("""set_property\s+-dict\s+\{([^}]*)\}\s+""" + ports).r

  private def vivado(raw: String): PortFacts = {
    val text = uncomment(raw)
    var pins = Map.empty[String, String]
    var stds = Map.empty[String, String]
    // In file order, so a later statement wins as it does in Vivado.
    val stmts = (xdcPin.findAllMatchIn(text).map(m => (m.start, "pin", m.group(1), m.group(2))) ++
      xdcStd.findAllMatchIn(text).map(m => (m.start, "std", m.group(1), m.group(2))) ++
      xdcDict.findAllMatchIn(text).flatMap { m =>
        val kv = m.group(1).trim.split("\\s+").grouped(2).collect { case Array(k, v) => k -> v }.toMap
        kv.get("PACKAGE_PIN").map(p => (m.start, "pin", p, m.group(2))).toSeq ++
          kv.get("IOSTANDARD").map(s => (m.start, "std", s, m.group(2))).toSeq
      }).toSeq.sortBy(_._1)
    for ((_, kind, v, ps) <- stmts; p <- portList(ps))
      if (kind == "pin") pins += p -> normPin(v) else stds += p -> v
    PortFacts(pins, stds, clocksIn(text))
  }

  private val lpfLocate = """LOCATE\s+COMP\s+"([^"]+)"\s+SITE\s+"([^"]+)"""".r
  private val lpfIobuf = """IOBUF\s+PORT\s+"([^"]+)"([^;]*);""".r
  private val lpfIoType = """IO_TYPE=(\S+)""".r
  private val lpfFreq = """FREQUENCY\s+PORT\s+"([^"]+)"\s+([0-9.]+)\s*MHZ""".r

  private def nextpnr(raw: String): PortFacts = {
    val text = uncomment(raw)
    PortFacts(
      pins = lpfLocate.findAllMatchIn(text).map(m => m.group(1) -> m.group(2)).toMap,
      stds = lpfIobuf.findAllMatchIn(text).flatMap(m =>
        lpfIoType.findFirstMatchIn(m.group(2)).map(t => m.group(1) -> t.group(1))).toMap,
      clocks = lpfFreq.findAllMatchIn(text).map(m =>
        m.group(1) -> (BigDecimal(1000) / BigDecimal(m.group(2))).setScale(3, BigDecimal.RoundingMode.HALF_UP)).toMap)
  }

  private val ball = """[A-Z]{1,2}[0-9]{1,2}""".r

  private def docTable(text: String, heading: String): PortFacts = {
    val lines = text.linesIterator.toVector
    val start = lines.indexWhere(_.trim == heading)
    require(start >= 0, s"heading '$heading' not found")
    val level = heading.takeWhile(_ == '#').length
    val body = lines.drop(start + 1).takeWhile(l => !l.matches(s"^#{1,$level} .*"))
    val pins = for {
      row <- body if row.trim.startsWith("|")
      cells = row.trim.stripPrefix("|").stripSuffix("|").split("\\|", -1).map(_.trim).toSeq
      Seq(_, fpga, signal) <- cells.grouped(3).toSeq
      if ball.pattern.matcher(fpga).matches && signal.nonEmpty && signal != "—"
    } yield signal -> fpga
    PortFacts(pins = pins.toMap)
  }
}
