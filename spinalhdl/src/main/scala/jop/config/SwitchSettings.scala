// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import hw.{MemoryType, MigProfile}
import jop.generate.{ConstGenerator, PinResolver}
import jop.system.memory.MemoryControllerFactory

/**
 * The switches as settings to look at and choose from (status item 231): what each is at in
 * a design, what it would be without the switch, and what it can be. `jop settings` prints
 * them and the Eclipse plugin has a page of them, both from settings.tsv, which
 * PlatformMain writes with each platform. A device is a line too, for each that some preset
 * for the same board has (DevicesOverride).
 *
 * WHAT A DESIGN CAN HAVE IS TRIED, not described: a value is offered if the design
 * resolves with it and then has it, and a switch with none is refused in the words of the
 * resolver. So a rule for a switch is written once, where the switch is applied.
 */
object SwitchSettings {
  /** What a flag, or any switch written as a bare word, is at. */
  val On = "yes"
  val Off = "no"

  /**
   * One of them, by its switch's name; `bc:float` is that key's part of `bc=`, and
   * `with:eth` that of `with=`.
   *
   * @param read    what a design has: the switch's value, On for a bare switch, or Off
   * @param offered values to try; what cannot be is left out
   * @param free    it takes other values than those
   */
  case class Setting(key: String, label: String, help: String, read: JopConfig => String,
                     offered: JopConfig => Seq[String] = _ => Seq(On), free: Boolean = false) {
    /** The switch that sets it to `v`. */
    def switch(v: String): String = key.split(":") match {
      case Array(k, part) => s"$k=$part:$v"
      case _ if v == On   => key
      case _              => s"$key=$v"
    }
  }

  /** Setting `key` of one design. `why` is empty unless the design cannot have it. */
  case class Row(setting: Setting, usual: String, now: String, choices: Seq[String], why: String)

  // ---- what a design has: its first system's ----

  private def sys(c: JopConfig) = c.resolvedSystems.head
  /** Its core as it is built. */
  private def core(c: JopConfig) = c.builtCoreConfig(sys(c), sys(c).coreConfigs.head)
  private def uart(c: JopConfig) = sys(c).effectiveDevices.values.find(_.deviceType == DeviceType.Uart)
  private def has(c: JopConfig, t: DeviceType) = sys(c).effectiveDevices.values.exists(_.deviceType == t)
  private def flag(b: JopConfig => Boolean): JopConfig => String = c => if (b(c)) On else Off
  private def parts(c: JopConfig) = c.assembly.allDevices.map(_.part).distinct
  private def powers(from: Int, to: Int) = Iterator.iterate(from)(_ * 2).takeWhile(_ <= to).map(_.toString).toSeq

  private def group(g: String)(c: JopConfig): String = {
    val all = BytecodeConfig.inGroup(g).filter(_.constraint != ImpConstraint.JavaOnly).map(e => core(c).impl(e.name)).distinct
    if (all.size > 1) "mixed" else all.head match {
      case Implementation.Java      => "java"
      case Implementation.Microcode => "mc"
      case Implementation.Hardware  => "hw"
    }
  }
  private def singles(c: JopConfig): String = {
    val named = core(c).bytecodes.toSeq.filterNot { case (k, _) => k == "*" || BytecodeConfig.groups(k) }
    if (named.isEmpty) Off else named.sorted.map { case (k, v) => s"$k:$v" }.mkString(",")
  }

