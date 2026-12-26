// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

import scala.jdk.CollectionConverters._

import org.tomlj.{Toml, TomlArray, TomlTable}
import spinal.core.HertzNumber

/**
 * Boards and assemblies as data files (status item 220, step 3.7):
 * `boards/<board>.toml` and `boards/assemblies/<assembly>.toml`, each named by its
 * file. Boards are what is on a PCB, and an assembly the boards plugged together.
 *
 * They are read from the classpath, where the build puts them, so a repository
 * that uses this project as source reads the same files from wherever it runs.
 *
 * A field is named as in its class, in lower case with hyphens, and one left out
 * has its class's default. A key nothing reads is refused, and so is a value of
 * the wrong kind, each with its place in the file. In a device's `pins` an array
 * is a bus: `DQ = ["D25", "D26"]` is DQ0 and DQ1.
 */
object BoardFiles {
  private val root = "boards"

  /** Every board's name, and every assembly's, from the list the build writes
    * beside the files: a classpath cannot be searched. */
  lazy val boardNames: Seq[String] = index.filterNot(_.contains('/'))
  lazy val assemblyNames: Seq[String] = index.collect { case n if n.startsWith("assemblies/") => n.stripPrefix("assemblies/") }
  private lazy val index: Seq[String] = text("index.txt").getOrElse(throw new IllegalStateException(
    s"no $root/index.txt on the classpath: the build puts the board files there")).linesIterator.filter(_.nonEmpty).toSeq

  private val boards = scala.collection.concurrent.TrieMap[String, Board]()
  private val assemblies = scala.collection.concurrent.TrieMap[String, SystemAssembly]()

  def board(name: String): Board = boards.getOrElseUpdate(name, parseBoard(name,
    text(s"$name.toml").getOrElse(unknown("board", name, boardNames))))
  def assembly(name: String): SystemAssembly = assemblies.getOrElseUpdate(name, parseAssembly(name,
    text(s"assemblies/$name.toml").getOrElse(unknown("assembly", name, assemblyNames)), board))

  private def unknown(what: String, name: String, known: Seq[String]) = throw new IllegalArgumentException(
    s"no $what '$name' (known: ${known.mkString(", ")})")
  private def text(file: String): Option[String] =
    Option(getClass.getClassLoader.getResourceAsStream(s"$root/$file")).map { s =>
      try scala.io.Source.fromInputStream(s, "UTF-8").mkString finally s.close()
    }

  // ---- reading ----

  /** A table being read: what is taken from it, so that what is not is refused. */
  private class Table(t: TomlTable, val where: String) {
    private val taken = scala.collection.mutable.Set[String]()
    private def at(key: String) = if (where.isEmpty) key else s"$where.$key"
    def bad(key: String, want: String, got: Any): Nothing =
      throw new IllegalArgumentException(s"${at(key)}: $want, not ${got.getClass.getSimpleName} $got")
    private def get(key: String): Option[Any] = { taken += key; Option(t.get(java.util.List.of(key))) }

    def string(key: String): Option[String] = get(key).map { case s: String => s; case x => bad(key, "a string", x) }
    def bool(key: String): Option[Boolean] = get(key).map { case b: java.lang.Boolean => b.booleanValue; case x => bad(key, "true or false", x) }
    def int(key: String): Option[Int] = get(key).map { case l: java.lang.Long => l.intValue; case x => bad(key, "a whole number", x) }
    def number(key: String): Option[BigDecimal] = get(key).map {
      case l: java.lang.Long => BigDecimal(l.longValue)
      case d: java.lang.Double => BigDecimal(d.toString)
      case x => bad(key, "a number", x)
    }
    def strings(key: String): Option[Seq[String]] = get(key).map {
      case a: TomlArray => (0 until a.size).map(a.get(_) match { case s: String => s; case x => bad(key, "strings", x) })
      case x => bad(key, "an array of strings", x)
    }
    def table(key: String): Option[Table] = get(key).map { case x: TomlTable => new Table(x, at(key)); case x => bad(key, "a table", x) }
    def tables(key: String): Seq[Table] = get(key).toSeq.flatMap {
      case a: TomlArray => (0 until a.size).map(i => a.get(i) match {
        case x: TomlTable => new Table(x, s"${at(key)}[$i]"); case x => bad(key, "tables", x) })
      case x => bad(key, "an array of tables", x)
    }
    /** Its keys in the order they are written: a small Map keeps that order, and
      * the constraint files' lines follow it. */
    def keys: Seq[String] = t.keySet.asScala.toSeq
      .sortBy(k => { val p = t.inputPositionOf(java.util.List.of(k)); (p.line, p.column) })
    def values[T](read: String => T): Map[String, T] = keys.map(k => k -> read(k)).toMap
    def raw(key: String): Any = get(key).get
    def done(): Unit = {
      val left = keys.filterNot(taken)
      require(left.isEmpty, s"${if (where.isEmpty) "" else s"$where: "}nothing reads ${left.mkString(", ")}")
    }
  }

