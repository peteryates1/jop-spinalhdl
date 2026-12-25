// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package thirdparty.gpio

import spinal.core._
import hw.Manufacturer
import hw.binding.{PortDir, PortRequest}
import jop.config.{DeviceParam, DeviceType, JopCoreConfig}
import jop.io.{DeviceClockDomains, DeviceContext, DeviceTopWiring, HasBusIo, TopWiringContext}
import jop.system.JopCluster

// ============================================================================
// A device from outside jop-spinalhdl's own packages (status item 220, step
// 3.1): an output register on `width` pins. It stands in for a component in
// another repository, which can name only what JOP makes public -- so it is
// written here, in a package of its own, against that and nothing else.
// ============================================================================

/** DATA (sub-address 0): written, it sets the pins; read, it returns them. */
case class GpioOut(width: Int) extends Component with HasBusIo {
  val bus = new Bundle {
    val addr   = in UInt(1 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
  }
  val io = new Bundle { val pins = out Bits(width bits) }

  val data = Reg(Bits(width bits)) init(0)
  when(bus.wr && bus.addr === 0) { data := bus.wrData(width - 1 downto 0) }
  bus.rdData := data.resized
  io.pins := data

  override def busAddr: UInt   = bus.addr
  override def busRd: Bool     = bus.rd
  override def busWr: Bool     = bus.wr
  override def busWrData: Bits = bus.wrData
  override def busRdData: Bits = bus.rdData
  override def busExternalIo: Option[Bundle] = Some(io)
}

/** The top-level wiring: the device's pins onto its `gpio_out` port. */
object GpioOutWiring extends DeviceTopWiring {
  def wireDevice(instanceName: String, cluster: JopCluster, ioPins: Map[String, Data],
                 clockDomains: DeviceClockDomains, ctx: TopWiringContext): Unit =
    ioPins("gpio_out").asInstanceOf[Bits] := cluster.devicePin[Bits](instanceName, "pins")
}

/** The device type: what JOP needs to place it, wire it and name its pins. */
object GpioOutType extends DeviceType {
  val key = "gpioout"
  val addrBits = 1
  val interruptCount = 0
  override val registerNames = Seq((0, "DATA"))
  override val parameters = Seq(
    DeviceParam.Number("width", DeviceParam.Between(1, 32), Some(4), "the number of pins"))
  /** Its pins, `gpio_out`, bit i on the board device's OUT<i>. */
  override def ports(p: Map[String, Any], manufacturer: Manufacturer): Seq[PortRequest] =
    Seq(PortRequest.bus("gpio_out", PortDir.Out, (0 until int(p, "width")).map(i => s"OUT$i")))
  override def topWiring: Option[DeviceTopWiring] = Some(GpioOutWiring)
  def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: DeviceContext): Component with HasBusIo =
    GpioOut(int(p, "width"))
}