  val all: Seq[Setting] = Seq(
    Setting("cores", "Cores", "How many cores, 1 to 16", c => sys(c).cpuCnt.toString,
      _ => Seq(1, 2, 3, 4, 6, 8, 10, 12, 16).map(_.toString), free = true),
    Setting("mhz", "Clock, MHz", "The cores' clock, and the PLL that makes it", c => (sys(c).clkFreq.toBigDecimal / 1000000).bigDecimal.stripTrailingZeros.toPlainString,
      _ => Nil, free = true),
    Setting("mig", "DDR3 speed", "The memory's clock, which the cores' is made from", _.migProfile.fold(Off)(_.name), _ => MigProfile.all.map(_.name)),
    Setting("mcache", "Method cache", "Size and blocks, as powers of two: 13/6 is 8 KB in 64 blocks. More blocks help more than more bytes",
      c => s"${core(c).jpcWidth}/${core(c).blockBits}",
      _ => for (jpc <- 11 to 15; blocks <- 4 to 7) yield s"$jpc/$blocks", free = true),
    Setting("stack", "Stack on the chip, words", "For a design with no stack cache: all of a thread's stack", c => if (core(c).useStackCache) Off else (1 << core(c).ramWidth).toString,
      _ => powers(256, 8192), free = true),
    Setting("stackcache", "Stack in memory, words", "A small stack on the chip that caches one of this size in the main memory",
      c => if (core(c).useStackCache) core(c).memConfig.stackRegionWordsPerCore.toString else Off, _ => powers(1024, 65536), free = true),
    Setting("l2sets", "L2 cache, sets", "Of the cache in front of DDR2 or DDR3; a set is 64 bytes with DDR3 and 128 with DDR2", l2, _ => powers(64, 8192), free = true),
    Setting("mshrs", "L2 misses at once", "How many misses the L2 cache waits for at a time; more helps several cores", c => if (l2(c) == Off) Off else core(c).memConfig.l2MshrCount.toString,
      _ => powers(1, 16)),
    Setting("bc:int", "int multiply and divide", "By a compute unit (hw), microcode (mc) or in Java. What the design names by itself stays: see Single bytecodes", group("int"), _ => Seq("java", "mc", "hw")),
    Setting("bc:long", "long arithmetic", "The same, for long", group("long"), _ => Seq("java", "mc", "hw")),
    Setting("bc:float", "float arithmetic", "The same, for float", group("float"), _ => Seq("java", "mc", "hw")),
    Setting("bc:double", "double arithmetic", "The same, for double; its compute unit is the largest", group("double"), _ => Seq("java", "mc", "hw")),
    Setting("bc", "Single bytecodes", "Ones to be done otherwise than the rest of their kind: fmul:hw,idiv:java", singles, _ => Seq("fmul:hw"), free = true),
    Setting("methodmax", "Largest method, bytes", "The most the linker accepts; less than the method cache allows, for a program that also runs on a smaller one",
      c => (ConstGenerator.methodMaxWords(c) * 4).toString, _ => Nil, free = true),
    Setting("cmpsync", "One lock for all objects", "In place of one for each", flag(core(_).useCmpSync)),
    Setting("uart", "Console's line", "The board's serial line for the console", uart(_).flatMap(_.devicePart).getOrElse(Off), parts),
    Setting("baud", "Console's speed", "In bits a second", uart(_).fold(Off)(ConsoleRate.of(_).toString),
      _ => Seq(115200, 230400, 460800, 921600, 1000000, 2000000).map(_.toString), free = true),
    Setting("debug", "Debugger on the board", "yes: over the console's line. Or a serial line of its own, if the board has one", c => core(c).debug.fold(Off)(_.part.getOrElse(On)),
      c => On +: parts(c)),
    Setting("perf", "Counters of waiting for memory", "For measurements", flag(core(_).memConfig.hasPerfCounters)),
    Setting("xadc", "Temperature and supplies", "The FPGA's own sensor, as a device; on AMD's 7 series", flag(has(_, DeviceType.Xadc))),
    Setting("leds", "Lights for programs", "The board's LEDs that the design does not use itself: com.jopdesign.hw.Leds, where 1 is lit", flag(has(_, DeviceType.Leds))),
    Setting("buttons", "Buttons for programs", "The board's buttons but the reset: com.jopdesign.hw.Buttons, where 1 is pressed", flag(has(_, DeviceType.Buttons))),
    Setting("mem", "Main memory, bytes", "How much of the board's memory JOP uses, a power of two; on DDR2 and DDR3 it is all of it",
      c => core(c).memConfig.mainMemSize.toString, c => Seq(4, 2, 1).map(n => (core(c).memConfig.mainMemSize / n).toString), free = true))

