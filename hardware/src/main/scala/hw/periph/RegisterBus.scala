// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._
import spinal.lib._
import spinal.lib.bus.amba3.apb.{Apb3, Apb3Config}
import spinal.lib.bus.misc.SizeMapping
import spinal.lib.bus.regif.{Apb3BusInterface, BusIf, ClassName}

/**
 * The bus a peripheral's registers are on (status item 220, step 3.6): its
 * port, and RegIf on that port. A peripheral here is written against RegIf's
 * BusIf and takes the bus as a parameter, so it does not know which it has.
 *
 * A bus outside this project adds itself by implementing this, as JOP's I/O bus
 * does (jop.io.JopRegisterBus). Registers are 32-bit words on every one.
 */
trait RegisterBus[P <: Bundle with IMasterSlave] {
  /** A port for `words` registers, a power of two; the peripheral makes it a slave. */
  def port(words: Int): P
  /** RegIf on that port, for the peripheral named `device`. */
  def interface(port: P, device: String): BusIf
}

/** APB3, with a peripheral's own byte address. RegIf samples a read's data in
  * the setup cycle and takes its effect in the access cycle, one later. */
object Apb3RegisterBus extends RegisterBus[Apb3] {
  def port(words: Int): Apb3 = Apb3(Apb3Config(addressWidth = log2Up(words) + 2, dataWidth = 32, useSlaveError = false))
  def interface(port: Apb3, device: String): BusIf =
    Apb3BusInterface(port, SizeMapping(0, BigInt(1) << port.config.addressWidth))(ClassName(device))
}

/** The port a peripheral's registers are on. */
trait RegisterPort[P <: Bundle] { self: Component =>
  def ioBus: P
}

/** A peripheral whose registers RegIf describes: what RegisterMap reads. */
trait RegisterDevice { self: Component =>
  /** Its registers. */
  def registers: BusIf
  /** The size of its window, in 32-bit words. */
  def registerWords: Int
}
