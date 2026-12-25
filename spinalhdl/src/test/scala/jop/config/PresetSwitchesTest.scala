// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.system.JopTopVerilog

/**
 * A preset's arguments are named switches (status item 220, step 3.2.1): a
 * preset becomes one configuration, as a data file can hold it, and a switch
 * changes it the same way on any preset. Until then 17 presets took
 * positional arguments, each read by its own Scala function.
 */
class PresetSwitchesTest extends AnyFunSuite {

  private def resolve(preset: String, args: String*): JopConfig =
    JopTopVerilog.resolvePreset(preset, (preset +: args).toArray)

  /** Each preset that took a core count, with two argument lists. */
  private val coreCounted: Seq[(String, Seq[String], Seq[String])] = Seq(
    ("ep4cgx150Smp", Seq("2"), Seq("4")),
    ("ep4cgx150BramSmp", Seq("4"), Seq("2")),
    ("wukongFullSmp", Seq("2"), Seq("3")),
    ("wukongSdrSmp", Seq("4"), Seq("2")),
    ("wukongSdrSmpSim", Seq("2"), Seq("3")),
    ("wukongSmp", Seq("2"), Seq("4")),
    ("wukongDdr3Smp", Seq("4"), Seq("2")),
    ("wukongDdr3SmpMshr", Seq("4", "4"), Seq("2", "8")),
    ("wukongSmpMinimal", Seq("2"), Seq("4")),
    ("ae115fbDdr2Smp", Seq("2"), Seq("4")),
    ("ae115fbDdr2SmpMshr", Seq("2", "4"), Seq("4", "2")),
    ("xc7a100tDbSmp", Seq("2"), Seq("4")))

  /** Every preset that took positional arguments, and argument lists to
    * try: each list, as positions, against the same values as switches
    * (PresetSwitches.positional names them). */
  private val migs = hw.MigProfile.all.map(_.name)
  private val grids: Seq[(String, Seq[Seq[String]])] = Seq(
    "ep4cgx150Smp" -> (for (n <- Seq("1", "2", "4", "8"); m <- Seq("50", "80"); cs <- Seq(Nil, Seq("cmpsync")))
      yield Seq(n, m) ++ cs),
    "ep4cgx150BramSmp" -> (for (n <- Seq("2", "4"); m <- Seq("50", "60")) yield Seq(n, m)),
    "cyc5000Smp" -> Seq("1", "2", "3").map(Seq(_)),
    "wukongSdram" -> Seq("80", "100").map(Seq(_)),
    "wukongFullSmp" -> Seq("1", "2", "4").map(Seq(_)),
    "wukongSmp" -> Seq("1", "2", "4").map(Seq(_)),
    "wukongSdrSmp" -> (for (n <- Seq("2", "4"); m <- Seq("80", "100")) yield Seq(n, m)),
    "wukongSdrSmpSim" -> (for (n <- Seq("2", "3"); b <- Seq("131072", "262144")) yield Seq(n, b)),
    "wukongDdr3Smp" -> (for (n <- Seq("2", "4"); g <- migs) yield Seq(n, g)),
    "wukongDdr3SmpMshr" -> (for (n <- Seq("2", "4"); k <- Seq("2", "8"); g <- migs) yield Seq(n, k, g)),
    "wukongSmpMinimal" -> Seq("1", "2", "4").map(Seq(_)),
    "ae115fbDdr2Smp" -> Seq("1", "2", "4").map(Seq(_)),
    "ae115fbDdr2SmpMshr" -> (for (n <- Seq("2", "4"); k <- Seq("2", "4")) yield Seq(n, k)),
    "xc7a100tDbSmp" -> Seq("1", "2", "4").map(Seq(_)),
    "wukongDualIndependent" -> (for (m <- Seq("80", "100"); g <- migs) yield Seq(m, g)),
    "wukongDualSmp" -> (for (n <- Seq("1", "2"); m <- Seq("80", "100")) yield Seq(n, m)),
    "colorlightDbI9PlusSdram" -> Seq("50", "60", "75").map(Seq(_)))

