// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * A device whose registers are described with RegIf (status item 220, step
 * 3.3): it takes JOP's I/O bus as one bundle, and `registers` is the one
 * description its decode, its Java driver, Const.java and the SVD come from.
 */
trait RegIfDevice extends HasBusIo { self: Component =>
  /** The bus, a slave port of the device. */
  def ioBus: JopIoBus
  /** Its registers. */
  def registers: JopIoBusInterface

  override def busAddr: UInt   = ioBus.addr
  override def busRd: Bool     = ioBus.rd
  override def busWr: Bool     = ioBus.wr
  override def busWrData: Bits = ioBus.wrData
  override def busRdData: Bits = ioBus.rdData
}
