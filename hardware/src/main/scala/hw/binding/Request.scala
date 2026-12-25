// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{BoardClock, IoStandard, PortPull, SystemAssembly}
import spinal.core._
import spinal.lib.io.{TriState, TriStateArray}
import spinal.lib.master

/** A top-level port's direction, from the FPGA's side. An InOut port is made
  * as a tri-state, which the top's InOutWrapper turns into an inout; an Analog
  * port is a raw inout the design drives itself (`inout(Analog(...))`). */
sealed trait PortDir
object PortDir {
  case object In extends PortDir
  case object Out extends PortDir
  case object InOut extends PortDir
  case object Analog extends PortDir
}

/**
 * One top-level port a design asks of a board: its name, its direction, and
 * the board's signal on each of its bits. The design's naming policy writes
 * these; the board says where each signal is.
 *
 * A bus is a `Bits` port whose bit i carries `signals(i)` and binds as
 * `port[i]`, even when it is one bit wide: a board with one LED still has a
 * `led` vector. Otherwise the port is a `Bool` carrying one signal.
 *
 * `drive` (mA), `defaultPull` and `ioStandard` are the design's electrical
 * choices for the port, carried onto its records (PinBinding): a standard the
 * signalling needs, such as TMDS_33 on an HDMI pair.
 *
 * A tri-state Bool binds as `port`, though InOutWrapper makes it an
 * `inout [0:0]`: Quartus places `-to sd_cmd` and `-to sd_cmd[0]` on the same
 * ball, and Vivado and nextpnr take the bare name too (status item 216:
 * identical Quartus pin reports for the SD exerciser both ways, 2026-12-25).
 */
case class PortRequest(port: String, dir: PortDir, signals: Seq[String], bus: Boolean,
                       drive: Option[Int] = None, defaultPull: Option[PortPull] = None,
                       ioStandard: Option[IoStandard] = None) {
  require(signals.nonEmpty, s"$port: a port carries at least one signal")
  require(bus || signals.size == 1, s"$port: a port that is not a bus carries one signal, not ${signals.size}")

  def width: Int = signals.size

  /** Each port bit, as the constraint files name it, with the board signal
    * on it: the port itself, or bit i of a bus as `port[i]`. */
  def bits: Seq[(String, String)] =
    if (bus) signals.zipWithIndex.map { case (s, i) => s"$port[$i]" -> s }
    else Seq(port -> signals.head)
}

object PortRequest {
  /** A `Bool` port carrying one board signal. */
  def bool(signal: String, port: String, dir: PortDir): PortRequest =
    PortRequest(port, dir, Seq(signal), bus = false)

  /** A `Bits` port, bit i carrying `signals(i)`. */
  def bus(port: String, dir: PortDir, signals: Seq[String]): PortRequest =
    PortRequest(port, dir, signals, bus = true)
}

/**
 * Signals a board offers a design, and the pin each is on: a ball, or a
 * connector pin the assembly resolves to one. It is one device's, or several
 * merged -- the assembly's status LEDs (`SystemAssembly.ledMapping`).
 */
case class Resource(name: String, mapping: Map[String, String])

object Resource {
  /** A board clock: its one signal, named as the clock, on its pin. */
  def clock(c: BoardClock): Resource = Resource(s"clock ${c.name}", Map(c.name -> c.pin))

  /** The board device `part`, the first of that part on the assembly's boards. */
  def device(assembly: SystemAssembly, part: String): Resource =
    Resource(part, assembly.findDevice(part).getOrElse(
      throw new IllegalArgumentException(s"${assembly.name} has no device $part")).mapping)
}

/**
 * Asking a board for signals (status item 216, the binding, step 3;
 * docs/status/item-216.md).
 *
 * The same requests serve both halves of a build. The top makes its ports
 * from them (`make`), and the constraint generators bind them to balls
 * (`bind`). A port and its pin therefore have one name, written once.
 * Binding needs no elaboration, so the generators still run without one.
 */
object Request {

  /**
   * Each port bit bound to the ball its signal is on, resolved through
   * `assembly`: on a module + base board, a connector reference becomes the
   * module's ball.
   *
   * A request the board cannot meet is refused, not dropped. A port bit
   * without a pin is left for the tool to place, and the constraints would
   * say nothing about it. The one exception is a bit the board PARKS
   * (`parked`, port bit -> pin; Board.parkedPins): a port the design has
   * but the board does not wire, bound to a free ball as kind Parked.
   */
  def bind(assembly: SystemAssembly, resource: Resource, requests: Seq[PortRequest], kind: PinKind,
           parked: Map[String, String] = Map.empty): Seq[PinBinding] =
    for (r <- requests; (bit, signal) <- r.bits) yield {
      def ballOf(ref: String, what: String) = assembly.resolvePin(ref).getOrElse(throw new IllegalArgumentException(
        s"${assembly.name}: $what is on $ref, which reaches no FPGA ball"))
      resource.mapping.get(signal) match {
        case Some(ref) => PinBinding(bit, ballOf(ref, s"${resource.name}'s $signal"), kind,
          ioStandard = r.ioStandard, drive = r.drive, defaultPull = r.defaultPull)
        case None => parked.get(bit) match {
          case Some(ref) => PinBinding(bit, ballOf(ref, s"parked port $bit"), PinKind.Parked,
            ioStandard = r.ioStandard, drive = r.drive, defaultPull = r.defaultPull)
          case None => throw new IllegalArgumentException(
            s"${assembly.name}: ${resource.name} wires no $signal, the signal port $bit carries")
        }
      }
    }

