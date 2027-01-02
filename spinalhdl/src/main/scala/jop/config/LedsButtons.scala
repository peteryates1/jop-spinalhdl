// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import jop.generate.PinResolver

/** `leds`: the board's lights that the design does not use itself, as a device that a
  * program switches them with. Which those are BoardLights says: the program light and the
  * heartbeat stay, and with more cores there are fewer left. A daughter board's come after
  * the FPGA board's. */
object LedsOverride {
  def apply(c: JopConfig): JopConfig = {
    PanelDevice.check("leds", "lights", c)
    val onLed = BoardLights.ofDesign(c).count(_ == BoardLights.Dark)
    val others = c.assembly.otherLeds.size
    require(onLed + others > 0, s"leds: the design uses all of the board's lights itself, " +
      s"${BoardLights.ofDesign(c).size} on ${c.assembly.name}. Its programs switch the first with com.jopdesign.hw.Led, if it has one")
    PanelDevice.add("leds", c, DeviceInstance(DeviceType.Leds, Map("count" -> (onLed + others).min(32), "ownPins" -> others.min(32 - onLed)), Some("LED")))
  }
}

/** `buttons`: the board's buttons but the reset, as a device. */
object ButtonsOverride {
  def apply(c: JopConfig): JopConfig = {
    PanelDevice.check("buttons", "buttons", c)
    val n = c.assembly.buttons.size
    require(n > 0, s"buttons: ${c.assembly.name} has no button for a program, as its file in boards/ has it")
    PanelDevice.add("buttons", c, DeviceInstance(DeviceType.Buttons, Map("count" -> n.min(32)), Some("BUTTONS")))
  }
}

private object PanelDevice {
  def check(switch: String, what: String, c: JopConfig): Unit = {
    require(c.systems.size == 1, s"$switch: ${c.designName} has ${c.systems.size} systems, and nothing says whose the $what are")
    require(!c.systems.head.devices.contains(switch), s"$switch: the design has a device of that name already")
  }

  /** `c` with `d` too, unless one of its pins is another port's. */
  def add(name: String, c: JopConfig, d: DeviceInstance): JopConfig = {
    val made = c.copy(systems = c.systems.map(s => s.copy(devices = s.devices + (name -> d))))
    val taken = PinResolver.bindings(c).map(b => b.ball -> b.port).toMap
    for (b <- PinResolver.bindings(made) if b.port.startsWith(s"$name["); by <- taken.get(b.ball))
      throw new IllegalArgumentException(s"$name: the design has a port on the same pin already: $by, on ${b.ball}")
    made
  }
}
