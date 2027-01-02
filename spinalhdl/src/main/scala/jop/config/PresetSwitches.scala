// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import spinal.core._
import hw.{MigProfile, PllRole}

/**
 * A preset's arguments as named switches (status item 220, step 3.2.1):
 * `ep4cgx150Smp cores=4 mhz=60`. Each switch changes a configuration the same
 * way whichever preset it is given to, so a preset can be one configuration
 * -- as a data file holds it -- and its variants are switches on it.
 *
 * Until then 17 presets took POSITIONAL arguments (`ep4cgx150Smp 4 60`), each
 * read by its own Scala function: a core count here, a clock there, a MIG
 * profile third. `positional` records what each position was; the switches
 * give the same configurations (PresetSwitchesTest, over every such preset).
 */
object PresetSwitches {

  /** What each preset's positional arguments were, in order: the switch
    * each became. `cmpsync` was a word in its position, and is a bare switch. */
  val positional: Map[String, Seq[String]] = Map(
    "ep4cgx150BramSmp"        -> Seq("cores", "mhz"),
    "ep4cgx150Smp"            -> Seq("cores", "mhz", "cmpsync"),
    "cyc5000Smp"              -> Seq("cores"),
    "wukongSdram"             -> Seq("mhz"),
    "wukongFullSmp"           -> Seq("cores"),
    "wukongSmp"               -> Seq("cores"),
    "wukongSdrSmp"            -> Seq("cores", "mhz"),
    "wukongSdrSmpSim"         -> Seq("cores", "mem"),
    "wukongDdr3Smp"           -> Seq("cores", "mig"),
    "wukongDdr3SmpMshr"       -> Seq("cores", "mshrs", "mig"),
    "wukongSmpMinimal"        -> Seq("cores"),
    "ae115fbDdr2Smp"          -> Seq("cores"),
    "ae115fbDdr2SmpMshr"      -> Seq("cores", "mshrs"),
    "xc7a100tDbSmp"           -> Seq("cores"),
    "wukongDualIndependent"   -> Seq("mhz", "mig"),
    "wukongDualSmp"           -> Seq("cores", "mhz"),
    "colorlightDbI9PlusSdram" -> Seq("mhz"))

  /** The valued switches, in the order they apply; `cmpsync` is bare. */
  val valued: Seq[String] = Seq("cores", "mhz", "mig", "mshrs", "mem")

  /** The build's own switches, which JopTopVerilog.resolvePreset applies
    * after these: those of `bare` are, `debug` can be, the rest take a value. */
  val buildSwitches: Seq[String] = Seq("with", "perf", "uart", "mcache", "l2sets", "bc", "methodmax", "baud", "stack",
    "stackcache", "debug", "xadc", "leds", "buttons")
  private val bare = Seq("perf", "xadc", "leds", "buttons")

  /** Whether `arg` is one of the build's own switches. */
  def isBuildSwitch(arg: String): Boolean =
    (bare :+ "debug").exists(arg.equalsIgnoreCase) ||
      buildSwitches.filterNot(bare.contains).exists(n => arg.toLowerCase.startsWith(n + "="))

  /** Every switch, in the order a configuration's directory names them
    * (BuildLayout.configName; the owner's choice, 2026-12-25): the preset's
    * own, then the build's. So one configuration typed in two orders is one
    * build. */
  val order: Seq[String] = valued ++ Seq("cmpsync") ++ buildSwitches

  /** Where `arg` sorts in `order`; an argument that is no switch sorts after
    * every switch, keeping the order it was given in. */
  def rank(arg: String): Int = {
    val a = arg.toLowerCase
    order.indexWhere(n => a == n || a.startsWith(n + "=")) match { case -1 => order.size; case i => i }
  }

  /** Whether `arg` is one of these switches. */
  def isSwitch(arg: String): Boolean =
    arg.equalsIgnoreCase("cmpsync") || valued.exists(n => arg.toLowerCase.startsWith(n + "="))

  /** `c` with `args`' switches applied; arguments that are not these
    * switches are left to their own readers. */
  def apply(c: JopConfig, args: Seq[String]): JopConfig = {
    def value(name: String): Option[String] = {
      val given = args.filter(_.toLowerCase.startsWith(name + "="))
      require(given.size <= 1, s"$name= is given ${given.size} times: ${given.mkString(" ")}")
      given.headOption.map(_.substring(name.length + 1))
    }
    def int(name: String): Option[Int] = value(name).map(v => v.toIntOption.getOrElse(
      throw new IllegalArgumentException(s"$name=$v: $name takes a whole number")))
    val steps: Seq[JopConfig => JopConfig] = Seq(
      c => int("cores").fold(c)(CoresOverride(c, _)),
      c => int("mhz").fold(c)(MhzOverride(c, _)),
      c => value("mig").fold(c)(p => MigOverride(c, MigOverride.profile(p))),
      c => int("mshrs").fold(c)(MshrsOverride(c, _)),
      c => int("mem").fold(c)(MemOverride(c, _)),
      c => if (args.exists(_.equalsIgnoreCase("cmpsync"))) CmpSyncOverride(c) else c)
    steps.foldLeft(c)((acc, step) => step(acc))
  }

