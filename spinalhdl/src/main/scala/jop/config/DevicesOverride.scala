// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.{PllDefinition, PllRole}

/**
 * `with=<device>:<preset>,...`: a device as another preset for the same board has it, and
 * `with=<device>:no`, none (status item 231).
 *
 * WHICH DEVICES A BOARD CAN HAVE, on which part of it, in which of its modes and with which
 * clocks, its presets say already, and each has been built and run. So nothing is made up
 * here: a device is taken from one of them whole, with the outputs of the PLL that are its
 * own (DeviceType.clocks). What it does to the fit and the timing, only the build can say.
 */
object DevicesOverride {
  val None = "no"

  /** The device `name` as `preset` has it. */
  case class From(name: String, preset: String, device: DeviceInstance, plls: Seq[PllDefinition])

  /** All that the presets for `c`'s board have, but consoles. */
  def offered(c: JopConfig, everywhere: Seq[PresetFiles] = PresetFiles.everywhere): Seq[From] =
    for (files <- everywhere; preset <- files.of(c.assembly.name); config = files.read(preset).get if config.systems.size == 1;
         (name, d) <- config.systems.head.devices if d.deviceType != DeviceType.Uart)
      yield From(name, preset, d, clocks(config.systems.head.plls, d.deviceType.clocks))

  /** The part of `plls` that makes `roles`. */
  private[config] def clocks(plls: Seq[PllDefinition], roles: Set[PllRole]): Seq[PllDefinition] =
    plls.map(p => p -> p.outputs.filter(o => roles(o.role))).collect { case (p, os) if os.nonEmpty => p.copy(outputs = os) }

  def apply(c: JopConfig, spec: String, everywhere: Seq[PresetFiles] = PresetFiles.everywhere): JopConfig = {
    require(c.systems.size == 1, s"with=$spec: ${c.designName} has ${c.systems.size} systems, and nothing says whose the device is")
    val pairs = spec.split(",").filter(_.nonEmpty).map(_.split(":") match {
      case Array(d, p) if d.nonEmpty && p.nonEmpty => d -> p
      case _ => throw new IllegalArgumentException(s"with=$spec: each entry is <device>:<preset>, or <device>:$None")
    })
    lazy val there = offered(c, everywhere)
    pairs.foldLeft(c) { case (now, (name, preset)) =>
      def no(why: String) = throw new IllegalArgumentException(s"with=$name:$preset: $why")
      val s = now.systems.head
      for (d <- s.devices.get(name) if d.deviceType == DeviceType.Uart) no("it is the console, which uart= moves")
      val without = s.devices.get(name).fold(s) { d =>
        s.copy(devices = s.devices - name, plls = s.plls.filterNot(p => p.outputs.forall(o => d.deviceType.clocks(o.role)))
          .map(p => p.copy(outputs = p.outputs.filterNot(o => d.deviceType.clocks(o.role)))))
      }
      val made =
        if (preset == None) {
          if (!s.devices.contains(name)) no(s"the design has no $name")
          without
        } else {
          val from = there.find(f => f.name == name && f.preset == preset).getOrElse {
            val others = there.filter(_.name == name).map(_.preset)
            everywhere.flatMap(f => f.find(preset).map(_ => f.read(preset).get)).headOption match {
              case Some(other) if other.assembly.name != c.assembly.name => no(s"$preset is for ${other.assembly.name}, and this design for ${c.assembly.name}")
              case Some(_) => no(s"$preset has no $name; " + (if (others.isEmpty) s"no preset for ${c.assembly.name} has" else s"${others.mkString(", ")} ${if (others.size == 1) "has" else "have"}"))
              case _       => no(s"there is no preset $preset")
            }
          }
          for ((other, d) <- without.devices; part <- d.devicePart if from.device.devicePart.contains(part))
            no(s"the board's $part is $other's; with=$other:$None takes that out")
          without.copy(devices = without.devices + (name -> from.device), plls = from.plls.foldLeft(without.plls)(add))
        }
      now.copy(systems = Seq(made))
    }
  }

  /** `more` beside `plls`: in the PLL it was in, which goes by its module's name, or in
    * the one that makes the design's own clock, or for itself. */
  private def add(plls: Seq[PllDefinition], more: PllDefinition): Seq[PllDefinition] = {
    val same = plls.indexWhere(_.module == more.module)
    if (same >= 0) plls.updated(same, plls(same).copy(outputs = plls(same).outputs ++ more.outputs))
    else plls :+ more
  }
}
