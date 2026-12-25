// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._
import hw._
import hw.binding.PinBinding

/**
 * Quartus .qsf Pin Assignment Generator
 *
 * Generates set_location_assignment and set_global_assignment lines
 * from JopConfig. Every pin and its I/O standard come from the design's
 * bindings (hw.binding.PinBinding, PinResolver.bindings; status item 216).
 */
object QsfGenerator {

  /** Refuses a design on another vendor's part: given the A-E115FB, the XDC
    * generator once wrote Vivado constraints for a Cyclone IV E (status item
    * 173). Every entry point that renders a design's pins calls it -- the
    * Quartus project too, which reached it only through `pinAssignments`
    * until the generators took records (status item 216, step 2). */
  def requireAltera(config: BoardDesign): Unit =
    require(config.fpgaFamily.manufacturer == Manufacturer.Altera,
      s"QsfGenerator writes Quartus assignments, for Altera parts; ${config.designName} is on " +
        s"${config.fpga.name} (${config.fpgaFamily.manufacturer})")

  /** The design's pins as PinAssignments, for the tests that read them; the
    * generators render the records themselves. */
  def pinAssignments(config: BoardDesign): Seq[PinAssignment] = {
    requireAltera(config)
    // The design's bindings, in their order: clock, SDRAM clock, LEDs, SDRAM,
    // devices, reset (status item 216). The rules they follow -- LEDs and
    // SDRAM from the design, the reset from JopTop's own predicate (item 57)
    // -- are PinResolver.bindings'. A parked pin, which no Altera board has,
    // would be assigned as the XDC and LPF assign theirs.
    PinResolver.bindings(config).map(b => PinAssignment(b.ball, b.port))
  }

  /** Quartus wants `PIN_A5`; board data does not always say so.
    *
    * Altera board entries are written both ways -- `PIN_B14` on the EP4CGX150,
    * bare `A5` on the A-E115FB -- because the Xilinx and Lattice boards in the
    * same table legitimately use bare names and the convention blurred. A bare
    * name is not rejected by Quartus: `set_location_assignment A5` names a
    * different KIND of location, so the pin silently goes unassigned and the
    * fitter places the port wherever it likes. Normalised here, in the only
    * generator that emits .qsf, so the data cannot get it wrong. */
  private def pinName(p: String): String =
    if (p.startsWith("PIN_")) p else s"PIN_$p"

  /** Format pin assignments as Quartus TCL.
    *
    * Refuses a record with a pull: no Altera board asks for one and this
    * renders none (hw.PortPull), so dropping it would leave floating the
    * input a board asked to pull. */
  def toQsf(pins: Seq[PinBinding]): String = {
    pins.find(_.pull.isDefined).foreach { b =>
      throw new IllegalArgumentException(
        s"${b.port} asks for a ${b.pull.get} pull, and QsfGenerator renders no pull")
    }
    pins.map(b => s"set_location_assignment ${pinName(b.ball)} -to ${b.port}").mkString("\n")
  }

  /** Per-port I/O standards, for boards where one default is wrong.
    *
    * The A-E115FB is the case that needed it: its clock, reset and LEDs sit in
    * banks shared with the 1.8 V DDR2 interface while the CH340 is 3.3 V, so a
    * single board-wide default cannot describe it. Keyed by port name; a bare
    * name covers a bus, so `led` applies to `led[0]`..`led[3]`. */
  def toIoStandards(pins: Seq[PinBinding]): String = {
    // Only the ports a board states a standard for: the rest take the
    // device-wide one (globalAssignments, QuartusProject), which is the FPGA
    // board's default. The record's standard is the lookup the XDC and LPF
    // use too, including the fallback that gives a reset port the board's
    // "reset" entry whatever the design calls it (PinResolver.explicitIoStandard).
    pins.flatMap { b =>
      b.ioStandard.map { std =>
        s"""set_instance_assignment -name IO_STANDARD "${std.quartusName}" -to ${b.port}"""
      }
    }.mkString("\n")
  }

  /** GMII/MII receive inputs, captured in the I/O element.
    *
    * The PHY launches RXD, RX_DV and RX_ER on RX_CLK and the MAC captures them
    * on the next edge: a source-synchronous bus whose margin is whatever the
    * capture path does not spend. FAST_INPUT_REGISTER puts each capture flop
    * in its pin's I/O element, so every bit sees the same short, fixed delay;
    * left to the fitter they sit in the fabric at whatever distance it chose.
    *
    * The hand-written project sourced rtl8211eg_gmii.qsf for this (ffa1982,
    * 2026-03-01) and the generated one dropped it (9dfd889, 2026-08-26). On
    * Vivado, XdcGenerator does the same with IOB TRUE (the hand-written
    * rtl8211eg_gmii.* files are gone since f7e435f).
    *
    * GMII and MII only: RGMII is captured on both edges, in DDIO registers,
    * which this assignment does not describe. Keyed off the pin assignments,
    * so it names only ports the design has. Which ports is JOP's choice
    * (JopConstraints.qsfInputRegisters; status item 216, step 4.3); this
    * renders them. */
  def ethRxCapture(config: BoardDesign, pins: Seq[PinBinding]): String =
    inputRegisters(JopConstraints.qsfInputRegisters(config, pins))

  /** Each port's input flop in its I/O element: FAST_INPUT_REGISTER. */
  def inputRegisters(ports: Seq[String]): String =
    ports.map(p => s"set_instance_assignment -name FAST_INPUT_REGISTER ON -to $p").mkString("\n")

