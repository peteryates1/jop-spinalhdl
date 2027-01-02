// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import java.io.File

import jop.config._
import jop.io.DeviceTypes
import jop.memory.JopIoSpace
import jop.system.JopTopVerilog

/**
 * What a platform says about itself (status item 223): platform.toml, in the folder
 * an application developer gets, `java/platform.mk`. Everything in it is read off
 * the configuration, as the build was made from it. It is handed over as an archive.
 */
object PlatformManifest {
  private def quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

  /** `system` is the one that it was made for, which is the first then; None if nobody has said. */
  def apply(preset: String, switches: Seq[String], config: JopConfig, commit: String, system: Option[String] = None): String = {
    val sb = new StringBuilder
    def line(s: String = ""): Unit = sb.append(s).append('\n')
    def entry(k: String, v: String): Unit = line(s"$k = ${quote(v)}")
    line("# What this platform is. Written by jop.generate.PlatformManifest; do not edit.")
    line()
    entry("preset", (preset +: switches).mkString(" "))
    entry("commit", commit)
    entry("board", config.assembly.name)
    line(s"boards = [${config.assembly.boards.map(b => quote(b.name)).mkString(", ")}]")
    entry("fpga", config.fpga.name)
    entry("fpga-idcode", f"${config.fpga.idcode}%08x")
    system.foreach(entry("system", _))
    for (s <- config.resolvedSystems) {
      val devices = s.effectiveDevices
      line()
      line("[[systems]]")
      entry("name", s.name)
      line(s"cores = ${s.cpuCnt}")
      line(s"clock-hz = ${s.clkFreq.toBigDecimal.toBigInt}")
      config.resolveMemory(s).foreach { m => entry("memory", m.name); line(s"memory-bytes = ${m.sizeBytes}") }
      line(s"stack-words = ${config.builtCoreConfig(s, s.coreConfigs.head).stackConfig.words}")
      entry("boot", s.bootMode.toString.toLowerCase)
      devices.values.find(_.deviceType == DeviceType.Uart).foreach(u => line(s"console-baud = ${ConsoleRate.of(u)}"))
      // `jop debug` on the board; the simulator needs nothing.
      for (d <- s.coreConfig.debug) {
        line(s"debug-breakpoints = ${d.breakpoints}")
        // Its own serial line, if it does not share the console's.
        d.part.foreach(entry("debug-line", _))
      }
      entry("core", TestedCores.describe(config.builtCoreConfig(s, s.coreConfigs.head)))
      val at = config.ioAddressMap
      val interrupts = DeviceTypes.interruptNumbers(devices)
      for ((name, d) <- devices.toSeq.sortBy(_._1)) {
        line()
        line("[[systems.devices]]")
        entry("name", name)
        entry("type", DeviceRegistry.builtin.nameOf(d.deviceType))
        d.devicePart.foreach(entry("part", _))
        at.get(name).foreach(a => line(s"address = ${JopIoSpace.wordAddress(a)}"))
        if (d.deviceType.interruptCount > 0)
          line(s"interrupts = [${(0 until d.deviceType.interruptCount).map(interrupts(name) + _).mkString(", ")}]")
      }
    }
    sb.toString
  }

  /** JopSim's settings, so that it simulates this system: its clock, which the
    * microsecond counter counts from, its cores, and its memory, up to 16 MB. */
  def simulatorFlags(config: JopConfig): Seq[String] = {
    val s = config.resolvedSystems.head
    val bytes = config.resolveMemory(s).fold(s.coreConfig.memConfig.mainMemSize)(m => BigInt(m.sizeBytes)).min(16 << 20)
    Seq(s"-Dclkfreq=${s.clkFreq.toBigDecimal.toBigInt}", s"-Dcpucnt=${s.cpuCnt}", s"-Dmemwords=${bytes / 4}")
  }

