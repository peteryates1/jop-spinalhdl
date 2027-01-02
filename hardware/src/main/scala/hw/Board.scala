// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

/**
 * Board — Physical PCB with Devices and Pin Mappings
 *
 * The classes. The boards and the assemblies themselves are data files, in boards/
 * at the repository's root (its README has the format; BoardFiles reads them),
 * since 2026-12-26 (status item 220, step 3.7).
 *
 * Models the physical hardware hierarchy:
 *   BoardDevice   — a component on a PCB with signal-to-pin mapping
 *   Board         — a PCB (may or may not carry an FPGA)
 *   SystemAssembly — a collection of boards that form the complete hardware
 *
 * No distinction between "FPGA board" and "carrier board" at the type level.
 * A board either has an FPGA (fpga = Some(...)) or doesn't.
 *
 * Pin resolution for multi-board assemblies (e.g., QMTECH core + daughter board):
 *   Device signal → connector pin (e.g., "J2:14") → FPGA pin (e.g., "PIN_A20")
 *   Daughter board devices map signals to connector pins.
 *   The FPGA board's connectors map connector pins to FPGA pins.
 *   SystemAssembly.pinMapping() resolves through the chain.
 *
 * Boards that have expansion connectors (QMTECH, Alchitry) expose them via
 * the connectors map, even if no daughter board is currently attached.
 * Boards without connectors defined yet can be extended later.
 */

// ==========================================================================
// Board Devices
// ==========================================================================

/**
 * A device mounted on a board with its signal-to-pin mapping.
 *
 * Pin references are either:
 *   - Direct FPGA pins: "PIN_A20" (Altera) or "A20" (Xilinx)
 *   - Connector references: "J2:14" (connector name : pin number)
 * Direct pins are used for on-board FPGA devices.
 * Connector references are used for devices on carrier/daughter boards.
 */
case class BoardDevice(
  part: String,                                // part number or device name
  role: Option[String] = None,                 // optional role disambiguation
  count: Int = 1,                              // physical chip count (>1 = ganged for wider bus)
  mapping: Map[String, String] = Map.empty     // device signal → pin reference
)

/**
 * A clock a board offers the FPGA: an oscillator, or another component's
 * clock output, arriving on `pin` -- an FPGA pin, or a connector pin the
 * assembly resolves like any device pin (status item 173).
 *
 * A board declares every clock it has, each by a name unique in any assembly
 * it joins; a design picks the one it takes in (`BoardDesign.clockName`), and
 * its PLLs are built from that. Names follow the board's own documentation
 * where it gives one (the A-E115FB's CLK25M and CLK100M) and are CLK<MHz>M
 * otherwise.
 *
 * Until 2026-11-02 a clock was a `CLOCK_<n>MHz` device, and `Board.clockFreq`
 * took the first one, or 50 MHz when there was none. So a board could declare
 * one clock and only one, and the A-E115FB declared 50 MHz on AB11, which is
 * 25 MHz; its second clock, 100 MHz on A11, was not declared at all.
 */
case class BoardClock(name: String, freq: spinal.core.HertzNumber, pin: String) {
  require(name.nonEmpty, "a board clock needs a name")
  require(freq.toBigDecimal > 0, s"board clock $name: frequency must be positive")
}

// A board declares no PLL: each design defines its own (JopSystem.plls) and
// the FPGA family builds it (FpgaFamily.pll, status item 173). The PllTypes
// that stood here until 2026-11-02 were the only code in this file that
// depended on JOP.

import spinal.core._

// ==========================================================================
// Board
// ==========================================================================

/**
 * A physical PCB — any board in the system.
 *
 * @param connectors Expansion header pin-to-FPGA-pin mapping (FPGA boards only).
 *                   Key: physical connector designator ("U4", "U5", "U2", "J4", "J5").
 *                   Value: physical pin number → FPGA pin name.
 *                   QMTECH 2x32 headers: signal pins are 7-60, the rest power and ground.
 *                   Alchitry DF40C: per-connector pin numbering.
 */
