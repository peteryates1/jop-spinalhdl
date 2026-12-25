// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import jop.generate.PinResolver
import org.scalatest.funsuite.AnyFunSuite

/**
 * The Ethernet PHY is requested (status item 216, the binding, step 3).
 * JopTop makes its ports from JopPorts.ethernet, and the constraints bind
 * the same requests. Before, two tables named those ports:
 * EthernetTopWiring.topPins and DeviceType.Ethernet.verilogPins.
 *
 * A request the board cannot meet is refused by name. `devicePins` used to
 * drop every signal it could not find: a GMII PHY with error pins, on a
 * connector without RX_ER and TX_ER, built e_rxer and e_txer for the fitter
 * to place wherever it liked.
 */
class EthernetRequestTest extends AnyFunSuite {
  private val assembly = ConstraintSnapshots.resolve("ae115fbDdr2Eth").assembly

  test("a PHY whose error pins the board does not route is refused, not left unpinned") {
    val withEr = Map("eth" -> DeviceInstance(DeviceType.Ethernet,
      params = Map("gmii" -> true, "phyDataWidth" -> 8), devicePart = Some("88E1111")))
    val e = intercept[IllegalArgumentException](PinResolver.devicePins(assembly, withEr))
    assert(e.getMessage.contains("88E1111 wires no TX_ER"), e.getMessage)
  }

  test("the same PHY without its error pins binds every port it makes") {
    val noEr = Map("eth" -> DeviceInstance(DeviceType.Ethernet,
      params = Map("gmii" -> true, "phyDataWidth" -> 8, "noErPins" -> true), devicePart = Some("88E1111")))
    val bound = PinResolver.devicePins(assembly, noEr).map(_.verilogPort).toSet
    assert(bound == JopPorts.ethernet(noEr("eth").params).flatMap(_.bits.map(_._1)).toSet)
  }
}
