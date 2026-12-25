// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.{IoStandard, Manufacturer, PortPull}
import hw.binding.PinBinding
import jop.generate.{BuildLayout, LpfGenerator, PinResolver, QuartusProject, XdcGenerator}
import org.scalatest.funsuite.AnyFunSuite

/**
 * `PinResolver.bindings` is every pin the generators write, and nothing else
 * (status item 216, the binding, step 1). For each preset with constraints and
 * each standalone design, the port -> ball pairs in its rendered constraint
 * files equal its bindings exactly. The records can then become the single
 * source the generators render from (step 2) without changing one byte.
 *
 * A ball is compared without Quartus's `PIN_` prefix: the board data writes it
 * both ways, and QsfGenerator normalises it.
 *
 * PROVED RED 2026-12-25, both ways:
 *  - `bindings` as an empty stub: 61 of 62 tests failed, "pinned but not
 *    bound"; only the each-port-once test passed, vacuously.
 *  - one LED bound beyond the design's `ledCount`: 19 presets failed, "bound
 *    but not pinned: led[2]".
 * The first full version missed the parked pins (`Board.parkedPins`), which
 * XdcGenerator and LpfGenerator add: the six Colorlight presets failed on
 * sdram_CKE, sdram_CSn and sdram_DQM[0-3] until `bindings` took them too.
 *
 * Step 2's three tests (below) hand each generator records the board does not
 * give. PROVED RED 2026-12-25 with each generator's record-taking entry point
 * ignoring its records: all three failed (the first design, wukongAuMatch,
 * kept its own balls, LVCMOS33 where the records said LVCMOS18, and no pull
 * where they said KEEPER).
 */
class PinBindingTest extends AnyFunSuite {

  private val xdcPin = """set_property PACKAGE_PIN (\S+) \[get_ports \{([^}]+)\}\]""".r
  private val qsfPin = """set_location_assignment (\S+) -to (\S+)""".r
  private val lpfPin = """LOCATE COMP "([^"]+)" SITE "([^"]+)"""".r

  private def bare(ball: String) = ball.stripPrefix("PIN_")

  /** port -> ball, from every pin line of the rendered files. */
  def generatedPins(files: Seq[(String, String)]): Map[String, String] =
    files.flatMap { case (_, body) =>
      xdcPin.findAllMatchIn(body).map(m => m.group(2) -> bare(m.group(1))).toSeq ++
        qsfPin.findAllMatchIn(body).map(m => m.group(2) -> bare(m.group(1))).toSeq ++
        lpfPin.findAllMatchIn(body).map(m => m.group(1) -> bare(m.group(2))).toSeq
    }.toMap

  def boundPins(design: BoardDesign): Map[String, String] =
    PinResolver.bindings(design).map(b => b.port -> bare(b.ball)).toMap

  private def compare(name: String, generated: Map[String, String], bound: Map[String, String]): Unit = {
    val missing = (generated.keySet -- bound.keySet).toSeq.sorted
    val extra = (bound.keySet -- generated.keySet).toSeq.sorted
    val moved = (generated.keySet & bound.keySet).filter(p => generated(p) != bound(p)).toSeq.sorted
    assert(missing.isEmpty && extra.isEmpty && moved.isEmpty,
      s"\n  $name: pinned but not bound: ${missing.mkString(" ")}" +
        s"\n  bound but not pinned: ${extra.mkString(" ")}" +
        s"\n  on another ball: ${moved.map(p => s"$p ${generated(p)}/${bound(p)}").mkString(" ")}")
  }

  for (name <- ConstraintSnapshots.snapshotted) {
    test(s"$name: the bindings are the generated pins") {
      compare(name, generatedPins(ConstraintSnapshots.render(name)), boundPins(ConstraintSnapshots.resolve(name)))
    }
  }

  for (b <- StandaloneConstraintSnapshots.builds) {
    test(s"standalone ${b.cfgName}: the bindings are the generated pins") {
      compare(b.cfgName, generatedPins(StandaloneConstraintSnapshots.render(b)),
        boundPins(StandaloneConstraintSnapshots.design(b)))
    }
  }

  test("the records name each port once") {
    for (name <- ConstraintSnapshots.snapshotted) {
      val ports = PinResolver.bindings(ConstraintSnapshots.resolve(name)).map(_.port)
      assert(ports.distinct.size == ports.size, s"$name binds ${ports.diff(ports.distinct).mkString(" ")} twice")
    }
  }

  // ------------------------------------------------ the generators read them
  //
  // Step 2: each generator renders the records it is GIVEN. Handed records
  // that differ from the board's -- every ball moved one record on, every
  // port on another I/O standard, every port pulled -- its output must follow
  // them, pin for pin. A generator that still asked the board for any pin
  // would show that pin's own ball, standard or pull.

  /** Every design with constraints: (name, design, Quartus revision). */
  private lazy val designs: Seq[(String, BoardDesign, String)] =
    ConstraintSnapshots.snapshotted.map(n => (n, ConstraintSnapshots.resolve(n): BoardDesign, "jop")) ++
      StandaloneConstraintSnapshots.builds.map(b =>
        (b.cfgName, StandaloneConstraintSnapshots.design(b), b.revision))

  private def renderWith(name: String, design: BoardDesign, revision: String, pins: Seq[PinBinding]): String =
    design.fpgaFamily.manufacturer match {
      case Manufacturer.Altera => QuartusProject.generate(design, revision, name, Seq.empty, BuildLayout.default, pins)
      case Manufacturer.Xilinx => XdcGenerator.generate(design, pins)
      case _                   => LpfGenerator.generate(design, pins)
    }