  /** What the resolver did with each preset's positions before they became
    * switches (status item 220, step 3.2.1): the preset's Scala function, at
    * the values given and the resolver's own defaults otherwise -- which were
    * not always the function's (ep4cgx150BramSmp's clock: 60, not 50).
    * Before the positional form was refused, a test held this equal to it at
    * every grid point and at the defaults, as plain `==`. */
  private val byFunction: Map[String, Seq[String] => JopConfig] = {
    def int(v: Seq[String], i: Int, d: Int) = v.lift(i).map(_.toInt).getOrElse(d)
    def mig(v: Seq[String], i: Int) = v.lift(i).map(n => hw.MigProfile.all.find(_.name.equalsIgnoreCase(n)).get)
      .getOrElse(hw.MigProfile.Ddr3_400)
    Map(
      "ep4cgx150BramSmp" -> (v => JopConfig.ep4cgx150BramSmp(int(v, 0, 4), int(v, 1, 60))),
      "ep4cgx150Smp" -> (v => JopConfig.ep4cgx150Smp(int(v, 0, 2), int(v, 1, 80), v.lift(2).contains("cmpsync"))),
      "cyc5000Smp" -> (v => JopConfig.cyc5000Smp(int(v, 0, 2))),
      "wukongSdram" -> (v => v.headOption.map(m => JopConfig.wukongSdramAt(m.toInt)).getOrElse(JopConfig.wukongSdram)),
      "wukongFullSmp" -> (v => JopConfig.wukongFullSmp(int(v, 0, 2))),
      "wukongSmp" -> (v => JopConfig.wukongSmp(int(v, 0, 2))),
      "wukongSdrSmp" -> (v => JopConfig.wukongSdrSmp(int(v, 0, 4), int(v, 1, 100))),
      "wukongSdrSmpSim" -> (v => JopConfig.wukongSdrSmpSim(int(v, 0, 2), int(v, 1, 256 * 1024))),
      "wukongDdr3Smp" -> (v => JopConfig.wukongDdr3Smp(int(v, 0, 4), mig(v, 1))),
      "wukongDdr3SmpMshr" -> (v => JopConfig.wukongDdr3SmpMshr(int(v, 0, 4), int(v, 1, 4), mig(v, 2))),
      "wukongSmpMinimal" -> (v => JopConfig.wukongSmpMinimal(int(v, 0, 2))),
      "ae115fbDdr2Smp" -> (v => JopConfig.ae115fbDdr2Smp(int(v, 0, 2))),
      "ae115fbDdr2SmpMshr" -> (v => JopConfig.ae115fbDdr2SmpMshr(int(v, 0, 2), int(v, 1, 4))),
      "xc7a100tDbSmp" -> (v => JopConfig.xc7a100tDbSmp(int(v, 0, 2))),
      "wukongDualIndependent" -> (v => JopConfig.wukongDualIndependentSmp(sdrClkMhz = int(v, 0, 100), mig = mig(v, 1))),
      "wukongDualSmp" -> (v => JopConfig.wukongDualIndependentSmp(int(v, 0, 2), sdrClkMhz = int(v, 1, 100))),
      "colorlightDbI9PlusSdram" -> (v => JopConfig.colorlightDbI9PlusSdram(int(v, 0, 50))))
  }

  test("a positional argument is refused, naming the switches it became") {
    def refused(p: String, args: String*) = intercept[IllegalArgumentException](resolve(p, args: _*)).getMessage
    for ((p, args, want) <- Seq(
        ("ep4cgx150Smp", Seq("4", "60"), "ep4cgx150Smp cores=4 mhz=60"),
        ("ep4cgx150Smp", Seq("4", "80", "cmpsync"), "ep4cgx150Smp cores=4 mhz=80 cmpsync"),
        ("wukongDdr3SmpMshr", Seq("8", "4", "Ddr3_366"), "wukongDdr3SmpMshr cores=8 mshrs=4 mig=Ddr3_366"),
        ("wukongSdram", Seq("80"), "wukongSdram mhz=80"))) {
      val m = refused(p, args: _*)
      assert(m.contains(want), m)
    }
    // A preset that never took one names the argument it does not know.
    assert(refused("ep4cgx150Serial", "4").contains("4"))
    // More positions than the preset ever had.
    assert(refused("cyc5000Smp", "2", "3").contains("cyc5000Smp"))
  }

  /** `values`, which were positions, as the switches they became. */
  private def asSwitches(preset: String, values: Seq[String]): Seq[String] =
    PresetSwitches.positional(preset).zip(values).map {
      case ("cmpsync", v) => require(v == "cmpsync", s"$preset's cmpsync position takes the word cmpsync"); "cmpsync"
      case (name, v) => s"$name=$v"
    }

  test("every preset that took positional arguments is listed, with what each became") {
    assert(PresetSwitches.positional.keySet == grids.map(_._1).toSet)
    assert(byFunction.keySet == grids.map(_._1).toSet)
  }

  /** Where two configurations' printed forms first differ, with context:
    * the whole of either is thousands of characters. */
  private def firstDifference(a: Any, b: Any): String = {
    val (x, y) = (a.toString, b.toString)
    val i = x.zip(y).indexWhere { case (p, q) => p != q } match { case -1 => x.length min y.length; case k => k }
    val from = (i - 120) max 0
    s"at $i:\n  ${x.slice(from, i + 120)}\n  ${y.slice(from, i + 120)}"
  }

  /** A configuration as it is built: its systems resolved (JopConfig.
    * resolvedSystems fills in sync RAM, the memory style and the method
    * cache's step for the core count, keeping what is set). The positional
    * functions derived from `base.system`, which is the RESOLVED system, so
    * they carried those three filled in; a switch changes the raw system and
    * leaves them to resolution. Resolution is idempotent, so the built forms
    * are what to compare. */
  private def built(c: JopConfig): JopConfig = c.copy(systems = c.resolvedSystems)