  /** How the Verilog in `was` differs from that in `now`, its memories' contents
    * included; None if it is the same design. The comments that begin a file have the
    * commit in them, so they are left out. */
  def difference(now: File, was: File): Option[String] = {
    def lines(f: File) = {
      val s = scala.io.Source.fromFile(f, "UTF-8")
      try s.getLines().filterNot(_.startsWith("//")).toVector finally s.close()
    }
    val made = Option(now.listFiles).toSeq.flatten.filter(_.getName.contains(".v")).sortBy(_.getName)
    if (made.isEmpty) Some(s"nothing was generated in $now")
    else made.iterator.flatMap { f =>
      val old = new File(was, f.getName)
      if (!old.isFile) Some(s"there is no ${old.getPath}")
      else {
        val at = lines(f).zipAll(lines(old), "", "").indexWhere { case (a, b) => a != b }
        if (at < 0) None else Some(s"${f.getName} differs from line ${at + 1} after its comments")
      }
    }.nextOption()
  }
}

/**
 * `runMain jop.generate.PlatformMain <preset> [switches] --to <dir> --commit <id>
 * [--instance <unit>] [--design <rtl dir>] [--system <name>]`: the sources a platform's Java is compiled
 * from, its platform.toml, and the switches it could have (settings.tsv). java/platform.mk makes the folder from them.
 *
 * `--system` is the one of a design's two that its programs are for.
 *
 * `--design` is the Verilog the platform's bitstream was built from. It must be what
 * the design generates now, since the Java is generated now: with a bitstream from
 * before a device moved, the constants would address something else.
 *
 * A platform is given to others, so it has the MAC address and name every unit-less
 * build has, NetIdentity.shared, and not this lab's: an ordinary build takes those
 * of the one unit it finds. `--instance` makes one for that unit.
 */
object PlatformMain extends App {
  private def option(name: String): Option[String] = args.indexOf(name) match {
    case -1 => None
    case i  => Some(args.lift(i + 1).getOrElse(sys.error(s"$name needs a value")))
  }
  private val valued = Seq("--to", "--commit", "--instance", "--design", "--system")
  private val rest = args.zipWithIndex.collect {
    case (a, i) if !valued.contains(a) && !(i > 0 && valued.contains(args(i - 1))) => a }
  private val preset = rest.headOption.getOrElse(sys.error("no preset given"))
  private val dir = option("--to").getOrElse(sys.error("--to <dir> says where to write"))
  /** As the FPGA has it. */
  private val built = Presets.resolve(preset, rest)
  private val system = option("--system")
  private val config = system.fold(built)(built.forSystem)
  private val identity = option("--instance")
    .flatMap(n => jop.setup.Instances.select(Some(n), config.assembly, preset)).flatMap(_.netIdentity)

  for (was <- option("--design")) {
    require(!JopTopVerilog.embedsImage(built),
      s"$preset has its program in the bitstream, so jop run could not give it another")
    JopTopVerilog.elaborate(built, None, s"$dir/rtl")
    for (d <- PlatformManifest.difference(new File(s"$dir/rtl"), new File(was))) {
      System.err.println(s"$preset: the bitstream is not of the design as it is now: $d. " +
        "Build it again, or leave it out with DESIGN=no.")
      sys.exit(1)
    }
  }

  ConstGenerator.writeSources(config, preset, ConstGenerator.generate(config, identity.getOrElse(NetIdentity.shared), rest.toSeq, system.isDefined), dir)
  for ((name, text) <- Seq(
         "platform.toml" -> PlatformManifest(preset, rest.drop(1).toSeq, config, option("--commit").getOrElse("unknown"), system),
         "absent.tsv" -> PlatformLibrary.tsv(config),
         "settings.tsv" -> SwitchSettings.tsv(SwitchSettings(preset, rest.drop(1).toSeq)),
         "simulator.flags" -> PlatformManifest.simulatorFlags(config).map(_ + "\n").mkString)) {
    val out = new java.io.PrintWriter(s"$dir/$name")
    out.print(text)
    out.close()
    println(s"Wrote $dir/$name")
  }
}
