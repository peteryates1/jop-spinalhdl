// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._
import hw._
import hw.binding.{PinBinding, PinKind}

/**
 * Lattice .lpf constraint generator — the ECP5 / open-source flow.
 *
 * The third rendering of the same board data, after QsfGenerator (Quartus) and
 * XdcGenerator (Vivado). It exists because the Colorlight i5 was the last board
 * whose build read a HAND-WRITTEN constraint file: its RTL, bitstream and .jop
 * images were all generated, but `nextpnr --lpf` still took pins from a file
 * whose own header said "Mirrored in Board.ColorlightI5 ... keep the two in
 * step". A generated flow that reads a hand-maintained file is not testing the
 * generator, and "keep the two in step" is a promise no build checks.
 *
 * AN .LPF IS THREE FILES IN ONE, which is what makes it different from the
 * other two renderings:
 *
 *   LOCATE COMP   pin assignment      (as .qsf / .xdc PACKAGE_PIN)
 *   IOBUF  PORT   I/O attributes      (as .qsf / .xdc IOSTANDARD + DRIVE)
 *   FREQUENCY /   timing              (as .sdc / .xdc create_clock)
 *   BLOCK ...
 *
 * The timing third is NOT written here -- it comes from TimingConstraints,
 * which already renders itself to .lpf, so the one timing model still serves
 * all three toolchains.
 *
 * WHAT IS CONFIG AND WHAT IS RENDERING. Pins, I/O standard and parked ports are
 * board FACTS and live in `Board`; this renders them from the design's records
 * (hw.binding.PinBinding, PinResolver.bindings; status item 216, step 2).
 * Drive strength and pull mode are decisions about how to drive a given class
 * of signal on this technology, so they are made here -- an input that needs a
 * defined idle level gets a pull-up, a memory bus gets the strong drive, a
 * strapped-off port gets the weak one. The exception is a pull a BOARD asks
 * for (Board.portPulls, carried by the records): an input its PCB leaves
 * floating, which XdcGenerator applies too.
 *
 * Until 2026-10-27 this placed only the UART, LEDs and SDRAM, and ignored
 * portPulls -- right for the i5's ext board, the only ECP5 assembly then. The
 * i5 on the Atari base board has a reset button with no board pull-up and an
 * RGMII PHY, and a build of it would have left `resetn` floating and every
 * `e_*` port for nextpnr to put anywhere (ColorlightDbI5EthTest).
 */
object LpfGenerator {

  /** Drive strength in mA, by signal class. Memory buses and the UART
    * transmitter drive real loads; a parked or indicator output does not. */
  private def driveFor(port: String): Option[Int] =
    if (port.startsWith("sdram_DQM") ||
        port == "sdram_CKE" || port == "sdram_CSn") Some(4)
    else if (port.startsWith("sdram_")) Some(8)
    else if (port.startsWith("led")) Some(4)
    else if (port == "ser_txd") Some(8)
    else None

  /** Pull mode. The UART receive line must not float when nothing is driving
    * it -- a floating RX reads as a stream of framing errors rather than as
    * silence. Everything else is driven, so it is pulled NONE explicitly
    * rather than left to the tool's default. `clockPort` is the design's
    * (`BoardDesign.clockPort`). */
  private def pullFor(port: String, clockPort: String): Option[String] =
    if (port == "ser_rxd") Some("UP")
    else if (port == clockPort || port.startsWith("led")) Some("NONE")
    else None

  private def locate(port: String, pin: String): String =
    s"""LOCATE COMP "$port" SITE "$pin";\n"""

  private def iobuf(port: String, ioStandard: String, clockPort: String,
                    boardPull: Option[String]): String = {
    val attrs = boardPull.orElse(pullFor(port, clockPort)).map(m => s"PULLMODE=$m").toSeq ++
                Seq(s"IO_TYPE=$ioStandard") ++
                driveFor(port).map(d => s"DRIVE=$d").toSeq
    s"""IOBUF  PORT "$port" ${attrs.mkString(" ")};\n"""
  }

  private def pin(port: String, site: String, ioStandard: String, clockPort: String,
                  boardPull: Option[String]): String =
    locate(port, site) + iobuf(port, ioStandard, clockPort, boardPull)

  /** The design's constraints, from its own bindings. */
  def generate(config: BoardDesign): String = generate(config, PinResolver.bindings(config))