  private val xdcStd = """set_property IOSTANDARD (\S+) \[get_ports \{([^}]+)\}\]""".r
  private val xdcPull = """set_property PULLTYPE (\S+) \[get_ports \{([^}]+)\}\]""".r
  private val qsfStd = """set_instance_assignment -name IO_STANDARD "([^"]+)" -to (\S+)""".r
  private val lpfBuf = """IOBUF  PORT "([^"]+)" ([^;]*);""".r
  private def lpfAttr(attrs: String, name: String): Option[String] =
    attrs.split(" ").find(_.startsWith(name + "=")).map(_.drop(name.length + 1))

  /** port -> I/O standard as the rendered file names it. */
  private def renderedStandards(m: Manufacturer, text: String): Map[String, String] = m match {
    case Manufacturer.Altera => qsfStd.findAllMatchIn(text).map(x => x.group(2) -> x.group(1)).toMap
    case Manufacturer.Xilinx => xdcStd.findAllMatchIn(text).map(x => x.group(2) -> x.group(1)).toMap
    case _ => lpfBuf.findAllMatchIn(text).flatMap(x => lpfAttr(x.group(2), "IO_TYPE").map(x.group(1) -> _)).toMap
  }

  /** port -> pull as the rendered file names it. */
  private def renderedPulls(m: Manufacturer, text: String): Map[String, String] = m match {
    case Manufacturer.Xilinx => xdcPull.findAllMatchIn(text).map(x => x.group(2) -> x.group(1)).toMap
    case _ => lpfBuf.findAllMatchIn(text).flatMap(x => lpfAttr(x.group(2), "PULLMODE").map(x.group(1) -> _)).toMap
  }

  test("each generator renders the balls it is given") {
    for ((name, design, rev) <- designs) {
      val pins = PinResolver.bindings(design)
      val balls = pins.map(_.ball)
      val moved = pins.zip(balls.tail :+ balls.head).map { case (b, ball) => b.copy(ball = ball) }
      compare(s"$name, every ball moved one record on",
        generatedPins(Seq("f" -> renderWith(name, design, rev, moved))), moved.map(b => b.port -> bare(b.ball)).toMap)
    }
  }

  test("each generator renders the I/O standards it is given") {
    for ((name, design, rev) <- designs) {
      val m = design.fpgaFamily.manufacturer
      val other = if (PinResolver.defaultIoStandard(design) == IoStandard.Lvcmos18) IoStandard.Lvcmos25 else IoStandard.Lvcmos18
      val pins = PinResolver.bindings(design).map(_.copy(ioStandard = Some(other)))
      val rendered = renderedStandards(m, renderWith(name, design, rev, pins))
      assert(rendered == pins.map(_.port -> other.nameFor(m)).toMap,
        s"$name: every port on ${other.nameFor(m)}, but the file says ${rendered.filter(_._2 != other.nameFor(m))}" +
          s", and leaves out ${pins.map(_.port).filterNot(rendered.contains).mkString(" ")}")
    }
  }

  test("each generator renders the pulls it is given, and Quartus refuses one") {
    for ((name, design, rev) <- designs) {
      val m = design.fpgaFamily.manufacturer
      val pins = PinResolver.bindings(design).map(_.copy(pull = Some(PortPull.Keeper)))
      if (m == Manufacturer.Altera) {
        val e = intercept[IllegalArgumentException](renderWith(name, design, rev, pins))
        assert(e.getMessage.contains("pull"), s"$name: refused, but for another reason: ${e.getMessage}")
      } else {
        val want = if (m == Manufacturer.Xilinx) PortPull.Keeper.vivadoName else PortPull.Keeper.lpfName
        val rendered = renderedPulls(m, renderWith(name, design, rev, pins))
        assert(rendered == pins.map(_.port -> want).toMap,
          s"$name: every port pulled $want, but the file says ${rendered.filter(_._2 != want)}" +
            s", and leaves out ${pins.map(_.port).filterNot(rendered.contains).mkString(" ")}")
      }
    }
  }

  // Step 4.2: drive and the default pull are the design's, carried by the
  // records; the LPF renders what it is given, not a rule on port names.
  test("the LPF renders the drive and default pull it is given") {
    val lattice = designs.filter(_._2.fpgaFamily.manufacturer == Manufacturer.Lattice)
    assert(lattice.nonEmpty, "no Lattice design to render")
    for ((name, design, rev) <- lattice) {
      val pins = PinResolver.bindings(design)
        .map(_.copy(pull = None, drive = Some(12), defaultPull = Some(PortPull.Down)))
      val bufs = lpfBuf.findAllMatchIn(renderWith(name, design, rev, pins)).map(m => m.group(1) -> m.group(2)).toMap
      assert(bufs.keySet == pins.map(_.port).toSet, s"$name: IOBUF ports differ from the records")
      for ((port, attrs) <- bufs) {
        assert(lpfAttr(attrs, "DRIVE").contains("12"), s"$name: $port drives ${lpfAttr(attrs, "DRIVE")}, not 12 mA")
        assert(lpfAttr(attrs, "PULLMODE").contains("DOWN"), s"$name: $port pulls ${lpfAttr(attrs, "PULLMODE")}, not DOWN")
      }
    }
  }
}
