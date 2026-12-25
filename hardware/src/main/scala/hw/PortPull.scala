// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw

/**
 * An internal pull a board asks for on a top-level port, for an input its PCB
 * leaves floating (`Board.portPulls`), as each toolchain names it.
 *
 * Quartus is given none: no Altera board asks for a pull, and QsfGenerator
 * refuses one rather than drop it. Not `Pull`: spinal.core has one, and a file
 * importing `spinal.core._` would get it instead. Until 2026-12-25 `portPulls` held Vivado's
 * PULLTYPE strings, which LpfGenerator translated and XdcGenerator passed
 * through unread (status item 216, the binding, step 2).
 */
sealed abstract class PortPull(
  /** Vivado's PULLTYPE. */
  val vivadoName: String,
  /** nextpnr's LPF PULLMODE. */
  val lpfName: String)

object PortPull {
  case object Up extends PortPull("PULLUP", "UP")
  case object Down extends PortPull("PULLDOWN", "DOWN")
  case object Keeper extends PortPull("KEEPER", "KEEPER")
  /** No pull at all, said explicitly rather than left to the tool's default
    * (a design's default for a driven port: the LPF writes PULLMODE=NONE). */
  case object Off extends PortPull("NONE", "NONE")
}
