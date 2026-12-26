// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.binding

import scala.collection.mutable.ArrayBuffer

import spinal.lib.master
import spinal.lib.memory.sdram.sdr.SdramInterface

import hw.{MemoryType, SystemAssembly}
import hw.memory.{SdramDeviceInfo, SdramPorts}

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
    ask(resource, requests, kind)
    Request.make(requests)
  }

  /** The board's SDR SDRAM: its clock's port, and the interface its controller
    * drives. A signal the board ties off at the chip has a port all the same,
    * bound where the board parks it (Board.parkedPins). */
  def sdram(): (spinal.core.Bool, SdramInterface) = {
    val (part, chip) = assembly.memoryDevices.find(_._2.memType == MemoryType.SDRAM_SDR).getOrElse(
      throw new IllegalArgumentException(s"${assembly.name} has no SDR SDRAM"))
    val layout = SdramDeviceInfo.layoutFor(chip)
    val resource = Resource(part.part, part.mapping)
    ask(resource, Seq(SdramPorts.clock), PinKind.SdramClock)
    ask(resource, SdramPorts.signals(layout).map(_._2), PinKind.Sdram, assembly.boards.flatMap(_.parkedPins).toMap)
    (Request.makeBool(SdramPorts.clock), Request.adopt(master(SdramInterface(layout)), SdramPorts.signals(layout)))
  }

  private def ask(resource: Resource, requests: Seq[PortRequest], kind: PinKind,
                  parked: Map[String, String] = Map.empty): Unit = {
    val asked = Request.bind(assembly, resource, requests, kind, parked)
    for (b <- asked; other <- made) {
      require(b.port != other.port, s"${assembly.name}: port ${b.port} is asked for twice")
      require(b.ball != other.ball,
        s"${assembly.name}: port ${b.port} is on ${b.ball}, where port ${other.port} already is")
    }
    made ++= asked
  }

  /** Every pin asked for so far, with the pull and the I/O standard its board
    * states for the port: what the constraints are written from, once the design
    * is elaborated. */
  def bindings: Seq[PinBinding] = made.toSeq.map { b =>
    val board = assembly.portIoStandard(b.port, isReset = b.kind.isInstanceOf[PinKind.Reset])
    require(board.isEmpty || b.ioStandard.isEmpty || board == b.ioStandard,
      s"${assembly.name}: the board gives ${b.port} ${board.get}, the design asks for ${b.ioStandard.get}")
    b.copy(ioStandard = board.orElse(b.ioStandard), pull = assembly.portPull(b.port))
  }
}