case class Board(
  name: String,
  fpga: Option[FpgaDevice] = None,
  devices: Seq[BoardDevice] = Seq.empty,
  connectors: Map[String, Map[Int, String]] = Map.empty,
  ledActiveHigh: Boolean = false,
  /** Polarity of the board's reset switch, as wired. Active-low (a button
    * pulling to ground with a pull-up) is by far the common case, which is why
    * the top-level port is named `reset_n`. Set false for a board that wires
    * the switch the other way -- the config then carries the fact and `JopTop`
    * inverts accordingly, instead of everyone assuming active-low. */
  resetActiveLow: Boolean = true,
  ddr3HasCs: Boolean = false,
  /** Default I/O standard for this board's user I/O: on the FPGA's board, the
    * standard of every pin no board gives one of its own (`portIoStandards`),
    * and Quartus's device-wide standard. Each generator spells it in its own
    * toolchain's name (`IoStandard`, status item 104). */
  ioStandard: IoStandard = IoStandard.Lvcmos33,
  /** Release the dedicated nCEO pin as regular I/O (Cyclone families).
    *
    * Needed only by a board that assigns a user signal to it -- the A-E115FB
    * puts `mem_addr[10]` there, and without this Quartus reports the clash as
    * an unplaceable pin ("Can't place multiple pins assigned to pin location
    * Pin_K22") rather than as a configuration conflict.
    *
    * NOT free, which is why it is opt-in rather than set for every Cyclone
    * board alongside the other configuration-pin releases: enabling it on the
    * EP4CGX150, which does not need it, cost 27 logic elements and 0.084 ns of
    * setup slack (11,112 LE / +0.626 ns became 11,139 / +0.542). */
  reserveNceoAsIo: Boolean = false,
  /** Per-PORT I/O standards, where one board-wide default will not do.
    *
    * The A-E115FB's clock, reset and LEDs sit in banks shared with the 1.8 V
    * DDR2 interface while its CH340 is 3.3 V, so the board has no single
    * answer. Keyed by top-level port name; a bare name covers a bus, so `led`
    * applies to `led[0]`..`led[3]`, and `reset` covers the design's reset
    * port, whatever the design calls it. Every pin generator, QSF, XDC and
    * LPF alike, reads it from the design's bindings (`PinBinding.ioStandard`,
    * from `PinResolver.explicitIoStandard`). */
  portIoStandards: Map[String, IoStandard] = Map.empty,
  /** Vendor IP this board always needs, beyond the system PLL, as
    * repo-relative paths. The Quartus assignment is inferred from the
    * extension -- `.qip` -> QIP_FILE, `.vhd` -> VHDL_FILE, `.v`/`.sv` ->
    * VERILOG_FILE -- so a new kind of IP needs no new field.
    *
    * The A-E115FB's DDR2 controller is the case: without its `.qip` Quartus
    * stops with "instantiates undefined entity ddr2_64bit". */
  extraIpFiles: Seq[String] = Seq.empty,
  /** Vendor constraint files the generated project SOURCES rather than restates.
    *
    * For pins this project owns, `QsfGenerator` emits assignments from board
    * data and that is the right shape. A hard-memory PHY is not that: the
    * A-E115FB's `ddr2_pins.qsf` carries ~380 instance assignments of six kinds,
    * and only two of them (`IO_STANDARD`, location) are pin facts. The rest --
    * `MEM_INTERFACE_DELAY_CHAIN_CONFIG`, `OUTPUT_ENABLE_GROUP`, `CKN_CK_PAIR`,
    * `PAD_TO_CORE_DELAY`, `CURRENT_STRENGTH_NEW` -- are properties of the
    * ALTMEMPHY instance and the SODIMM, produced by the vendor tool.
    *
    * Transcribing those would make a SECOND copy of a vendor
    * artifact, free to drift from the reference project it came from, and the
    * drift would surface as a memory that trains at one temperature and not
    * another. Referencing keeps one source of truth -- which is the whole point
    * -- and it is what the hand-written `jop_ddr2.qsf` did (`source
    * ddr2_pins.qsf`) before it was generated.
    *
    * Repo-root-relative; the generated Tcl rewrites them for the project dir. */
  constraintFiles: Seq[String] = Seq.empty,
  /** Ports the generated top HAS but this board does not WIRE.
    *
    * A fixed interface bundle (SdramInterface, say) always presents every
    * signal, even where the board straps it to a rail instead of routing it to
    * the FPGA. Those ports must still be given a ball, and parking them on a
    * documented unused header pin is strictly better than the alternative --
    * nextpnr's `--lpf-allow-unconstrained` lets the placer pick ANY free ball,
    * including ones wired to something, trading a known-harmless output for an
    * unknown possibly-harmful one.
    *
    * Kept as CONFIG rather than as a comment in a hand-written constraint file,
    * because the constraint file is generated from here. */
  parkedPins: Map[String, String] = Map.empty,
  /** Leave unused I/O FLOATING rather than the vendor default (Vivado pulls
    * unused pins down). For a board where another chip drives FPGA balls the
    * design may not use -- the Colorlight base board's RP2040 lands sixteen
    * GPIOs on the module -- a default pull fights that chip. */
  unusedPinsFloat: Boolean = false,
  /** Internal pull per top-level PORT (`PortPull`: up, down or keeper), for an
    * input the board leaves floating. The Colorlight base
    * board's buttons pull to GND with no resistor on the board, so `resetn`
    * needs PULLUP or it resets JOP whenever the pin drifts. Applied only to
    * ports the generated constraints actually place. */
  portPulls: Map[String, PortPull] = Map.empty,
  /** Every clock this board offers the FPGA -- see `BoardClock`. */
  clocks: Seq[BoardClock] = Seq.empty,
  /** The voltage of the FPGA's configuration bank (bank 0), which Vivado
    * needs as CFGBVS and CONFIG_VOLTAGE: VCCO for 2.5 or 3.3 V, GND below
    * (status item 216, step 4.4). Stated by each Xilinx FPGA board; until
    * then every generated XDC said 3.3, whatever the board. */
  configVoltage: Option[BigDecimal] = None
) {
  require(clocks.map(_.name).distinct.size == clocks.size,
    s"Board '$name' names two clocks alike: ${clocks.map(_.name).mkString(", ")}")

  def hasFpga: Boolean = fpga.isDefined

  /** Find a device by part name */
  def findDevice(part: String): Option[BoardDevice] =
    devices.find(_.part == part)

  /** Find a device by role */
  def findDeviceByRole(role: String): Option[BoardDevice] =
    devices.find(_.role.contains(role))

  /** All memory devices on this board (resolved via MemoryDevice registry) */
  def memoryDevices: Seq[(BoardDevice, MemoryDevice)] =
    devices.flatMap(bd => MemoryDevice.byName(bd.part).map(md => (bd, md)))

  /** Number of on-board LEDs */
  def ledCount: Int = devices.filter(_.part == "LED").flatMap(_.mapping.keys).size
}

