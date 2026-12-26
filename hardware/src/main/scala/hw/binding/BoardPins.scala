// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.binding

import scala.collection.mutable.ArrayBuffer

import hw.SystemAssembly

/**
 * A top's ports asked of its board where they are used (status item 220, step
 * 3.6), for a system put together from inside, as a Fiber one is.
 *
 * JopTop lists its requests before it is built, from its configuration. A
 * system whose peripherals connect themselves has no such list, so each asks
 * here and the binding is what was asked: a port cannot be made without its
 * pin, nor a pin constrained without its port. Call it in the top component.
 */
class BoardPins(val assembly: SystemAssembly) {
  private val made = ArrayBuffer[PinBinding]()

  /** Ports on the board device `part`, made in the component that asks. */
  def request(part: String, requests: Seq[PortRequest]): Ports =
    make(Resource.device(assembly, part), requests, PinKind.Device)

  /** Ports on `resource`: a clock's (Resource.clock), or several devices' signals. */
  def make(resource: Resource, requests: Seq[PortRequest], kind: PinKind): Ports = {
    val asked = Request.bind(assembly, resource, requests, kind)
    for (b <- asked; other <- made) {
      require(b.port != other.port, s"${assembly.name}: port ${b.port} is asked for twice")
      require(b.ball != other.ball,
        s"${assembly.name}: port ${b.port} is on ${b.ball}, where port ${other.port} already is")
    }
    made ++= asked
    Request.make(requests)
  }

  /** Every pin asked for so far: what the constraints are written from, once the
    * design is elaborated. */
  def bindings: Seq[PinBinding] = made.toSeq
}
