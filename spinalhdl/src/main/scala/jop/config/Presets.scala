// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Path, Paths}

/**
 * The presets (status item 220, step 3.2.4): each a data file,
 * presets/<assembly>/<name>.toml, which PresetFiles reads, resolved with its switches
 * as every build resolves it. Until 2026-12-25 they were Scala definitions in
 * JopConfig, and this resolver was JopTopVerilog.resolvePreset's.
 */
object Presets {

  /** A design that is no preset of the repository's (status item 231): a file like
    * theirs, which $JOP_DESIGN names, and which goes by its own name. `jop` sets it for a
    * project with a design of its own. */
  def design: Option[Path] = sys.env.get("JOP_DESIGN").filter(_.nonEmpty).map(Paths.get(_))

  /** Preset `name` with `switches` ("cores=4", "mhz=60", "cmpsync", ...),
    * as the build resolves it. */
  def apply(name: String, switches: String*): JopConfig = resolve(name, (name +: switches).toArray)

  /** Resolve a preset name to a JopConfig, INCLUDING any argument overrides.
    *
    * The overrides belong here, not in a main. XdcGenerator and QsfGenerator
    * resolve presets themselves, so an override applied afterwards in a main
    * reached the Verilog and nothing else -- the generated design drove one
    * set of pins while the constraints named another. That is exactly how a
    * UART ends up wired to a header nobody connected. */
  def resolve(name: String, args: Array[String] = Array.empty,
              presets: PresetFiles = PresetFiles.default,
              components: Components = Components.default,
              own: Option[Path] = design): JopConfig = {
    // The build's own switches, which the overrides below apply. Until
    // 2026-12-25 presets read positions (args(1) a core count, args(2) a MIG
    // profile), and these had to be stripped first or `wukongDualIndependent
    // perf` died in Integer.parseInt; every argument is a switch now.
    val otherSwitch = (a: String) => PresetSwitches.isBuildSwitch(a) || a.equalsIgnoreCase("buildtree")
    // A preset's own arguments are named switches (status item 220, step
    // 3.2.1): cores=, mhz=, mig=, mshrs=, mem=, cmpsync. Anything else after
    // the preset's name is refused -- the old positional form translated into
    // the switches it became, so a command copied from a record still says
    // what to type. `cmpsync` keeps its old position for the translation.
    val rest = args.filterNot(a => otherSwitch(a) || (PresetSwitches.isSwitch(a) && !a.equalsIgnoreCase("cmpsync")))
    val afterName = if (rest.headOption.contains(name)) rest.drop(1) else rest
    if (afterName.exists(!_.equalsIgnoreCase("cmpsync"))) {
      val was = afterName.mkString(" ")
      throw new IllegalArgumentException(PresetSwitches.positional.get(name).filter(_.size >= afterName.size) match {
        case Some(names) =>
          val now = names.zip(afterName).map { case (n, v) => if (n == "cmpsync") "cmpsync" else s"$n=$v" }
          s"$name $was: a preset's arguments are named switches now -- $name ${now.mkString(" ")} " +
            "(status item 220, step 3.2.1)"
        case None =>
          s"$name: unknown argument${if (afterName.size > 1) "s" else ""} $was (a preset takes named " +
            s"switches: ${PresetSwitches.valued.map(_ + "=").mkString(", ")}, cmpsync, and the build's own)"
      })
    }
    // Every preset is a data file, read as it is written (status item 220,
    // step 3.2.4): this repository's, or a component's (step 3.8).
    val everywhere = presets +: components.presets
    val mine = own.filter(PresetFiles.nameOf(_) == name)
    val base = PresetSwitches(everywhere.filter(_.find(name).isDefined) match {
      case Seq() if mine.isDefined => PresetFiles.load(mine.get)
      case found if mine.isDefined => throw new IllegalArgumentException(s"${mine.get}: a preset in " +
        s"${found.map(_.dir).mkString(" and ")} is called $name too")
      case Seq(one) => one.read(name).get
      case Seq() => throw new IllegalArgumentException(s"Unknown preset: '$name'. The presets " +
        everywhere.filter(_.names.nonEmpty).map(p => s"(${p.dir}): ${p.names.mkString(", ")}").mkString("; "))
      case many => throw new IllegalArgumentException(s"preset $name is in ${many.map(_.dir).mkString(" and ")}")
    }, args.toSeq)
    val withDevices = args.find(_.toLowerCase.startsWith("with="))
      .map(a => DevicesOverride(base, a.substring(5), everywhere))
      .getOrElse(base)
    val withPerf = if (args.exists(_.equalsIgnoreCase("perf"))) PerfCountersOverride(withDevices) else withDevices
    val withUart = args.find(_.toLowerCase.startsWith("uart="))
      .map(a => UartPartOverride(withPerf, a.substring(5)))
      .getOrElse(withPerf)
    val withMCache = args.find(_.toLowerCase.startsWith("mcache="))
      .map(a => MCacheOverride(withUart, a.substring(7)))
      .getOrElse(withUart)
    val withL2 = args.find(_.toLowerCase.startsWith("l2sets="))
      .map(a => L2SetsOverride(withMCache, a.substring(7)))
      .getOrElse(withMCache)
    val withBc = args.find(_.toLowerCase.startsWith("bc="))
      .map(a => BytecodesOverride(withL2, a.substring(3)))
      .getOrElse(withL2)
    val withMethodMax = args.find(_.toLowerCase.startsWith("methodmax="))
      .map(a => MethodMaxOverride(withBc, a.substring(10)))
      .getOrElse(withBc)
    val withBaud = args.find(_.toLowerCase.startsWith("baud="))
      .map(a => BaudOverride(withMethodMax, a.substring(5).toInt))
      .getOrElse(withMethodMax)
    // Before `stack=`, which is refused where there is a stack cache.
    val withStackCache = args.find(_.toLowerCase.startsWith("stackcache="))
      .map(a => StackCacheOverride(withBaud, a.substring(11)))
      .getOrElse(withBaud)
    val withStack = args.find(_.toLowerCase.startsWith("stack="))
      .map(a => StackOverride(withStackCache, a.substring(6)))
      .getOrElse(withStackCache)
    val withXadc = if (args.exists(_.equalsIgnoreCase("xadc"))) XadcOverride(withStack) else withStack
    val withDebug = args.find(a => a.equalsIgnoreCase("debug") || a.toLowerCase.startsWith("debug="))
      .map(a => DebugOverride(withXadc, a.drop(6)))
      .getOrElse(withXadc)
    // Last: they take what the rest has left.
    val withLeds = if (args.exists(_.equalsIgnoreCase("leds"))) LedsOverride(withDebug) else withDebug
    if (args.exists(_.equalsIgnoreCase("buttons"))) ButtonsOverride(withLeds) else withLeds
  }
}
