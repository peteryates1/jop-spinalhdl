// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import spinal.core._
import spinal.lib._

/** Bytes to and from the debugger: a UART's, or in simulation a socket's. */
case class DebugTransport() extends Bundle with IMasterSlave {
  val rxByte = Stream(Bits(8 bits))  // from it
  val txByte = Stream(Bits(8 bits))  // to it

  override def asMaster(): Unit = {
    master(rxByte)
    slave(txByte)
  }
}

/**
 * The console's UART, shared with the debugger: every board has that one line, and few
 * have a second. jop.io.Uart is the master.
 *
 * It is the program's line until the debugger asks for it with a break and a `D`, as a
 * break and an `R` reset the board (UartResetEscape); nothing a program is sent can be
 * mistaken for either. From then on what comes in is commands, and what the program
 * prints goes out in frames, until the debugger leaves or the board is reset.
 */
case class DebugLink() extends Bundle with IMasterSlave {
  val transport = DebugTransport()
  val active    = Bool()
  /** A pulse: asked for, whether or not it was the debugger's already. */
  val enter     = Bool()
  /** A pulse: the line is the program's again. */
  val leave     = Bool()
  val console   = Stream(Bits(8 bits))
  val waiting   = UInt(5 bits)

  override def asMaster(): Unit = {
    master(transport)
    master(console)
    out(active, enter, waiting)
    in(leave)
  }
}