  private def l2(c: JopConfig): String = c.builtMemType(c.systems.head) match {
    case MemoryType.SDRAM_DDR3 => MemoryControllerFactory.l2Sets(core(c).memConfig.l2SetCount, 128).toString
    case MemoryType.SDRAM_DDR2 => MemoryControllerFactory.l2Sets(core(c).memConfig.l2SetCount, 256).toString
    case _                     => Off
  }

  // ---- the devices of its board ----

  private val kinds: Map[DeviceType, (String, String)] = Map(
    DeviceType.Ethernet -> ("Ethernet", "The network"),
    DeviceType.SdNative -> ("SD card", "By its own four-bit protocol"),
    DeviceType.SdSpi    -> ("SD card, by SPI", "One bit at a time"),
    DeviceType.VgaText  -> ("Screen, for text", "80 by 30 characters on the VGA socket"),
    DeviceType.VgaDma   -> ("Screen, for pictures", "640 by 480 pixels on the VGA socket, out of the main memory"),
    DeviceType.Gpio     -> ("Pins", "Each an input or an output"),
    DeviceType.Leds     -> ("Lights for programs", "The board's LEDs"),
    DeviceType.Buttons  -> ("Buttons for programs", "The board's buttons"),
    DeviceType.CfgFlash -> ("Configuration flash", "The memory the FPGA loads its design from"))

  /** What a device is called where somebody reads it. */
  def label(t: DeviceType): String = kinds.get(t).map(_._1).getOrElse(if (t == DeviceType.Xadc) "The chip's sensors" else t.key)

  /** What its preset says of it, but its type. */
  private def about(d: DeviceInstance): String =
    (d.devicePart.toSeq ++ (if (d.deviceType == DeviceType.Ethernet) Seq(s"${if (DeviceType.Ethernet.macWidth(d.params) == 8) 1000 else 100} Mb/s") else Nil) ++ d.params.toSeq.sortBy(_._1).map { case (k, v) => if (v == true) k else s"$k $v" }).mkString(", ")

  /** One for each device some preset for the board has, and for those of this design's own. */
  private def devices(c: JopConfig, there: Seq[DevicesOverride.From]): Seq[Setting] =
    if (c.systems.size != 1) Nil
    else {
      // These have a switch of their own.
      def switched(t: DeviceType) = Seq(DeviceType.Uart, DeviceType.Xadc, DeviceType.Leds, DeviceType.Buttons).contains(t)
      def has(c: JopConfig, name: String) = c.systems.head.devices.get(name).filterNot(d => switched(d.deviceType))
      val mine = c.systems.head.devices.filterNot(d => switched(d._2.deviceType))
      val others = there.filterNot(f => switched(f.device.deviceType))
      (mine.keys.toSeq ++ others.map(_.name)).distinct.sorted.map { name =>
        val as = others.filter(_.name == name)
        val kind = mine.getOrElse(name, as.head.device).deviceType
        val (label, help) = kinds.getOrElse(kind, (DeviceRegistry.builtin.nameOf(kind), "A component's"))
        Setting(s"with:$name", if (as.map(_.device).exists(_.deviceType == DeviceType.Gpio)) s"$label: ${as.head.device.devicePart.getOrElse(name)}" else label,
          s"$help. The design it is taken from, for this board, says how it is connected: " +
            as.groupBy(_.device).toSeq.sortBy(_._2.head.preset).map { case (d, fs) => s"${fs.map(_.preset).mkString(" and ")}: ${about(d)}" }.mkString("; "),
          c => has(c, name).fold(Off)(d => as.find(f => f.device == d && f.plls == DevicesOverride.clocks(c.plls, d.deviceType.clocks)).fold("own")(_.preset)),
          c => (if (mine.contains(name)) Seq(Off) else Nil) ++ as.map(_.preset))
      }
    }

