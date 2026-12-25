// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{IoStandard, PortPull}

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
 * @param kind       what the port is, for the generators that treat kinds
 *                   differently (timing, I/O registers)
 * @param ioStandard the standard the board states for this port, if any; a
 *                   generator otherwise uses the FPGA board's default
 * @param pull       the internal pull the board asks for on this port, if any
 *                   (`Board.portPulls`)
 */
case class PinBinding(
  port: String,
  ball: String,
  kind: PinKind,
  ioStandard: Option[IoStandard] = None,
  pull: Option[PortPull] = None)

object PinBinding {
  /** The one binding of `kind` among `pins`. A design has one clock input: a
    * generator that took the first of several would pin one and leave the
    * rest for the tool to place. `design` names the design in the refusal. */
  def one(pins: Seq[PinBinding], kind: PinKind, design: String): PinBinding =
    pins.filter(_.kind == kind) match {
      case Seq(b) => b
      case bs => throw new IllegalArgumentException(s"$design: ${bs.size} bindings of kind $kind, not one")
    }
}

/** What a bound port is. */
sealed trait PinKind
object PinKind {
  /** The board clock the design takes in. */
  case object Clock extends PinKind
  /** The design's reset input, and whether it is active low. */
  case class Reset(activeLow: Boolean) extends PinKind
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