  /** The design's constraints. Every LOCATE and IOBUF renders a record of
    * `pins`, its I/O standard and pull included; the timing still comes from
    * the design. PinBindingTest hands it records the board does not give and
    * holds the file to them. */
  def generate(config: BoardDesign, pins: Seq[PinBinding]): String = {
    require(config.fpgaFamily.manufacturer == Manufacturer.Lattice,
      s"LpfGenerator writes nextpnr constraints, for Lattice parts; ${config.designName} is on " +
        s"${config.fpga.name} (${config.fpgaFamily.manufacturer})")
    val assembly = config.assembly
    val sb = new StringBuilder
    // Each port's I/O standard is the record's, else the FPGA board's default,
    // as the QSF and XDC have it (status item 104). This read the FPGA board's
    // default only, so a per-port standard never reached it.
    // A pull the record carries (Board.portPulls) wins over this file's
    // per-class default, on every port. Before the records (status item 216)
    // only the reset and device ports took a board's pull; no board asks for
    // one anywhere else.
    def place(b: PinBinding): String =
      pin(b.port, b.ball, b.ioStandard.getOrElse(PinResolver.defaultIoStandard(config)).lpfName,
        config.clockPort, b.pull.map(_.lpfName))

    sb.append("# Generated by JOP LpfGenerator -- do not hand-edit.\n")
    sb.append(s"# Assembly: ${assembly.name}\n")
    sb.append(s"# System:   ${config.designName}\n")
    sb.append(s"# FPGA:     ${config.fpga.name}\n")
    sb.append("\n")

    // Timing, from the one model the other two toolchains also render.
    sb.append(TimingConstraints.forConfig(config).toLpf)
    sb.append("\n")

    val clockPin = PinBinding.one(pins, PinKind.Clock, config.designName)
    require(clockPin.port == config.clockPort,
      s"${config.designName}: the clock is bound on ${clockPin.port} but timed on ${config.clockPort}")
    sb.append("# Clock\n").append(place(clockPin)).append("\n")

    pins.foreach { b =>
      b.kind match {
        case PinKind.Reset(activeLow) =>
          sb.append(s"# Reset (active ${if (activeLow) "low" else "high"})\n")
          sb.append(place(b)).append("\n")
        case _ =>
      }
    }

    val driverPins = pins.filter(_.kind == PinKind.Device)
    val uart = driverPins.filter(_.port.startsWith("ser_"))
    if (uart.nonEmpty) {
      sb.append("# UART\n")
      uart.sortBy(_.port).foreach(p => sb.append(place(p)))
      sb.append("\n")
    }

    // Every other device's pins -- Ethernet today -- as XdcGenerator places them.
    val others = driverPins.filterNot(_.port.startsWith("ser_"))
    if (others.nonEmpty) {
      sb.append("# Devices\n")
      others.sortBy(p => (busName(p.port), busIndex(p.port))).foreach(p => sb.append(place(p)))
      sb.append("\n")
    }

    val leds = pins.filter(_.kind == PinKind.Led)
    if (leds.nonEmpty) {
      sb.append("# LEDs\n")
      leds.foreach(p => sb.append(place(p)))
      sb.append("\n")
    }

    // SDR SDRAM, and only when the SYSTEM uses it -- a board can carry the chip
    // without this design driving it. Same guard as XdcGenerator, for the same
    // reason: constraints for ports the design does not have are a warning, not
    // an error, and warnings scroll past.
    // PinResolver.bindings applies that gate: with no SDR, no SDRAM records.
    val sdramPins = pins.filter(_.kind == PinKind.Sdram)
    val sdramClk = pins.find(_.kind == PinKind.SdramClock)
    if (sdramPins.nonEmpty || sdramClk.isDefined) {
      sb.append("# SDR SDRAM\n")
      sdramClk.foreach(b => sb.append(place(b)))
      sdramPins.sortBy(p => (busName(p.port), busIndex(p.port))).foreach(p => sb.append(place(p)))
      sb.append("\n")
    }

    // Parked ports exist only if the design HAS the interface they belong to.
    // The BRAM-stage i5 has no sdram_* ports at all, and emitting them there
    // constrains ports that do not exist -- the same trap the SDRAM guard above
    // exists for. PinResolver.bindings gates them on the interface, not merely
    // on the board declaring them, and resolves them through the assembly: on
    // a module + base board the base board says which SODIMM pins are free and
    // the module says which balls those are.
    val parked = pins.filter(_.kind == PinKind.Parked)
    if (parked.nonEmpty) {
      sb.append("# Ports the design has but this board does not wire -- see\n")
      sb.append("# Board.parkedPins for why these get a ball at all.\n")
      parked.sortBy(b => (busName(b.port), busIndex(b.port))).foreach(b => sb.append(place(b)))
      sb.append("\n")
    }

    sb.toString
  }

  private def busName(port: String): String = port.takeWhile(_ != '[')
  private def busIndex(port: String): Int =
    port.dropWhile(_ != '[').drop(1).takeWhile(_ != ']').toIntOption.getOrElse(-1)
}

/** Writes the .lpf for a preset. `--write <path>`, or stdout. */
object LpfGeneratorMain extends App {
  import jop.system.JopTopVerilog
  val preset = args.headOption.getOrElse(
  sys.error(
    "no preset given. Pass the preset name as the first argument.\n" +
    "There is deliberately no default: this main writes a constraint or\n" +
    "project file, and a default silently produces a WELL-FORMED file for\n" +
    "the wrong board at the path --write names, which then builds."))
  val writeIdx = args.indexOf("--write")
  val outPath = if (writeIdx >= 0 && args.length > writeIdx + 1) Some(args(writeIdx + 1)) else None
  val cfgArgs = args.zipWithIndex.filterNot { case (a, i) =>
    a == "--write" || (writeIdx >= 0 && i == writeIdx + 1)
  }.map(_._1)
  val config = JopTopVerilog.resolvePreset(preset, cfgArgs)
  val text = LpfGenerator.generate(config)
  outPath match {
    case Some(p) =>
      new java.io.File(p).getParentFile.mkdirs()
      val w = new java.io.PrintWriter(p); w.print(text); w.close()
      println(s"Wrote $p")
    case None => print(text)
  }
}