  /** Every setting of preset or design `name` with `switches`. */
  def apply(name: String, switches: Seq[String]): Seq[Row] = {
    // bc= and with= are several settings' in one switch.
    def is(k: String)(arg: String) = arg.toLowerCase.startsWith(k + "=")
    def pairs(k: String, args: Seq[String]) = args.filter(is(k)).flatMap(_.substring(k.length + 1).split(",")).filter(_.nonEmpty)
    def group(pair: String) = BytecodeConfig.groups(pair.takeWhile(_ != ':'))
    def only(k: String, args: Seq[String], ps: Seq[String]) = args.filterNot(is(k)) ++ (if (ps.isEmpty) Nil else Seq(s"$k=${ps.mkString(",")}"))
    def without(s: Setting): Seq[String] = s.key.split(":") match {
      case Array(k, part) => only(k, switches, pairs(k, switches).filterNot(_.startsWith(s"$part:")))
      case Array("bc")    => only("bc", switches, pairs("bc", switches).filter(group))
      case _              => switches.filterNot(a => a.takeWhile(_ != '=').equalsIgnoreCase(s.key))
    }
    def made(args: Seq[String]): Either[String, JopConfig] =
      try {
        val merged = Seq("bc", "with").foldLeft(args)((as, k) => only(k, as, pairs(k, as)))
        val c = Presets.resolve(name, (name +: merged).toArray)
        // As far as it goes without making hardware of it.
        c.resolvedSystems.foreach(s => s.coreConfigs.foreach(cc => c.builtCoreConfig(s, cc).resolved))
        ConstGenerator.methodMaxWords(c)
        if (c.systems.size == 1) PinResolver.bindings(c)
        Right(c)
      } catch { case e: IllegalArgumentException => Left(e.getMessage.stripPrefix("requirement failed: ")) }
    val now = made(switches).fold(why => throw new IllegalArgumentException(why), identity)
    val there = DevicesOverride.offered(now)
    (all ++ devices(now, there)).map { s =>
      val base = made(without(s))
      val is = s.read(now)
      // Without it the others may not do: a stack cache's size, and `stack` with it.
      val usual = base.fold(_ => is, s.read)
      val offered = s.offered(now).distinct
      def has(c: JopConfig, v: String) = s.read(c) == v || (s.key match {
        case "bc" => s.read(c).split(",").contains(v)
        // One the design names by itself stays as it is; the others have to change.
        case k if k.startsWith("bc:") => s.read(c) == "mixed" && base.forall(b => core(b).resolved != core(c).resolved)
        case _ => false
      })
      // Refused, or whether it has any effect.
      val tried = (offered ++ (if (is == Off || is == "mixed") Nil else Seq(is))).distinct
        .map(v => v -> made(without(s) :+ s.switch(v)).map(has(_, v)))
      val can = tried.collect { case (v, Right(true)) => v }
      val others = tried.filterNot(_._1 == is).map(_._2)
      val why =
        if (others.nonEmpty && others.forall(_ == Right(false))) "it would change nothing in this design"
        else if (can.nonEmpty) ""
        else tried.collectFirst { case (_, Left(no)) => no.replaceFirst(s"^${s.key.takeWhile(_ != ':')}(=[^ :]*)?: ", "") }.getOrElse("there is nothing to choose")
      // Of the presets that have a device alike, one that fits.
      val alike = there.groupBy(f => s"with:${f.name}" -> f.device).values.flatMap(fs => fs.filter(f => s.key == s"with:${f.name}" && can.contains(f.preset)).map(_.preset)
        .sortBy(p => (p != is, offered.indexOf(p))).drop(1)).toSet
      Row(s, usual, is, if (why.isEmpty) offered.filter(v => can.contains(v) && !alike(v)) else Nil, why)
    }
  }

  /** settings.tsv: a line for each, its fields between tabs. */
  def tsv(rows: Seq[Row]): String = {
    val head = Seq("# The switches of this design. Written by jop.config.SwitchSettings; do not edit.",
      "# switch, label, without the switch, now, other values too, choices, help, why it cannot be set.",
      s"# $On sets the bare switch; bc:<kind> is part of bc=<kind>:<how>,..., and with:<device> of with=.")
    (head ++ rows.map(r => Seq(r.setting.key, r.setting.label, r.usual, r.now, if (r.setting.free) On else Off, r.choices.mkString(" "), r.setting.help, r.why)
      .map(_.replaceAll("\\s+", " ")).mkString("\t"))).mkString("", "\n", "\n")
  }
}
