// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw._

/**
 * What a constraint generator needs to know about a design. Not a JOP design --
 * ANY design on these boards.
 *
 * WHY THIS EXISTS. The board data was already generic: every `PinResolver`
 * method takes a `SystemAssembly` and nothing else, and `Board`, `FpgaDevice`
 * and `BoardDevice` mention nothing JOP-specific. But the five generators each
 * declared `JopConfig` as their parameter type while reading only the handful
 * of fields below -- so a design that was not a JOP configuration could not use
 * them, for no reason beyond the signature.
 *
 * That is why the SD, config-flash, SPI and flash-programmer exercisers still
 * carry hand-written .qsf files: not because the framework refused them, but
 * because they had no way to say "I am this entity, on this assembly, driving
 * these devices". They can now.
 *
 * NOT INCLUDED, deliberately: anything about cores, caches, bytecodes or
 * memory sizing. A constraint file is about pins, clocks and the part -- if a
 * generator ever needs more than this, that is a signal it is doing something
 * other than constraining I/O.
 */
trait BoardDesign {

  /** The boards this design is built on -- the source of every pin. */
  def assembly: SystemAssembly

  /** Top-level entity name, as the synthesiser will see it. */
  def entityName: String

  /** A human-readable name for the design, used in generated headers. */
  def designName: String

  /** Peripherals this design actually drives. Constraining what the BOARD
    * carries rather than what the DESIGN instantiates is a real bug, not a
    * harmless surplus: it produced `sdram_*` constraints in a DDR3 build and an
    * `e_rxc` clock group on a UART-only build, and Quartus responded by
    * silently discarding the whole `set_clock_groups`. */
  def devices: Map[String, DeviceInstance]

  /** The debugger's own serial line, if the design has one: the board's device
    * it is on, and its ports (JopPorts.debugLine). */
  def debugLine: Option[(String, Seq[hw.binding.PortRequest])] = None

  /** Reset port, pin and polarity, or None if the design has no reset input. */
  def resetInput: Option[ResetInput]

  /** Does any system in this design drive SDR SDRAM? Distinct from `memType`,
    * which describes one system: a dual-cluster design has two. */
  def usesSdr: Boolean

  /** The primary system's memory type, if it has one. Decides how many PLL
    * outputs the timing constraints must name. */
  def memType: Option[MemoryType]

  def fpga: FpgaDevice
  def fpgaFamily: FpgaFamily

  /** The board clock this design takes in, by name (status item 173). A
    * board offers its clocks and the DESIGN picks one, so on an assembly with
    * several the design must name it; on one with a single clock it may. */
  def clockName: Option[String] = None

  /** The board clock the design takes in: its pin is the top-level clock
    * input, its frequency what the PLLs are built from and what the input is
    * timed at. There is no default: `Board.clockFreq` fell back to 50 MHz and
    * took a board's first clock, and the A-E115FB's 25 MHz clock read as 50. */
  def inputClock: BoardClock = BoardDesign.inputClock(assembly, clockName)

  /** The top-level port `inputClock` arrives on, which every constraint
    * generator names (status item 104): see `BoardDesign.clockPort`. */
  def clockPort: String = BoardDesign.clockPort(fpgaFamily.manufacturer)

  /** The PLLs this design defines (status item 173), each built by its FPGA
    * family's builder. What the generators read to write the PLLs' IP, list
    * it in a project and name its clocks in constraints. No board declares a
    * PLL: a design with none (the A-E115FB's DDR2) runs on what its memory
    * controller makes. */
  def plls: Seq[PllDefinition] = Nil

  /** How many LEDs the DESIGN drives, which is not how many the assembly
    * offers. `JopTop` sizes its port from `assembly.fpgaBoard.ledCount`, so the
    * generators must use the same number or they assign pins that do not exist:
    * on the EP4CGX150 + DB v4 the top has `led[1:0]` while the assembly offers
    * seven, and five assignments were being emitted into thin air. */
  def ledCount: Int = assembly.ledCount
}

object BoardDesign {

  /** The top-level port a design on `m`'s parts takes its board clock in on.
    *
    * `Manufacturer.explicitClockPort` is the fact: where it holds, the top
    * declares an explicit `clk_in` input (JopTop and every exerciser top);
    * where it does not (Xilinx), the board clock is SpinalHDL's default clock
    * domain, whose port is `clk`. The generators said this three ways until
    * 2026-12-08 -- `TimingConstraints` wrote `clk_in` for every vendor, so its
    * Vivado rendering constrained a port no Xilinx top has, `XdcGenerator`
    * wrote `clk` beside it, and `LpfGenerator` and `QsfGenerator` their own
    * `clk_in` (status item 104). ConstraintFactsTest holds every port the
    * constraints name to the elaborated top. */
  def clockPort(m: Manufacturer): String = if (m.explicitClockPort) "clk_in" else "clk"

  /** The clock a design on `assembly` takes in: the one it names, or the
    * assembly's only clock. Refuses an assembly with several clocks when the
    * design names none, and one with none at all. */
  def inputClock(assembly: SystemAssembly, name: Option[String]): BoardClock =
    name.map(assembly.clock).getOrElse(assembly.clocks match {
      case Seq(only) => only
      case Seq() => throw new IllegalArgumentException(
        s"SystemAssembly '${assembly.name}' offers no clock: a board must declare its clocks")
      case several => throw new IllegalArgumentException(
        s"SystemAssembly '${assembly.name}' offers ${several.size} clocks " +
          s"(${several.map(_.name).mkString(", ")}): the design must name the one it takes in (clockName)")
    })
}
