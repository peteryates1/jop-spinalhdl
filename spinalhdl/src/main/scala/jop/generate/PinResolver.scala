// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._
import hw._

/** Pin assignment: maps an FPGA pin to a Verilog port name */
case class PinAssignment(fpgaPin: String, verilogPort: String)

/**
 * Shared pin resolution for constraint generators (QSF, XDC).
 *
 * Resolution chain:
 *   JopPorts.of (the requests JopTop makes its ports from): port -> deviceSignal
 *   BoardDevice.mapping: deviceSignal -> connectorRef
 *   SystemAssembly.resolvePin: connectorRef -> fpgaPin
 */
object PinResolver {

  /** The FPGA pin of the board clock the design takes in (`inputClock`).
    * Refuses a clock whose pin resolves to no FPGA pin: an unassigned clock
    * input is left for the fitter to place wherever it likes.
    *
    * Until 2026-11-02 this took the first `CLOCK_*` device of ANY board in the
    * assembly, while the frequency came from the first one on the FPGA board:
    * two lookups that agreed only because no other board declared a clock. */
  def clockFpgaPin(design: BoardDesign): String = {
    val c = design.inputClock
    design.assembly.resolvePin(c.pin).getOrElse(throw new IllegalArgumentException(
      s"${design.designName}: clock ${c.name} is on ${c.pin}, which is no FPGA pin of ${design.assembly.name}"))
  }

  /** The I/O standard a board states for top-level `port` itself, if any
    * (`Board.portIoStandards`): by the port's own name, else by its bus (`led`
    * for `led[2]`), else -- for the design's reset port, whatever the design
    * calls it -- by the board's `reset` entry. Every board of the assembly may
    * state one, and two that disagree are refused rather than resolved by
    * board order (status item 105).
    *
    * The reset fallback is the A-E115FB's DDR2 exerciser, which calls its
    * reset `rst_n`: keyed only by name, the pin got no standard and inherited
    * the device-wide 3.3 V in a 1.8 V bank (Error 169029). */
  def explicitIoStandard(design: BoardDesign, port: String): Option[IoStandard] = {
    val stated = design.assembly.boards.flatMap(_.portIoStandards).groupBy(_._1)
    val stds = stated.map { case (p, kvs) =>
      val distinct = kvs.map(_._2).distinct
      require(distinct.size == 1,
        s"${design.assembly.name}: its boards give port $p different I/O standards (${distinct.mkString(", ")})")
      p -> distinct.head
    }
    val bus = port.takeWhile(_ != '[')
    val viaReset = if (design.resetInput.exists(_.port == port)) stds.get("reset") else None
    stds.get(port).orElse(stds.get(bus)).orElse(viaReset)
  }

  /** The I/O standard of a port no board states one for: the FPGA board's
    * default (status item 104). The FPGA's board, not the first board: on a
    * module + base board the banks are the module's. A generator uses it where
    * a binding carries no standard of its own. */
  def defaultIoStandard(design: BoardDesign): IoStandard = design.assembly.fpgaBoard.ioStandard

  /** The internal pull the boards ask for on top-level `port`, if any
    * (`Board.portPulls`). Two boards that disagree are refused, as for an I/O
    * standard, rather than resolved by board order. */
  def pull(design: BoardDesign, port: String): Option[PortPull] = {
    val asked = design.assembly.boards.flatMap(_.portPulls.get(port)).distinct
    require(asked.size <= 1,
      s"${design.assembly.name}: its boards ask for different pulls on port $port (${asked.mkString(", ")})")
    asked.headOption
  }

  /** Resolve reset FPGA pin from SWITCH device's "reset" mapping */
  def resetFpgaPin(assembly: SystemAssembly): Option[String] =
    assembly.allDevices
      .filter(_.part == "SWITCH")
      .flatMap(_.mapping.get("reset"))
      .flatMap(assembly.resolvePin)
      .headOption

  /** Resolve LED pins, sorted by index: the LED request's bindings, as
    * PinAssignments (status item 216, step 3). */
  def ledPins(assembly: SystemAssembly): Seq[PinAssignment] =
    hw.binding.Request.bind(assembly, hw.binding.Resource("LED", assembly.ledMapping),
      Seq(JopPorts.leds(assembly.ledCount)), hw.binding.PinKind.Led)
      .map(b => PinAssignment(b.ball, b.port))

