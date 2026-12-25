// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{ClockCapablePins, FpgaDevice}

/**
 * A Vivado constraint a design asks for beside its pins: interface timing,
 * I/O-block packing, and the design's own comments (status item 216, step
 * 4.3). The design supplies them in order, so the file says what it meant,
 * and the renderer adds no words of its own.
 *
 * A block of them sits after one pin section of the XDC (`XdcBlock`): the
 * SDRAM's packing after the SDRAM's pins, an Ethernet PHY's timing after the
 * peripherals'.
 */
sealed trait XdcLine

object XdcLine {
  /** `# text`. */
  case class Comment(text: String) extends XdcLine
  /** An empty line. */
  case object Blank extends XdcLine
  /** A clock on an input port. */
  case class CreateClock(port: String, periodNs: BigDecimal, name: String) extends XdcLine
  /** A clock asynchronous to every other: a lone `-group`. */
  case class AsyncClock(clock: String) extends XdcLine
  /** An input delay against `clock`: `max` or min, on its falling edge or
    * rising, and `addDelay` to add to one already set. */
  case class InputDelay(clock: String, max: Boolean, ns: BigDecimal, fallingEdge: Boolean,
                        addDelay: Boolean, ports: Seq[String]) extends XdcLine
  /** No timing from (`from`) or to these ports. */
  case class FalsePath(from: Boolean, ports: Seq[String]) extends XdcLine
  /** The port's flops in its I/O block: `IOB TRUE` (a bus as `name[*]`). */
  case class IoRegister(port: String) extends XdcLine
  /** A clock input that may sit on a pin with no dedicated route to a BUFG:
    * the renderer looks the pin up and writes the waiver only if it must. */
  case class ClockRouteWaiver(port: String) extends XdcLine

  private def ns(x: BigDecimal): String = x.setScale(3, BigDecimal.RoundingMode.HALF_UP).toString

  /** The lines, as Vivado reads them. `ballOf` finds a port's pin, for the
    * route waiver, on `fpga`. */
  def render(lines: Seq[XdcLine], fpga: FpgaDevice, ballOf: String => Option[String], design: String): String =
    lines.map {
      case Comment(t)    => s"# $t\n"
      case Blank         => "\n"
      case CreateClock(p, period, n) => s"create_clock -period ${ns(period)} -name $n [get_ports {$p}]\n"
      case AsyncClock(c) => s"set_clock_groups -asynchronous -group [get_clocks $c]\n"
      case InputDelay(c, max, v, fall, add, ports) =>
        s"set_input_delay -clock [get_clocks $c]${if (fall) " -clock_fall" else ""} " +
          s"${if (max) "-max" else "-min"} ${ns(v)}${if (add) " -add_delay" else ""} [get_ports {${ports.mkString(" ")}}]\n"
      case FalsePath(from, ports) =>
        s"set_false_path ${if (from) "-from" else "-to"} [get_ports {${ports.mkString(" ")}}]\n"
      case IoRegister(p) => s"set_property IOB TRUE [get_ports {$p}]\n"
      case ClockRouteWaiver(port) =>
        // Only the P side of a clock-capable pair has a dedicated IBUF -> BUFG
        // route for a single-ended clock; on any other pin Vivado stops at
        // Place 30-574 unless the route is waived. Derived from the pin and
        // the device's pin data, never declared (status item 208).
        val pin = ballOf(port).getOrElse(
          throw new IllegalArgumentException(s"$design: clock port $port has no pin"))
        val capable = ClockCapablePins.singleEnded(fpga).getOrElse(
          throw new IllegalArgumentException(s"$design: no clock-capable pin data for " +
            s"${fpga.die} ${fpga.pkg} -- add it to hw.ClockCapablePins (fpga/scripts/clock_capable_pins.tcl)"))
        if (capable.contains(pin)) ""
        else s"# $port is on $pin, which cannot take a clock: a general route to its BUFG\n" +
          s"set_property CLOCK_DEDICATED_ROUTE FALSE [get_nets ${port}_IBUF]\n"
    }.mkString
}

/** Lines placed right after the XDC's pin section for records of `after`. */
case class XdcBlock(after: PinKind, lines: Seq[XdcLine])