  private def parse[T](what: String, text: String)(read: Table => T): T =
    try {
      val r = Toml.parse(text)
      require(!r.hasErrors, r.errors.asScala.map(_.toString).mkString("; "))
      val t = new Table(r, "")
      val made = read(t)
      t.done()
      made
    } catch { case e: IllegalArgumentException => throw new IllegalArgumentException(s"$root/$what.toml: ${e.getMessage}") }

  /** The board `name`, from its file's text. */
  def parseBoard(name: String, text: String): Board = parse(name, text) { t =>
    val plain = Board(name)
    val clocks = t.table("clocks").toSeq.flatMap(cs => cs.keys.map { n =>
      val c = cs.table(n).get
      val made = BoardClock(n, HertzNumber(c.number("mhz").getOrElse(missing(c, "mhz")) * 1000000), c.string("pin").getOrElse(missing(c, "pin")))
      c.done()
      made
    })
    val connectors = t.table("connectors").map(cs => cs.values { n =>
      val c = cs.table(n).get
      c.keys.map { pin =>
        require(pin.forall(_.isDigit), s"${c.where}: a connector's pin is a number, not '$pin'")
        pin.toInt -> c.string(pin).get
      }.toMap
    })
    Board(
      name = name,
      fpga = t.string("fpga").map(fpga),
      devices = t.tables("devices").map(device),
      connectors = connectors.getOrElse(plain.connectors),
      ledActiveHigh = t.bool("led-active-high").getOrElse(plain.ledActiveHigh),
      resetActiveLow = t.bool("reset-active-low").getOrElse(plain.resetActiveLow),
      ddr3HasCs = t.bool("ddr3-has-cs").getOrElse(plain.ddr3HasCs),
      ioStandard = t.string("io-standard").map(ioStandard).getOrElse(plain.ioStandard),
      reserveNceoAsIo = t.bool("reserve-nceo-as-io").getOrElse(plain.reserveNceoAsIo),
      portIoStandards = strings(t, "port-io-standards").map { case (k, v) => k -> ioStandard(v) },
      extraIpFiles = t.strings("extra-ip-files").getOrElse(plain.extraIpFiles),
      constraintFiles = t.strings("constraint-files").getOrElse(plain.constraintFiles),
      parkedPins = strings(t, "parked-pins"),
      unusedPinsFloat = t.bool("unused-pins-float").getOrElse(plain.unusedPinsFloat),
      portPulls = strings(t, "port-pulls").map { case (k, v) => k -> pull(v) },
      clocks = clocks,
      configVoltage = t.number("config-voltage"))
  }

  private def missing(t: Table, key: String) = throw new IllegalArgumentException(s"${t.where}: $key must be given")
  private def strings(t: Table, key: String): Map[String, String] =
    t.table(key).map(m => m.values(k => m.string(k).get)).getOrElse(Map.empty)

  private def device(t: Table): BoardDevice = {
    val pins = t.table("pins").toSeq.flatMap(p => p.keys.flatMap(k => p.raw(k) match {
      case ball: String => Seq(k -> ball)
      case bus: TomlArray => (0 until bus.size).map(i => s"$k$i" -> (bus.get(i) match {
        case ball: String => ball; case x => p.bad(k, "a bus of pins", x) }))
      case x => p.bad(k, "a pin, or a bus of them", x)
    }))
    val twice = pins.map(_._1).diff(pins.map(_._1).distinct)
    require(twice.isEmpty, s"${t.where}.pins: ${twice.mkString(", ")} given twice")
    val made = BoardDevice(t.string("part").getOrElse(missing(t, "part")), t.string("role"), t.int("count").getOrElse(1), pins.toMap)
    t.done()
    made
  }

  /** The assembly `name`, from its file's text and its boards'. */
  def parseAssembly(name: String, text: String, board: String => Board): SystemAssembly = parse(s"assemblies/$name", text) { t =>
    SystemAssembly(name, t.strings("boards").getOrElse(missing(t, "boards")).map(board),
      connectorMating = strings(t, "mating"), ledBoard = t.string("led-board"))
  }

  /** A part by its ordering code, at one of the grades it is sold in. */
  private lazy val fpgas: Map[String, FpgaDevice] =
    FpgaDevice.all.flatMap(d => d.grades.map(g => d.copy(grade = g))).map(d => d.name -> d).toMap
  private def fpga(code: String): FpgaDevice = fpgas.getOrElse(code, throw new IllegalArgumentException(
    s"fpga: no part '$code' (known: ${fpgas.keys.toSeq.sorted.mkString(", ")})"))
  private val standards = Seq(IoStandard.Lvcmos33, IoStandard.Lvcmos25, IoStandard.Lvcmos18, IoStandard.Tmds33)
  private def ioStandard(name: String): IoStandard = standards.find(_.vivadoName == name).getOrElse(
    throw new IllegalArgumentException(s"no I/O standard '$name' (known: ${standards.map(_.vivadoName).mkString(", ")})"))
  private val pulls = Map("up" -> PortPull.Up, "down" -> PortPull.Down, "keeper" -> PortPull.Keeper, "off" -> PortPull.Off)
  private def pull(name: String): PortPull = pulls.getOrElse(name, throw new IllegalArgumentException(
    s"no pull '$name' (known: ${pulls.keys.toSeq.sorted.mkString(", ")})"))
}
