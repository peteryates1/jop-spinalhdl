// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.SystemAssembly
import spinal.core._

/** A top-level port's direction, from the FPGA's side. */
sealed trait PortDir
object PortDir {
  case object In extends PortDir
  case object Out extends PortDir
}

/**
 * One top-level port a design asks of a board: its name, its direction, and
 * the board's signal on each of its bits. The design's naming policy writes
 * these; the board says where each signal is.
 *
 * A bus is a `Bits` port whose bit i carries `signals(i)` and binds as
 * `port[i]`, even when it is one bit wide: a board with one LED still has a
 * `led` vector. Otherwise the port is a `Bool` carrying one signal.
 */
case class PortRequest(port: String, dir: PortDir, signals: Seq[String], bus: Boolean) {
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
   * say nothing about it.
   */
  def bind(assembly: SystemAssembly, resource: Resource, requests: Seq[PortRequest], kind: PinKind): Seq[PinBinding] =
    for (r <- requests; (bit, signal) <- r.bits) yield {
      val ref = resource.mapping.getOrElse(signal, throw new IllegalArgumentException(
        s"${assembly.name}: ${resource.name} wires no $signal, the signal port $bit carries"))
      val ball = assembly.resolvePin(ref).getOrElse(throw new IllegalArgumentException(
        s"${assembly.name}: ${resource.name}'s $signal is on $ref, which reaches no FPGA ball"))
      PinBinding(bit, ball, kind)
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
        case (PortDir.In, false)  => in(Bool())
        case (PortDir.Out, false) => out(Bool())
        case (PortDir.In, true)   => in(Bits(r.width bits))
        case (PortDir.Out, true)  => out(Bits(r.width bits))
      }
      r -> port.setName(r.port)
    })

  /** One bus, made as `make` makes it. */
  def makeBits(r: PortRequest): Bits = make(Seq(r)).bits(r.port)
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

  /** The bus port named `port`. */
  def bits(port: String): Bits =
    made.collectFirst { case (r, b: Bits) if r.port == port => b }.getOrElse(
      throw new NoSuchElementException(s"no bus port $port was requested; requested: ${made.map(_._1.port).mkString(", ")}"))
}
