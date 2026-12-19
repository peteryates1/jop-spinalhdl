// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import jop.config._

/**
 * Everything `fpga/scripts/hw_verify.py` needs to put a build on real hardware,
 * emitted from the config so the script itself knows nothing about boards.
 *
 * WHY IT EXISTS. Hardware verification was done by hand three times in one
 * session and got a different incantation each time -- wrong bitstream path on
 * one board, wrong probe selection on another (two dirtyJtag probes are
 * attached, and a bare `-c dirtyJtag` takes whichever enumerated first), and a
 * guessed console alias on a third, which resolved to nothing and was reported
 * as a broken board. All three are the same defect: board facts restated at the
 * point of use instead of derived.
 *
 * The aliases are deliberately NOT resolved here. `jtag_probe_map` and
 * `usb_serial_map` own that, they resolve by SERIAL because port paths move on
 * every replug, and duplicating their tables in Scala would be a second copy
 * that goes stale. This emits the alias; the script resolves it, and refuses to
 * run if it does not resolve.
 */
object HwVerifyDescriptor {

  /** `access` is how the unit is reached, from its board instance (status
    * items 173, 174); without one there is no probe or console to name. */
  def generate(config: BoardDesign, preset: String, args: Seq[String],
               access: Option[UnitAccess] = None,
               instance: Option[String] = None, identity: Option[NetIdentity] = None): String = {
    val assembly = config.assembly
    val reach = access.getOrElse(UnitAccess())
    // The FPGA's board for its name and family; probe, console and loader are
    // the unit's.
    val board = assembly.fpgaBoard
    val layout = BuildLayout.default
    val cfgDir = layout.configDir(preset, args)

    // Each system's devices and core count. A JopConfig has one system or
    // more -- the Wukong dual builds have two, each with its own UART -- and
    // `config.devices` refuses the latter, which is why this used to die on
    // them; an exerciser has devices and no cores.
    val systems: Seq[(String, Map[String, DeviceInstance], Option[Int])] = config match {
      case j: JopConfig => j.resolvedSystems.map(s => (s.name, s.effectiveDevices, Some(s.cpuCnt)))
      case d            => Seq(("", d.devices, None))
    }
    def uart(devices: Map[String, DeviceInstance]) = devices.values.find(_.deviceType == DeviceType.Uart)
    def baudOf(devices: Map[String, DeviceInstance]) = uart(devices) match {
      // A JOP preset's console: the one rate the RTL and the summary use.
      case Some(u) if config.isInstanceOf[JopConfig] => ConsoleRate.of(u)
      // The exercisers declare no baudRate and run at 1 Mbaud, which is what
      // their Makefiles have always used.
      case Some(u) => u.params.get("baudRate").map(_.asInstanceOf[Int]).getOrElse(1000000)
      case None    => if (config.isInstanceOf[JopConfig]) ConsoleRate.Default else 1000000
    }
    // The console a system talks through is the one wired to its UART part
    // (status item 173, step 3): `uart=PICO_UART0` moves a Wukong build off
    // the CH340N onto its Pico's first CDC.
    def consoleOf(devices: Map[String, DeviceInstance]) = reach.consoleFor(uart(devices).flatMap(_.devicePart))
    val (_, firstDevices, firstCores) = systems.head
    val baud = baudOf(firstDevices)

    val family = board.fpga.map(_.family.toString).getOrElse("unknown")
    val tool = if (reach.loaderCable.isDefined || reach.loaderBoard.isDefined)
      "openfpgaloader" else "quartus"

    val sb = new StringBuilder
    sb.append(s"PRESET=$preset\n")
    sb.append(s"CONFIG_DIR=$cfgDir\n")
    sb.append(s"ENTITY=${config.entityName}\n")
    sb.append(s"BOARD=${board.name}\n")
    sb.append(s"FAMILY=$family\n")
    // Cores is a JopConfig notion; an exerciser has none. The unsuffixed
    // CORES, BAUD and CONSOLE_ALIAS are the first system's; a multi-system
    // design also lists every system's, suffixed by its name.
    firstCores.foreach(n => sb.append(s"CORES=$n\n"))
    sb.append(s"BAUD=$baud\n")
    sb.append(s"PROGRAM_TOOL=$tool\n")
    reach.probeAlias.foreach(a => sb.append(s"PROBE_ALIAS=$a\n"))
    consoleOf(firstDevices).foreach(a => sb.append(s"CONSOLE_ALIAS=$a\n"))
    if (systems.size > 1) {
      sb.append(s"SYSTEMS=${systems.map(_._1).mkString(",")}\n")
      for ((name, devices, cores) <- systems) {
        cores.foreach(n => sb.append(s"CORES_$name=$n\n"))
        sb.append(s"BAUD_$name=${baudOf(devices)}\n")
        consoleOf(devices).foreach(a => sb.append(s"CONSOLE_ALIAS_$name=$a\n"))
      }
    }
    reach.loaderCable.foreach(c => sb.append(s"LOADER_CABLE=$c\n"))
    reach.loaderBoard.foreach(b => sb.append(s"LOADER_BOARD=$b\n"))
    // Where the app images are: a named unit has its own Java tree (step 4).
    sb.append(s"JAVA_DIR=${layout.instanceJavaDir(preset, args, instance)}\n")
    instance.foreach(i => sb.append(s"INSTANCE=$i\n"))
    identity.filter(_.hostname.nonEmpty).foreach(id => sb.append(s"HOSTNAME=${id.hostname}\n"))
    sb.toString
  }
}

