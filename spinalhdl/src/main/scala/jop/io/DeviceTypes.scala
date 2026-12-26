// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import jop.config.{DeviceInstance, DeviceType, JopCoreConfig}
import jop.memory.JopIoSpace

/**
 * External clock domains needed by some device factories.
 *
 * These are FPGA-specific resources created at the top level (from clock pins or PLLs)
 * and cannot be derived from JopCoreConfig. Threaded from top-level through cluster to core.
 *
 * @param vgaCd   VGA pixel clock domain (for VgaText, VgaBmbDma)
 * @param ethTxCd Ethernet TX clock domain (for Eth)
 * @param ethRxCd Ethernet RX clock domain (for Eth)
 */
case class DeviceContext(
  vgaCd: Option[ClockDomain] = None,
  ethTxCd: Option[ClockDomain] = None,
  ethRxCd: Option[ClockDomain] = None
)

/**
 * Utility methods for converting DeviceInstance maps to IoDeviceDescriptors.
 *
 * All metadata (addrBits, interruptCount, factory, pins) lives on DeviceType.
 * This object provides conversion helpers used by JopCore and ConstGenerator.
 */
object DeviceTypes {

  /**
   * Convert a named device map to IoDeviceDescriptor sequence.
   *
   * @param devices       Named device instances (e.g., "uart0" -> DeviceInstance(DeviceType.Uart))
   * @param bootDeviceName Name of the boot device (gets fixedBase=0xEE), or None
   * @param cfg           Core config (passed to factory at elaboration time)
   * @param ctx           Clock domain context (eth, vga)
   */
  def toDescriptors(
    devices: Map[String, DeviceInstance],
    bootDeviceName: Option[String],
    cfg: JopCoreConfig,
    ctx: DeviceContext
  ): Seq[IoDeviceDescriptor] = {
    devices.toSeq.map { case (name, inst) =>
      val dt = inst.deviceType
      IoDeviceDescriptor(
        name = name,
        addrBits = dt.addrBits,
        interruptCount = dt.interruptCount,
        fixedBase = if (bootDeviceName.contains(name)) Some(JopIoSpace.UART_BASE) else None,
        registerNames = dt.registerNames,
        wide = dt.wide,
        factory = c => dt.create(c, inst.params, ctx)
      )
    }
  }

  /** Compute interrupt count from a device map */
  def interruptCount(devices: Map[String, DeviceInstance]): Int = {
    val n = devices.values.map(_.deviceType.interruptCount).sum
    n.max(2) // Sys requires at least 2
  }

  /** Each device's first interrupt number (status item 220, step 3.3.3): what a
    * handler is added for in Java, and where JopCore wires the device's
    * request. Number 0 is the timer's; the devices follow in the map's own
    * order, each taking as many as its type has. One function, so that the
    * wiring and Const.java's INT_ constants cannot differ. A map of more than
    * four devices iterates in hash order, which nobody would guess. */
  def interruptNumbers(devices: Map[String, DeviceInstance]): Map[String, Int] = {
    val inOrder = devices.toSeq
    val firsts = inOrder.scanLeft(1) { case (n, (_, inst)) => n + inst.deviceType.interruptCount }
    inOrder.map(_._1).zip(firsts).toMap
  }

  /** Descriptors for address allocation only (no clock domains, dummy factories).
   *  Used by ConstGenerator to compute I/O addresses without hardware context. */
  def toDescriptorsForAllocation(
    devices: Map[String, DeviceInstance],
    bootDeviceName: Option[String]
  ): Seq[IoDeviceDescriptor] = {
    val noop: JopCoreConfig => Component with HasBusIo = _ => ???
    devices.toSeq.map { case (name, inst) =>
      val dt = inst.deviceType
      IoDeviceDescriptor(
        name = name,
        addrBits = dt.addrBits,
        interruptCount = dt.interruptCount,
        fixedBase = if (bootDeviceName.contains(name)) Some(JopIoSpace.UART_BASE) else None,
        registerNames = dt.registerNames,
        wide = dt.wide,
        factory = noop
      )
    }
  }

  /** Determine boot device name from a device map.
   *  cfgFlash takes priority; otherwise falls back to first uart instance. */
  def bootDeviceName(devices: Map[String, DeviceInstance]): Option[String] =
    devices.keys.find(k => devices(k).deviceType == DeviceType.CfgFlash)
      .orElse(devices.keys.find(k => devices(k).deviceType == DeviceType.Uart))

  /** The name a device map gives its one device of type `dt` (status item
    * 106): code finds a device by TYPE, never by the name a preset chose.
    * More than one of the type is refused, since a caller asking this wants
    * the one. */
  def nameOf(devices: Map[String, DeviceInstance], dt: DeviceType): Option[String] = {
    val of = devices.collect { case (n, d) if d.deviceType == dt => n }.toSeq.sorted
    require(of.size <= 1, s"more than one $dt in this device map: ${of.mkString(", ")}")
    of.headOption
  }

  /** Count DMA-capable devices in a device map */
  def dmaCount(devices: Map[String, DeviceInstance]): Int =
    devices.values.count(_.deviceType.hasDma)
}