  /** Generate global assignments (FAMILY, DEVICE, TOP_LEVEL_ENTITY) */
  def globalAssignments(config: BoardDesign): String = {
    val fpga = config.fpga
    val family = fpga.family.quartusFamilyName
    Seq(
      s"""set_global_assignment -name FAMILY "$family"""",
      s"set_global_assignment -name DEVICE ${fpga.name}",
      s"set_global_assignment -name TOP_LEVEL_ENTITY ${config.entityName}",
      s"""set_global_assignment -name STRATIX_DEVICE_IO_STANDARD "${deviceIoStandard(config).quartusName}""""
    ).mkString("\n")
  }

  /** Quartus's device-wide I/O standard: the FPGA board's default, which a
    * per-port standard overrides (status item 104). */
  def deviceIoStandard(config: BoardDesign): IoStandard = config.assembly.fpgaBoard.ioStandard

  /** The pin assignments alone, for a hand-written .qsf to include
    * (QsfGeneratorMain --pins-only). */
  def pinsOnly(config: BoardDesign): String = {
    requireAltera(config)
    "# Generated by JOP QsfGenerator (--pins-only). Included from the .qsf via\n" +
    "# set_global_assignment -name SOURCE_TCL_SCRIPT_FILE. Do not hand-edit.\n" +
    s"# Assembly: ${config.assembly.name}  System: ${config.designName}\n\n" +
    toQsf(PinResolver.bindings(config)) + "\n"
  }

  /** Generate complete QSF pin assignment file, from the design's bindings. */
  def generate(config: BoardDesign): String = generate(config, PinResolver.bindings(config))

  /** Generate complete QSF pin assignment file, its pins from `pins`. */
  def generate(config: BoardDesign, pins: Seq[PinBinding]): String = {
    requireAltera(config)
    val globals = globalAssignments(config)

    val sb = new StringBuilder
    sb.append("# Generated by JOP QsfGenerator\n")
    sb.append("# Assembly: ").append(config.assembly.name).append("\n")
    sb.append("# System: ").append(config.designName).append("\n\n")

    sb.append("# Global assignments\n")
    sb.append(globals).append("\n\n")

    sb.append("# Pin assignments\n")
    sb.append(toQsf(pins)).append("\n")

    sb.toString
  }
}

/** Print, or write, the generated Quartus assignments for a preset.
  *
  * `--pins-only` emits just the `set_location_assignment` lines, for inclusion
  * from a hand-written .qsf via
  *
  *     set_global_assignment -name SOURCE_TCL_SCRIPT_FILE generated/pins.tcl
  *
  * WHY THE SPLIT, when the Vivado side simply replaced the whole file. An .xdc
  * holds only constraints; a .qsf holds the whole PROJECT -- the source file
  * list, the SDC reference, junction temperatures, core voltage, configuration
  * pin settings and the SignalTap VIRTUAL_PIN assignments. Fifty such lines in
  * `jop_sdram.qsf` alone, none of which the config knows about. Generating the
  * pins and leaving the project settings hand-written splits it exactly along
  * the line of what JopConfig actually describes.
  *
  * `--write <path>` follows XdcGeneratorMain and ConstGeneratorMain.
  */
object QsfGeneratorMain extends App {
  import jop.system.JopTopVerilog
  // RESOLVE THE ARGUMENT. This used to be `val base = JopConfig.ep4cgx150Serial`
  // unconditionally, so every sibling main took a preset name and this one
  // silently discarded it and emitted EP4CGX150 pins for whatever you asked
  // for. Nothing invokes it today, which is exactly why it went unnoticed --
  // and why it is cheap to correct before something does.
  private val switches = Set("--dbfpga", "--pins-only", "--write")
  private val presetArgs = {
    val w = args.indexOf("--write")
    args.zipWithIndex.filterNot { case (a, i) =>
      switches.contains(a) || (w >= 0 && i == w + 1)
    }.map(_._1)
  }
  val base = JopTopVerilog.resolvePreset(
    presetArgs.headOption.getOrElse(
      sys.error(
        "no preset given. Pass the preset name as the first argument.\n" +
        "There is deliberately no default: this main writes a pin file, and a\n" +
        "default silently produces a WELL-FORMED .qsf for the wrong board at\n" +
        "the path --write names, which then builds.")),
    presetArgs)
  // Daughter board peripherals for pin reservation
  val dbPeripherals = Map(
    "eth" -> DeviceInstance(DeviceType.Ethernet,
      params = Map("gmii" -> true, "phyDataWidth" -> 8),
      devicePart = Some("RTL8211EG")),
    "sdNative" -> DeviceInstance(DeviceType.SdNative,
      devicePart = Some("SD_CARD")))
  val vga = Map(
    "vga" -> DeviceInstance(DeviceType.VgaDma, devicePart = Some("VGA")))
  // Daughter-board peripherals only when the daughter board is in play. They
  // used to be added unconditionally "for pin reservation", which put ~36
  // assignments for Ethernet and SD ports onto presets that do not instantiate
  // them -- harmless as reservation, wrong as a description of the build.
  val extraDevices = if (args.contains("--dbfpga")) dbPeripherals ++ vga else Map.empty[String, DeviceInstance]
  val config = base.copy(systems = Seq(
    base.system.copy(devices = base.system.devices ++ extraDevices)))

  private val pinsOnly = args.contains("--pins-only")
  private val writeIdx = args.indexOf("--write")
  private val outPath =
    if (writeIdx >= 0 && args.length > writeIdx + 1) Some(args(writeIdx + 1)) else None

  private val body =
    if (pinsOnly) QsfGenerator.pinsOnly(config)
    else QsfGenerator.generate(config)

  outPath match {
    case Some(path) =>
      val f = new java.io.File(path)
      Option(f.getParentFile).foreach(_.mkdirs())
      val w = new java.io.PrintWriter(f)
      try w.print(body) finally w.close()
      println(s"Wrote $path")
    case None => println(body)
  }
}