object HwVerifyDescriptorMain extends App {
  import jop.system.JopTopVerilog

  /** A design may be named either way:
    *
    *   a PRESET      "ep4cgx150Serial"                -> a JopConfig
    *   a DESIGN      "jop.system.SdramExerciserDesign" -> a BoardDesign object
    *
    * The exercisers are not presets -- they are standalone tops with no JOP
    * core and no .jop to download -- but they are still designs on a board, so
    * step 5 should reach them. Resolved by reflection because the alternative
    * is a registry that every new design must remember to join.
    */
  private def asObject(name: String): Option[(BoardDesign, String)] =
    if (!name.contains('.')) None
    else scala.util.Try {
      val cls = Class.forName(name + "$")
      val obj = cls.getField("MODULE$").get(null).asInstanceOf[BoardDesign]
      (obj, name.split('.').last.stripSuffix("Design"))
    }.toOption

  val preset = args.headOption.getOrElse(
  sys.error(
    "no preset given. Pass the preset name as the first argument.\n" +
    "There is deliberately no default: this main writes a constraint or\n" +
    "project file, and a default silently produces a WELL-FORMED file for\n" +
    "the wrong board at the path --write names, which then builds."))
  // --instance NAME: the board instance this run is for (status item 174, step 4).
  val instIdx = args.indexOf("--instance")
  val instanceName = if (instIdx >= 0) Some(args.lift(instIdx + 1).getOrElse(
    sys.error("--instance needs a name"))) else None
  val writeIdx = args.indexOf("--write")
  val outPath = if (writeIdx >= 0 && args.length > writeIdx + 1) Some(args(writeIdx + 1)) else None
  val cfgArgs = args.zipWithIndex.filterNot { case (a, i) =>
    a == "--write" || (writeIdx >= 0 && i == writeIdx + 1) ||
    a == "--instance" || (instIdx >= 0 && i == instIdx + 1)
  }.map(_._1)
  val (design, cfgKey, jopArgs) = asObject(preset) match {
    case Some((d, shortName)) =>
      // build/<shortName with a lowercase initial>/ -- the same key the design's
      // own Build main uses.
      val key = shortName.head.toLower + shortName.tail
      (d, key, Seq.empty[String])
    case None =>
      (JopTopVerilog.resolvePreset(preset, cfgArgs): BoardDesign,
       preset, cfgArgs.drop(1).toSeq)
  }
  // An entry point, so it may read the setup layer: the unit this design is
  // built for, if an instance covers its assembly.
  val unit = jop.setup.Instances.select(instanceName, design.assembly, preset)
  val text = HwVerifyDescriptor.generate(design, cfgKey, jopArgs, unit.map(_.access),
    instanceName, unit.flatMap(_.netIdentity))
  outPath match {
    case Some(p) =>
      new java.io.File(p).getParentFile.mkdirs()
      val w = new java.io.PrintWriter(p); w.print(text); w.close()
      println(s"Wrote $p")
    case None => print(text)
  }
}