  /** The design's pins as records: every port bit a generator pins, with its
    * ball, its kind, and the I/O standard and pull the boards state for it
    * (status item 216, the binding). The board clock on the design's clock
    * port, the SDRAM clock and signals with SDR, the LEDs the design drives,
    * each device's pins, the reset and the parked ports: the set every
    * generator renders (step 2), and PinBindingTest holds each generator's
    * pins equal to it, for every preset and standalone design.
    *
    * LEDs and SDRAM follow the DESIGN, not the assembly: a board offering
    * seven LEDs and an SDRAM chip does not mean the design has seven LED ports
    * or any sdram_* ports. The reset comes from the same predicate JopTop
    * uses to decide whether the port exists (resetInput): omitting it left
    * the EP4CGX150's SW1 for Quartus to place wherever it liked (item 57),
    * and emitting it unconditionally would assign a port that does not exist
    * on the DDR2/DDR3 tops. (These were QsfGenerator's comments until it
    * rendered from the bindings, item 216.) */
  def bindings(design: BoardDesign): Seq[hw.binding.PinBinding] = {
    import hw.binding.{PinBinding, PinKind}
    val assembly = design.assembly
    def bind(a: PinAssignment, kind: PinKind) =
      PinBinding(a.verilogPort, a.fpgaPin, kind, explicitIoStandard(design, a.verilogPort),
        pull(design, a.verilogPort))
    // A record's standard: the board's for the port, or the design's request
    // (an HDMI pair's TMDS_33); two that disagree are refused.
    def enrich(b: PinBinding) = {
      val board = explicitIoStandard(design, b.port)
      require(board.isEmpty || b.ioStandard.isEmpty || board == b.ioStandard,
        s"${design.designName}: the board gives ${b.port} ${board.get}, the design asks for ${b.ioStandard.get}")
      b.copy(ioStandard = board.orElse(b.ioStandard), pull = pull(design, b.port))
    }
    // A device's records keep their request's electrical choices (drive,
    // default pull) through devicePins' PinAssignments.
    val deviceRequests: Map[String, hw.binding.PortRequest] =
      design.devices.values.toSeq.flatMap(d => JopPorts.of(d, assembly.fpgaFamily.manufacturer).toSeq.flatten)
        .flatMap(r => r.bits.map(_._1 -> r)).toMap
    def withChoices(b: PinBinding) = deviceRequests.get(b.port).fold(b)(r =>
      b.copy(drive = r.drive, defaultPull = r.defaultPull))
    // The board clock's request: the port JopTop and the standalone tops make.
    val clock = hw.binding.Request.bind(assembly, JopPorts.clockResource(design.inputClock),
      Seq(JopPorts.clock(design.inputClock, design.clockPort)), PinKind.Clock).map(enrich)
    // The SDR SDRAM, with SDR only: the chip's clock, and the requests JopTop
    // names its SdramInterface by (JopPorts.sdram). A port the board parks
    // instead of wiring (Board.parkedPins) binds as Parked.
    val (sdramClk, sdram) =
      if (!design.usesSdr) (Seq.empty, Seq.empty)
      else {
        val md = assembly.memoryDevices.map(_._2).find(_.memType == MemoryType.SDRAM_SDR).getOrElse(
          throw new IllegalArgumentException(s"${design.designName} uses SDR SDRAM, but ${assembly.name} has none"))
        val chip = hw.binding.Resource.device(assembly, md.name)
        (hw.binding.Request.bind(assembly, chip, Seq(JopPorts.sdramClock), PinKind.SdramClock).map(enrich),
         hw.binding.Request.bind(assembly, chip, JopPorts.sdram(jop.memory.SdramDeviceInfo.layoutFor(md)).map(_._2),
           PinKind.Sdram, assembly.boards.flatMap(_.parkedPins).toMap).map(enrich))
      }
    // The LED request (JopPorts.leds) JopTop makes its `led` port from.
    val leds = hw.binding.Request.bind(assembly, hw.binding.Resource("LED", assembly.ledMapping),
      Seq(JopPorts.leds(design.ledCount)), PinKind.Led).map(enrich)
    val devices = devicePins(assembly, design.devices).map(bind(_, PinKind.Device)).map(withChoices)
    val reset = design.resetInput.map(r => bind(PinAssignment(r.pin, r.port), PinKind.Reset(r.activeLow))).toSeq
    // Ports the design has but the board does not wire (Board.parkedPins),
    // those no request above has bound. Gated on the interface, not merely on
    // the board declaring them: an sdram_* port exists only when the design
    // uses SDR, and then the SDRAM's request binds it.
    val bound = (clock ++ sdramClk ++ leds ++ sdram ++ devices ++ reset).map(_.port).toSet
    val parked = assembly.boards.flatMap(_.parkedPins).filterNot {
      case (port, _) => (port.startsWith("sdram_") && !design.usesSdr) || bound(port)
    }.map { case (port, ref) =>
      val ball = assembly.resolvePin(ref).getOrElse(
        sys.error(s"parked pin $port -> $ref does not resolve on ${assembly.name}"))
      bind(PinAssignment(ball, port), PinKind.Parked)
    }
    clock ++ sdramClk ++ leds ++ sdram ++ devices ++ reset ++ parked
  }

  /** Resolve device pins. Each device with a devicePart binds the ports
   *  JopTop makes for it (JopPorts.of, `Request.bind`; status item 216,
   *  step 3), and a signal the board cannot give it is refused. A device type
   *  without top-level pins (a Custom type, which a board's own package
   *  wires) has none. */
  def devicePins(assembly: SystemAssembly,
                 devices: Map[String, DeviceInstance]): Seq[PinAssignment] =
    devices.values.toSeq.flatMap { inst =>
      for {
        part <- inst.devicePart.toSeq
        requests <- JopPorts.of(inst, assembly.fpgaFamily.manufacturer).toSeq
        b <- hw.binding.Request.bind(assembly, part, requests, hw.binding.PinKind.Device)
      } yield PinAssignment(b.ball, b.port)
    }
}