  /** `bind` on the board device `part`. */
  def bind(assembly: SystemAssembly, part: String, requests: Seq[PortRequest], kind: PinKind): Seq[PinBinding] =
    bind(assembly, Resource.device(assembly, part), requests, kind)

  /**
   * The requested ports, made in request order, each named as its request
   * says. A module's port order is its ports' creation order, so a top that
   * calls this where it used to declare the ports keeps its port order.
   * Call it inside the component that owns the ports.
   */
  def make(requests: Seq[PortRequest]): Ports =
    new Ports(requests.map { r =>
      val port: Data = (r.dir, r.bus) match {
        case (PortDir.In, false)    => in(Bool())
        case (PortDir.Out, false)   => out(Bool())
        case (PortDir.InOut, false) => master(TriState(Bool()))
        case (PortDir.Analog, false) => inout(spinal.core.Analog(Bool()))
        case (PortDir.In, true)     => in(Bits(r.width bits))
        case (PortDir.Out, true)    => out(Bits(r.width bits))
        case (PortDir.InOut, true)  => master(TriState(Bits(r.width bits)))
        case (PortDir.Analog, true) => inout(spinal.core.Analog(Bits(r.width bits)))
      }
      r -> port.setName(r.port)
    })

  /** One bus, made as `make` makes it. */
  def makeBits(r: PortRequest): Bits = make(Seq(r)).bits(r.port)

  /** One `Bool` port, made as `make` makes it. */
  def makeBool(r: PortRequest): Bool = make(Seq(r))(r.signals.head)

  /**
   * Name the ports of `bundle` -- an interface a library defines, which its
   * users connect to as one (spinal.lib's SdramInterface) -- as the requests
   * say. Each (field, request) names the bundle's element `field`.
   *
   * The bundle keeps its own structure, so the requests must describe it.
   * Each element's direction, width and shape (Bool, Bits or tri-state) must
   * be its request's, and every element must have one; anything else is
   * refused. Call it where the bundle is declared, in its direction.
   */
  def adopt[T <: Bundle](bundle: T, fields: Seq[(String, PortRequest)]): T = {
    val elements = bundle.elements.toMap
    val unnamed = elements.keySet -- fields.map(_._1)
    require(unnamed.isEmpty, s"${bundle.getClass.getSimpleName}: no request names ${unnamed.toSeq.sorted.mkString(", ")}")
    for ((field, r) <- fields) {
      val d = elements.getOrElse(field, throw new IllegalArgumentException(
        s"${bundle.getClass.getSimpleName} has no field $field for ${r.port}"))
      val (dir, width, bus) = d match {
        case t: TriState[_]   => (PortDir.InOut, widthOf(t.write), t.write.isInstanceOf[BitVector])
        case t: TriStateArray => (PortDir.InOut, t.width, true)
        case b: BaseType      =>
          (if (b.isInOut) PortDir.Analog else if (b.isInput) PortDir.In else PortDir.Out, widthOf(b), b.isInstanceOf[BitVector])
        case other => throw new IllegalArgumentException(s"$field: a ${other.getClass.getSimpleName} is no port a request describes")
      }
      require(dir == r.dir && width == r.width && bus == r.bus,
        s"${r.port}: the bundle's $field is ${if (bus) s"a $width-bit bus" else "one bit"} $dir, " +
          s"the request ${if (r.bus) s"a ${r.width}-bit bus" else "one bit"} ${r.dir}")
      d.setName(r.port)
    }
    bundle
  }
}

/**
 * The ports `Request.make` made. It is a plain class, not a collection, so a
 * Bundle that holds one does not take the ports as its fields. The top names
 * the ones it wires.
 */
final class Ports private[binding] (made: Seq[(PortRequest, Data)]) {
  /** The `Bool` port carrying board signal `signal`. */
  def apply(signal: String): Bool =
    made.collectFirst { case (r, b: Bool) if !r.bus && r.signals.head == signal => b }.getOrElse(
      throw new NoSuchElementException(s"no single-signal port was requested for $signal; " +
        s"requested: ${made.map(_._1.port).mkString(", ")}"))

  /** The tri-state `Bool` port carrying board signal `signal`. */
  def triState(signal: String): TriState[Bool] =
    made.collectFirst { case (r, t: TriState[_]) if !r.bus && r.signals.head == signal => t.asInstanceOf[TriState[Bool]] }
      .getOrElse(throw new NoSuchElementException(s"no tri-state port was requested for $signal; " +
        s"requested: ${made.map(_._1.port).mkString(", ")}"))

  /** The bus port named `port`. */
  def bits(port: String): Bits =
    made.collectFirst { case (r, b: Bits) if r.port == port => b }.getOrElse(
      throw new NoSuchElementException(s"no bus port $port was requested; requested: ${made.map(_._1.port).mkString(", ")}"))

  /** Every port, by its name: for a top that wires ports by name. */
  def byPort: Map[String, Data] = ordered.toMap

  /** Every port with its name, in request order. */
  def ordered: Seq[(String, Data)] = made.map { case (r, d) => r.port -> d }
}