  test("switches give the configuration the positional arguments gave") {
    for ((p, lists) <- grids; values <- lists) {
      val switches = asSwitches(p, values)
      val (byPosition, bySwitch) = (built(byFunction(p)(values)), built(resolve(p, switches: _*)))
      if (byPosition != bySwitch)
        fail(s"$p ${values.mkString(" ")} differs from $p ${switches.mkString(" ")} " +
          firstDifference(byPosition, bySwitch))
    }
  }

  test("no switch leaves a preset as it was: each changes what it names") {
    assert(resolve("wukongSmp", "cores=4").system.cpuCnt == 4)
    assert(resolve("wukongSdram", "mhz=80").system.clkFreq.toBigDecimal == BigDecimal(80000000))
    assert(resolve("ep4cgx150Smp", "cmpsync").system.coreConfig.useCmpSync)
    assert(resolve("wukongDdr3SmpMshr", "mshrs=8").system.coreConfig.memConfig.l2MshrCount == 8)
    assert(resolve("wukongSdrSmpSim", "mem=131072").system.coreConfig.memConfig.mainMemSize == 131072)
    assert(resolve("wukongDdr3Smp", "mig=Ddr3_366").migProfile.contains(hw.MigProfile.Ddr3_366))
  }

  test("a switch that cannot apply is refused by name") {
    def refused(p: String, args: String*) = intercept[IllegalArgumentException](resolve(p, args: _*)).getMessage
    // A DDR3 system's clock is its MIG profile's; the A-E115FB's DDR2 PHY makes its own.
    assert(refused("wukongDdr3Smp", "mhz=90").contains("mhz"))
    assert(refused("ae115fbDdr2Smp", "mhz=90").contains("mhz"))
    // A design with no MIG has no profile to choose.
    assert(refused("wukongSdram", "mig=Ddr3_366").contains("mig"))
    // An unknown profile was silently Ddr3_400 for wukongDualIndependent.
    assert(refused("wukongDualIndependent", "mig=Ddr3_999").contains("Ddr3_999"))
    assert(refused("wukongSmp", "cores=0").contains("cores"))
    assert(refused("wukongSmp", "cores=two").contains("cores"))
    assert(refused("wukongSmp", "cores=2", "cores=4").contains("cores"))
  }

  // The owner's choice (2026-12-25): a build's directory names its switches
  // in one order, so `cores=4 mhz=90` and `mhz=90 cores=4` -- one
  // configuration -- are one build, as `mcache=` and `bc=` were not before.
  test("a configuration's directory names its switches in one order, whatever order they were typed in") {
    val l = jop.generate.BuildLayout.default
    assert(l.configName("wukongSmp", Seq("mhz=90", "cores=4")) == "wukongSmp-cores4-mhz90")
    assert(l.configName("wukongSmp", Seq("bc=double:java", "cores=4")) == "wukongSmp-cores4-bcdouble_java")
    assert(l.configName("ep4cgx150Smp", Seq("mcache=14/5", "mhz=36", "cores=12")) ==
      "ep4cgx150Smp-cores12-mhz36-mcache14_5")
    assert(l.configName("ep4cgx150Smp", Seq("stack=512", "cmpsync", "baud=1000000", "uart=CP2102N")) ==
      "ep4cgx150Smp-cmpsync-uartCP2102N-baud1000000-stack512")
    // Typed in that order, a name is as it was.
    assert(l.configName("ep4cgx150Smp", Seq("cores=12", "mhz=36", "mcache=14/5")) ==
      "ep4cgx150Smp-cores12-mhz36-mcache14_5")
    assert(l.configName("ae115fbDdr2", Seq("stack=512")) == "ae115fbDdr2-stack512")
  }

  test("every switch the resolver takes has its place in that order") {
    for (a <- Seq("cores=2", "mhz=80", "mig=Ddr3_400", "mshrs=4", "mem=65536", "cmpsync", "perf", "uart=CP2102N",
                  "mcache=14/5", "l2sets=256", "bc=double:java", "methodmax=1024", "baud=1000000", "stack=512"))
      assert(PresetSwitches.rank(a) < PresetSwitches.order.size, a)
    assert(PresetSwitches.rank("ep4cgx150Smp") == PresetSwitches.order.size)
  }

  // A switch changes a field; it does not rename the system. So a name that
  // carried an argument (`smp$n`, printed in constraint headers as
  // `System: smp2`) would go stale under `cores=4`.
  test("a system's name does not carry its arguments") {
    for ((p, a, b) <- coreCounted) {
      val (na, nb) = (resolve(p, asSwitches(p, a): _*).systems.map(_.name),
        resolve(p, asSwitches(p, b): _*).systems.map(_.name))
      assert(na == nb, s"$p: ${a.mkString(" ")} names $na, ${b.mkString(" ")} names $nb")
    }
  }
}
