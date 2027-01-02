// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.MemoryType

/**
 * What each of a board's lights shows (status item 245). JopTop connects them by it, and by it
 * Const.java and a platform's library know whether a program has one to switch.
 */
object BoardLights {
  sealed trait Light
  /** The bit that a core writes: com.jopdesign.hw.Led, SysDevice.wd. */
  case class OfCore(system: Int, core: Int) extends Light
  /** It blinks by the clock, whatever the cores do: the design is loaded, and out of its reset. */
  case object Heartbeat extends Light
  case object Dark extends Light
  /** Light i of the device that a program switches them with: com.jopdesign.hw.Leds. */
  case class OfProgram(light: Int) extends Light

  /** Light by light, as many as the board's `led` pins. Those the design leaves dark are
    * the Leds device's, if it has one. */
  def apply(config: JopConfig): Seq[Light] = {
    val own = ofDesign(config)
    val leds = config.systems.flatMap(_.effectiveDevices.values).find(_.deviceType == DeviceType.Leds)
    leds.fold(own) { d =>
      val here = d.int("count") - d.int("ownPins")
      require(here >= 0 && here <= own.count(_ == Dark), s"leds: ${d.int("count")} lights, ${d.int("ownPins")} of them on " +
        s"pins of their own, and the design leaves ${own.count(_ == Dark)} of its board's")
      val numbers = Iterator.range(0, here)
      own.map(l => if (l == Dark && numbers.hasNext) OfProgram(numbers.next()) else l)
    }
  }

  /** What the design itself shows. */
  def ofDesign(config: JopConfig): Seq[Light] = {
    val n = config.assembly.ledCount
    def lights(of: PartialFunction[Int, Light]) = Seq.tabulate(n)(of.applyOrElse(_, (_: Int) => Dark))
    if (config.systems.size > 1) lights { case i if i == n - 1 => OfCore(1, 0); case 0 => OfCore(0, 0) }
    else {
      val sys = config.system
      val memory = config.builtMemType(sys)
      if (memory != MemoryType.SDRAM_DDR3 && config.fpgaFamily.manufacturer.explicitClockPort) {
        // With one light and one core it is the heartbeat, which says more: that the program
        // runs is seen on the console.
        if (sys.cpuCnt > 1) lights { case i if i < sys.cpuCnt => OfCore(0, i) }
        else if (n > 1) lights { case 0 => OfCore(0, 0); case 1 => Heartbeat }
        else lights { case 0 => Heartbeat }
      } else lights {
        case 0 => OfCore(0, 0)
        case i if i == n - 1 => Heartbeat
        case i if i < sys.cpuCnt && memory != MemoryType.BRAM => OfCore(0, i)
      }
    }
  }

  /** How many cores have one, from core 0 on; of two systems, those of each. */
  def ofPrograms(config: JopConfig): Int = {
    val lights = apply(config).collect { case l: OfCore => l }.toSet
    config.systems.indices.map(s => Iterator.from(0).takeWhile(c => lights(OfCore(s, c))).size).min
  }
}
