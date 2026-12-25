// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.IoStandard

/**
 * One top-level port bit bound to one FPGA ball: the record between a board's
 * data and the constraint generators (status item 216, platform plan step 2;
 * docs/status/item-216.md, "Step 3, the binding").
 *
 * A design's bindings say which of its ports sit on which balls, with what
 * the board states about each. The generators render them in their vendor's
 * syntax. Nothing here knows JOP: this package imports only `hw`, so a design
 * that is not JOP (the Atari 800's tops) can use the same records.
 *
 * @param port       the top-level port bit as the generated HDL names it:
 *                   `ser_txd`, `led[0]`, `sdram_DQ[15]`
 * @param ball       the FPGA ball, as the board data writes it (`PIN_B14` or
 *                   `M21`); a generator normalises it for its tool
 * @param ioStandard the standard the board states for this port, if any; a
 *                   generator otherwise uses its bank's default
 * @param kind       what the port is, for the generators that treat kinds
 *                   differently (timing, I/O registers)
 */
case class PinBinding(
  port: String,
  ball: String,
  kind: PinKind,
  ioStandard: Option[IoStandard] = None)

/** What a bound port is. */
sealed trait PinKind
object PinKind {
  /** The board clock the design takes in. */
  case object Clock extends PinKind
  /** The design's reset input. */
  case object Reset extends PinKind
  /** A status LED. */
  case object Led extends PinKind
  /** The SDR SDRAM's clock output. */
  case object SdramClock extends PinKind
  /** An SDR SDRAM signal. */
  case object Sdram extends PinKind
  /** A signal of any other device: a UART, a PHY, an SD card. */
  case object Device extends PinKind
  /** A port the design has but the board does not wire, given a free ball
    * so the tool does not place it (`Board.parkedPins`). */
  case object Parked extends PinKind
}
