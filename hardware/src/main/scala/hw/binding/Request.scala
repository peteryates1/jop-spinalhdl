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
 * One port a design asks of a board device: the device's own name for the
 * signal (`TXD`), the top-level port that carries it (`ser_txd`), and its
 * direction. The design's naming policy writes these; the board says where
 * each signal is.
 */
case class PortRequest(signal: String, port: String, dir: PortDir)

/**
 * Asking a board for a device's signals (status item 216, the binding,
 * step 3; docs/status/item-216.md).
 *
 * The same requests serve both halves of a build. The top makes its ports
 * from them (`make`), and the constraint generators bind them to balls
 * (`bind`). A port and its pin therefore have one name, written once.
 * Binding needs no elaboration, so the generators still run without one.
 */
object Request {

  /**
   * Each request bound to the ball the board device `part` wires its signal
   * to, resolved through `assembly`: on a module + base board, a connector
   * reference becomes the module's ball.
   *
   * A request the board cannot meet is refused, not dropped. A port without
   * a pin is left for the tool to place, and the constraints would say
   * nothing about it.
   */
  def bind(assembly: SystemAssembly, part: String, requests: Seq[PortRequest], kind: PinKind): Seq[PinBinding] = {
    val device = assembly.findDevice(part).getOrElse(
      throw new IllegalArgumentException(s"${assembly.name} has no device $part"))
    requests.map { r =>
      val ref = device.mapping.getOrElse(r.signal, throw new IllegalArgumentException(
        s"${assembly.name}: $part wires no ${r.signal}, the signal port ${r.port} carries"))
      val ball = assembly.resolvePin(ref).getOrElse(throw new IllegalArgumentException(
        s"${assembly.name}: $part's ${r.signal} is on $ref, which reaches no FPGA ball"))
      PinBinding(r.port, ball, kind)
    }
  }

  /**
   * The requested ports, made in request order, each named as its request
   * says. A module's port order is its ports' creation order, so a top that
   * calls this where it used to declare the ports keeps its port order.
   * Call it inside the component that owns the ports.
   */
  def make(requests: Seq[PortRequest]): Ports =
    new Ports(requests.map { r =>
      val port = r.dir match {
        case PortDir.In  => in(Bool())
        case PortDir.Out => out(Bool())
      }
      r.signal -> port.setName(r.port)
    }.toMap)
}

/**
 * The ports `Request.make` made, by the board's signal name. It is a plain
 * class, not a collection, so a Bundle that holds one does not take the
 * ports as its fields. The top names the ones it wires.
 */
final class Ports private[binding] (bySignal: Map[String, Bool]) {
  def apply(signal: String): Bool = bySignal.getOrElse(signal,
    throw new NoSuchElementException(s"no port was requested for $signal; requested: ${bySignal.keys.mkString(", ")}"))
}