  /** Each core configuration of `sys` -- its own and any per-core ones --
    * through `f`. */
  private[config] def onCores(sys: JopSystem)(f: JopCoreConfig => JopCoreConfig): JopSystem =
    sys.copy(coreConfig = f(sys.coreConfig), perCoreConfigs = sys.perCoreConfigs.map(_.map(f)))
}

/** `cores=<n>`: every system's core count. A preset that gives its cores
  * their own configurations (`cyc5000Smp`: one full core, the rest without
  * caches) keeps the pattern -- core 0 its own, every other core 1's -- and
  * one whose cores 1 and up differ among themselves is refused: nothing says
  * what a new core would be. */
object CoresOverride {
  def apply(c: JopConfig, n: Int): JopConfig = {
    require(n >= 1, s"cores=$n: cores takes at least 1")
    c.copy(systems = c.systems.map { sys =>
      sys.perCoreConfigs match {
        case None => sys.copy(cpuCnt = n)
        case Some(each) =>
          val others = each.drop(1).distinct
          require(others.size <= 1, s"cores=$n: system '${sys.name}' gives its cores 1 and up " +
            "different configurations, so nothing says what another core would be")
          require(others.nonEmpty || n == 1, s"cores=$n: system '${sys.name}' gives only core 0 a " +
            "configuration, so nothing says what core 1 would be")
          sys.copy(cpuCnt = n, perCoreConfigs = Some(each.head +: others.headOption.toSeq.flatMap(Seq.fill(n - 1)(_))))
      }
    })
  }
}

/** `mhz=<MHz>`: every system that makes its own clock, at `mhz`, its PLLs
  * with it (`JopSystem.atClock`). A DDR3 system runs on its MIG profile's
  * clock (`mig=`), and the A-E115FB's DDR2 PHY makes its own; a design with
  * no system of its own clock is refused. */
object MhzOverride {
  /** Whether a system's own PLL makes its clock. */
  def makesItsClock(sys: JopSystem): Boolean = sys.plls.exists(_.outputs.exists(_.role == PllRole.System))

  def apply(c: JopConfig, mhz: Int): JopConfig = {
    require(mhz > 0, s"mhz=$mhz: mhz takes a positive number")
    require(c.systems.exists(makesItsClock), s"mhz=$mhz: no system of ${c.designName} makes its own " +
      "clock -- a DDR3 system's is its MIG profile's (mig=), and a DDR2 PHY makes its own")
    c.copy(systems = c.systems.map(s => if (makesItsClock(s)) s.atClock(mhz) else s))
  }
}

/** `mig=<profile>`: the MIG profile, and each DDR3 system's clock and its
  * PLL's MIG input from it. Refused for a design with no MIG. */
object MigOverride {
  /** The profile named `name`; an unknown one is refused, naming the known. */
  def profile(name: String): MigProfile = MigProfile.all.find(_.name.equalsIgnoreCase(name)).getOrElse(
    throw new IllegalArgumentException(s"mig=$name: no MIG profile $name (known: ${MigProfile.all.map(_.name).mkString(", ")})"))

  private def migClocked(sys: JopSystem): Boolean = sys.plls.exists(_.outputs.exists(_.role == PllRole.MigSys))

  def apply(c: JopConfig, p: MigProfile): JopConfig = {
    require(c.migProfile.isDefined && c.systems.exists(migClocked),
      s"mig=${p.name}: ${c.designName} has no MIG, so it has no profile to choose")
    c.copy(migProfile = Some(p), systems = c.systems.map { sys =>
      if (!migClocked(sys)) sys
      else sys.copy(clkFreq = HertzNumber(p.uiClkHz), plls = sys.plls.map(pll => pll.copy(outputs = pll.outputs.map(o =>
        if (o.role == PllRole.MigSys) o.copy(mhz = BigDecimal(p.migInputMhz)) else o))))
    })
  }
}

/** `mshrs=<n>`: the DRAM L2's misses in flight (`l2MshrCount`), a power of
  * two, which JopMemoryConfig checks. */
object MshrsOverride {
  def apply(c: JopConfig, n: Int): JopConfig = {
    c.requireDramL2(s"mshrs=$n")
    c.copy(systems = c.systems.map(sys =>
      PresetSwitches.onCores(sys)(cc => cc.copy(memConfig = cc.memConfig.copy(l2MshrCount = n)))))
  }
}

/** `mem=<bytes>`: the main memory size. */
object MemOverride {
  def apply(c: JopConfig, bytes: Int): JopConfig = {
    require(bytes > 0, s"mem=$bytes: mem takes a positive number of bytes")
    c.copy(systems = c.systems.map(sys =>
      PresetSwitches.onCores(sys)(cc => cc.copy(memConfig = cc.memConfig.copy(mainMemSize = bytes)))))
  }
}

/** `cmpsync`: the single global lock (CmpSync) in place of per-object
  * hardware locking (Ihlu). */
object CmpSyncOverride {
  def apply(c: JopConfig): JopConfig =
    c.copy(systems = c.systems.map(sys => PresetSwitches.onCores(sys)(_.copy(useCmpSync = true))))
}