object Board {
  /** The board `boards/<name>.toml` describes. An unknown name is refused, with
    * the known ones. */
  def named(name: String): Board = BoardFiles.board(name)

  /** Every board there is a file for, by name. */
  lazy val all: Seq[Board] = BoardFiles.boardNames.map(named)
}

// ==========================================================================
// System Assembly
// ==========================================================================

/**
 * System assembly — a collection of boards forming the complete hardware.
 *
 * @param connectorMating Maps daughter board connector names to FPGA board connector names.
 *                        E.g., Map("J2" -> "U5", "J3" -> "U4") means DB_FPGA J2 mates with
 *                        EP4CGX150 U5, and DB_FPGA J3 mates with EP4CGX150 U4.
 *                        Used by resolvePin to translate connector references in device
 *                        mappings to the correct FPGA board connector.
 *                        Empty for single-board systems or when connector names already match.
 */
case class SystemAssembly(
  name: String,
  boards: Seq[Board],
  connectorMating: Map[String, String] = Map.empty,
  /** Name of the board whose LEDs drive the design's `led` port.
    *
    * None keeps the original rule -- the FPGA board's LED count and polarity,
    * with LED pins merged across boards by signal name -- which every assembly
    * from before the Colorlight module/base-board split relies on.
    *
    * Set it where the FPGA is on a MODULE and the LEDs worth driving are on
    * the board it plugs into. Two boards' LEDs cannot simply be merged: both
    * name theirs led0..ledN, and they need not share a polarity (the i5's
    * on-module D2 is active low, the Atari 800 base board's eight are active
    * high). */
  ledBoard: Option[String] = None
) {
  require(boards.exists(_.hasFpga), s"SystemAssembly '$name': at least one board must carry an FPGA")
  require(ledBoard.forall(n => boards.exists(_.name == n)),
    s"SystemAssembly '$name': ledBoard ${ledBoard.getOrElse("")} is not one of its boards")
  require(clocks.map(_.name).distinct.size == clocks.size,
    s"SystemAssembly '$name': two of its boards name a clock alike (${clocks.map(_.name).mkString(", ")}); " +
      "a design picks its clock by name")

  /** Every clock the assembly's boards offer, board by board. Not just the
    * FPGA board's: a base board's oscillator reaches the FPGA through the
    * connector like any other signal. */
  def clocks: Seq[BoardClock] = boards.flatMap(_.clocks)

  /** The clock named `name`, which one of the boards must offer. */
  def clock(name: String): BoardClock =
    clocks.find(_.name == name).getOrElse(throw new IllegalArgumentException(
      s"SystemAssembly '${this.name}' offers no clock named '$name' " +
        s"(it offers ${if (clocks.isEmpty) "none" else clocks.map(_.name).mkString(", ")})"))

  /** All FPGA devices across all boards */
  def fpgaDevices: Seq[FpgaDevice] = boards.flatMap(_.fpga)

  /** Primary FPGA (first one found) */
  def fpga: FpgaDevice = fpgaDevices.head

  /** FPGA family of the primary FPGA */
  def fpgaFamily: FpgaFamily = fpga.family

  /** The board carrying the primary FPGA */
  def fpgaBoard: Board = boards.find(_.hasFpga).get

  /** All devices across all boards */
  def allDevices: Seq[BoardDevice] = boards.flatMap(_.devices)

  /** Find a device by part name (across all boards) */
  def findDevice(part: String): Option[BoardDevice] =
    allDevices.find(_.part == part)

  /** Find a device by role (across all boards) */
  def findDeviceByRole(role: String): Option[BoardDevice] =
    allDevices.find(_.role.contains(role))

  /** All memory devices across all boards (resolved via MemoryDevice registry) */
  def memoryDevices: Seq[(BoardDevice, MemoryDevice)] =
    boards.flatMap(_.memoryDevices)

  /** The I/O standard a board states for a top-level port itself, if any
    * (`Board.portIoStandards`): by the port's own name, else by its bus (`led`
    * for `led[2]`), else, for the design's reset port (`isReset`), whatever it
    * is called, by the board's `reset` entry. Two boards that disagree are
    * refused, not resolved by their order (status item 105). */
  def portIoStandard(port: String, isReset: Boolean = false): Option[IoStandard] = {
    val stds = boards.flatMap(_.portIoStandards).groupBy(_._1).map { case (p, kvs) =>
      val distinct = kvs.map(_._2).distinct
      require(distinct.size == 1, s"$name: its boards give port $p different I/O standards (${distinct.mkString(", ")})")
      p -> distinct.head
    }
    stds.get(port).orElse(stds.get(port.takeWhile(_ != '['))).orElse(if (isReset) stds.get("reset") else None)
  }

  /** The internal pull the boards ask for on a top-level port, if any
    * (`Board.portPulls`); two that disagree are refused. */
  def portPull(port: String): Option[PortPull] = {
    val asked = boards.flatMap(_.portPulls.get(port)).distinct
    require(asked.size <= 1, s"$name: its boards ask for different pulls on port $port (${asked.mkString(", ")})")
    asked.headOption
  }

  /** Whether the SDR SDRAM can write part of a word: its board wires the chip's
    * DQM pins. The Colorlight modules tie them to ground, and there every write
    * stores the whole word (status item 220, step 3.6). It is read from the
    * chip's wiring, so there is no second statement of it to disagree. */
  def sdramByteMasks: Boolean = {
    val chips = memoryDevices.filter(_._2.memType == MemoryType.SDRAM_SDR)
    require(chips.nonEmpty, s"$name has no SDR SDRAM")
    chips.forall(_._1.mapping.keys.exists(_.startsWith("DQM")))
  }

  /**
   * Resolve a pin reference to an FPGA pin name.
   *
   * Direct references ("PIN_A20", "N14") pass through unchanged.
   * Connector references ("J2:16") are resolved via connector mating
   * (daughter board connector → FPGA board connector) then pin lookup.
   * All pin numbers are physical connector pin numbers.
   */
  def resolvePin(ref: String): Option[String] = {
    if (ref.contains(":")) {
      val parts = ref.split(":")
      val daughterConnector = parts(0)
      val pin = parts(1).toInt
      // Map daughter board connector name to FPGA board connector name
      val fpgaConnector = connectorMating.getOrElse(daughterConnector, daughterConnector)
      fpgaBoard.connectors.get(fpgaConnector).flatMap(_.get(pin))
    } else {
      Some(ref)
    }
  }

  /**
   * Get resolved pin mapping for a device (signal → FPGA pin).
   *
   * Connector references are resolved through the FPGA board's connector
   * mapping. Returns only pins that successfully resolve.
   */
  def pinMapping(part: String): Map[String, String] =
    findDevice(part).map(_.mapping.flatMap { case (signal, ref) =>
      resolvePin(ref).map(signal -> _)
    }).getOrElse(Map.empty)

  /**
   * Get resolved pin mapping for ALL devices matching a part name, merged across boards.
   *
   * Useful for devices like "LED" that may span multiple boards (e.g., core board + DB).
   */
  def allPinMappings(part: String): Map[String, String] =
    allDevices.filter(_.part == part).flatMap(_.mapping.flatMap { case (signal, ref) =>
      resolvePin(ref).map(signal -> _)
    }).toMap

  /** The board whose LEDs drive the `led` port -- see `ledBoard`. */
  def ledSourceBoard: Board =
    ledBoard.flatMap(n => boards.find(_.name == n)).getOrElse(fpgaBoard)

  /** The status LEDs a design drives, signal (`led0`) -> FPGA ball. With
    * `ledBoard` set, ONLY that board's LEDs: a module's own LED and a base
    * board's both call theirs led0, and merging by name would let whichever
    * came last win. Unset, every board's LEDs merged by name -- the original
    * merge, where a later board's entry wins. */
  def ledMapping: Map[String, String] = ledBoard match {
    case Some(_) =>
      ledSourceBoard.devices.filter(_.part == "LED").flatMap(_.mapping.flatMap {
        case (signal, ref) => resolvePin(ref).map(signal -> _)
      }).toMap
    case None => allPinMappings("LED")
  }

  /** LED active-high vs active-low */
  def ledActiveHigh: Boolean = ledSourceBoard.ledActiveHigh

  /** Width of the `led` port. */
  def ledCount: Int = ledSourceBoard.ledCount

  /** The LEDs that are not on the `led` port: those of the other boards, each with whether
    * a 1 lights it, board by board and by number. None where `ledBoard` names one: what a
    * module's LED pin meets on the board that the module is in, only that board knows. */
  def otherLeds: Seq[(String, Boolean)] =
    if (ledBoard.isDefined) Nil
    else for (b <- boards if b ne ledSourceBoard; d <- b.devices if d.part == "LED";
              (_, ref) <- d.mapping.toSeq.sortBy(_._1.dropWhile(!_.isDigit).toInt)) yield ref -> b.ledActiveHigh

  /** The buttons a program can have, `button0` up on each board's BUTTONS, board by board.
    * Each is 0 when pressed; the reset is a SWITCH, and not among them. */
  def buttons: Seq[String] =
    for (b <- boards; d <- b.devices if d.part == "BUTTONS"; i <- 0 until d.mapping.size) yield d.mapping(s"button$i")

  /** Reset-switch polarity, from the board that CARRIES the switch -- on a
    * module + base board that is the base board, not the FPGA's. Falls back to
    * the FPGA board, which is where every older assembly has its switch. */
  def resetActiveLow: Boolean =
    boards.find(_.devices.exists(d => d.part == "SWITCH" && d.mapping.contains("reset")))
      .getOrElse(fpgaBoard).resetActiveLow

  /** Total LED count across all boards in assembly */
  def totalLedCount: Int = allDevices.filter(_.part == "LED").flatMap(_.mapping.keys).size
}

object SystemAssembly {
  /** The assembly `boards/assemblies/<name>.toml` describes. An unknown name is
    * refused, with the known ones. */
  def named(name: String): SystemAssembly = BoardFiles.assembly(name)

  /** Every assembly there is a file for, by name. A unit in the setup names its
    * assemblies so (setup/units.toml, status item 173). */
  lazy val all: Seq[SystemAssembly] = BoardFiles.assemblyNames.map(named)
}
