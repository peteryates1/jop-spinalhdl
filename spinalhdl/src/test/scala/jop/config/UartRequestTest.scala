// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import jop.generate.PinResolver
import org.scalatest.funsuite.AnyFunSuite

/**
 * The UART is requested (status item 216, the binding, step 3): JopTop makes
 * its ports from JopPorts.uart, and the constraints bind the same requests
 * to the board. A request the board cannot meet is refused by name. Before,
 * `PinResolver.devicePins` dropped every signal it could not find, so a UART
 * placed on the wrong part built with ports no constraint placed.
 */
class UartRequestTest extends AnyFunSuite {
  private val assembly = ConstraintSnapshots.resolve("wukongFull").assembly
  private def uartOn(part: String) = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some(part)))

  test("a UART on a board device that is no UART is refused, not left unpinned") {
    val notUart = assembly.allDevices.find(d => !d.mapping.contains("TXD") && !d.mapping.contains("RXD"))
      .getOrElse(fail(s"${assembly.name} has no device without TXD and RXD")).part
    val e = intercept[IllegalArgumentException](PinResolver.devicePins(assembly, uartOn(notUart)))
    assert(e.getMessage.contains(s"$notUart wires no TXD"), e.getMessage)
  }

  test("a UART on a part the assembly does not have is refused") {
    val e = intercept[IllegalArgumentException](PinResolver.devicePins(assembly, uartOn("NO_SUCH_PART")))
    assert(e.getMessage.contains("has no device NO_SUCH_PART"), e.getMessage)
  }

  test("a UART that only transmits asks for TXD alone") {
    val txOnly = Map("uart" -> DeviceInstance(DeviceType.Uart, params = Map("txOnly" -> true),
      devicePart = assembly.allDevices.find(_.mapping.contains("RXD")).map(_.part)))
    assert(PinResolver.devicePins(assembly, txOnly).map(_.verilogPort) == Seq("ser_txd"))
  }
}
