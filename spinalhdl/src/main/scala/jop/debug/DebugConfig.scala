// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

/**
 * What a design has for a debugger: docs/architecture/serial-remote-debug.md.
 *
 * @param breakpoints Breakpoints each core has, 1 to 8
 * @param console     The debugger shares the console's UART, whose line every board has
 *                    (DebugLink). Without, the cluster has a port of its own for it, which
 *                    is what the simulations use.
 * @param part        That port's own serial line: the board's device it is on (`debug=<part>`);
 *                    None in the simulations, which bring their bytes themselves
 * @param microcode   Also what is for debugging the microcode: steps of a
 *                    microinstruction, breakpoints on its addresses, all sixteen registers
 */
case class DebugConfig(
  breakpoints: Int = 8,
  console: Boolean = true,
  microcode: Boolean = false,
  part: Option[String] = None
) {
  require(breakpoints >= 1 && breakpoints <= 8, s"breakpoints is 1 to 8, not $breakpoints")
  require(part.isEmpty || !console, "the debugger has a line of its own or shares the console's, not both")
}
