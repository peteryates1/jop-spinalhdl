// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import hw.{FpgaDevice, IoStandard, Manufacturer}

/**
 * Quartus assignments from records (status item 216, step 4.4): the pins, the
 * per-port I/O standards, the input registers a design asks for, and the
 * device-wide settings. A project script places them; this knows Quartus's
 * syntax and no design's port names.
 */
object Qsf {
  /** Quartus wants `PIN_A5`; board data does not always say so. A bare name
    * is not rejected by Quartus: `set_location_assignment A5` names a
    * different KIND of location, so the pin silently goes unassigned and the
    * fitter places the port wherever it likes. Normalised here, the one
    * place that writes Quartus locations. */
  def pinName(p: String): String = if (p.startsWith("PIN_")) p else s"PIN_$p"

  /** One location assignment per record. Refuses a record with a board's
    * pull: no Altera board asks for one and this renders none, so dropping
    * it would leave floating the input a board asked to pull. */
  def pinLines(pins: Seq[PinBinding]): String = {
    pins.find(_.pull.isDefined).foreach { b =>
      throw new IllegalArgumentException(
        s"${b.port} asks for a ${b.pull.get} pull, and QsfGenerator renders no pull")
    }
    pins.map(b => s"set_location_assignment ${pinName(b.ball)} -to ${b.port}").mkString("\n")
  }

  /** The per-port I/O standards a board states; the rest take the
    * device-wide one (`globalAssignments`). */
  def ioStandardLines(pins: Seq[PinBinding]): String =
    pins.flatMap { b =>
      b.ioStandard.map(std =>
        s"""set_instance_assignment -name IO_STANDARD "${std.nameFor(Manufacturer.Altera)}" -to ${b.port}""")
    }.mkString("\n")

  /** Each port's input flop in its I/O element: FAST_INPUT_REGISTER. */
  def inputRegisterLines(ports: Seq[String]): String =
    ports.map(p => s"set_instance_assignment -name FAST_INPUT_REGISTER ON -to $p").mkString("\n")

  /** FAMILY, DEVICE, TOP_LEVEL_ENTITY and the device-wide I/O standard. */
  def globalAssignments(fpga: FpgaDevice, entity: String, deviceStd: IoStandard): String =
    Seq(
      s"""set_global_assignment -name FAMILY "${fpga.family.quartusFamilyName}"""",
      s"set_global_assignment -name DEVICE ${fpga.name}",
      s"set_global_assignment -name TOP_LEVEL_ENTITY $entity",
      s"""set_global_assignment -name STRATIX_DEVICE_IO_STANDARD "${deviceStd.nameFor(Manufacturer.Altera)}""""
    ).mkString("\n")
}
