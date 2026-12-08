// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path, Paths}
import scala.sys.process._

import jop.generate.HwVerifyDescriptor
import jop.system.JopTopVerilog

/**
 * THE CONSOLE'S BAUD, READ BACK OUT OF EVERY PRESET'S SUMMARY -- status item 126.
 *
 * The rate is baked in at elaboration and the build summary records it; the
 * console flow (`fpga/console.mk`, through `fpga/scripts/summary_baud`) reads
 * it back from there, and so does `run_bench`. Until 2026-12-08 that read had
 * no test: `check-console-baud.sh` passed `BAUD=` by hand, so a renamed label,
 * an added field or a changed per-system prefix in `configSummary` would have
 * left the derived BAUD empty or wrong with every guard green. It had gone
 * wrong once already -- a multi-system summary shifted the column and the
 * derivation returned the literal string "baud:".
 *
 * So: every preset's summary, written by the generator itself, is put through
 * the console flow's derivation (make's own BAUD, not a copy of its parsing),
 * and the answer must be the rate the CONFIG states for that system -- as
 * `HwVerifyDescriptor` reports it, which reads the config directly and never
 * sees the summary. Two derivations of one fact, held to each other.
 *
 * `check-console-baud.sh` asks the other half: whether every board's flow
 * reaches this derivation. It cannot run the generator (`make check-build`
 * has no toolchain), so it uses summaries this generator wrote on 2026-12-08.
 */
class ConsoleBaudDerivationTest extends AnyFunSuite {

  /** Every preset, found by reflection as PresetIsBuiltTest finds them, but
    * also those whose parameters all have defaults (the dual Wukong build is
    * one: a test of multi-system summaries that skipped it would test none). */
  private val presets: Seq[(String, JopConfig)] = {
    val obj = JopConfig
    val methods = obj.getClass.getMethods.toSeq
    def defaults(name: String, n: Int): Option[Seq[AnyRef]] = {
      val ds = (1 to n).map(i => methods.find(m => m.getName == s"$name$$default$$$i" && m.getParameterCount == 0))
      if (ds.forall(_.isDefined)) Some(ds.map(_.get.invoke(obj))) else None
    }
    methods
      .filter(m => m.getReturnType == classOf[JopConfig] && !m.getName.contains("$"))
      .flatMap { m =>
        val args = if (m.getParameterCount == 0) Some(Seq.empty) else defaults(m.getName, m.getParameterCount)
        args.map(a => m.getName -> m.invoke(obj, a: _*).asInstanceOf[JopConfig])
      }
      .sortBy(_._1)
  }

  /** The board flow the derivation is run through. Which one does not matter
    * to the answer -- console.mk is shared -- and check-console-baud.sh runs
    * every board's against the same derivation. */
  private val board = "fpga/qmtech-xc7a100t-wukong"

  private val tmp: Path = Files.createTempDirectory("console-baud")

  /** Write `summary` where a build would, and return the BAUD console.mk
    * derives from it: "" when it refuses. */
  private def derived(name: String, entity: String, summary: String, system: Option[String]): String = {
    val cfgDir = tmp.resolve(name)
    Files.createDirectories(cfgDir.resolve("rtl"))
    Files.write(cfgDir.resolve("rtl").resolve(s"$entity.summary.txt"), summary.getBytes("UTF-8"))
    // `env -u`: an inherited BAUD -- even an empty one, which `?=` counts as
    // set -- would decide the answer.
    val cmd = Seq("env", "-u", "BAUD", "-u", "SYSTEM",
      "make", "-s", "--no-print-directory", "-C", board,
      "--eval", "jop-test-baud: ; @echo \"$(BAUD)\"", "jop-test-baud",
      s"CFG_DIR=$cfgDir") ++ system.map(s => s"SYSTEM=$s")
    val out = new StringBuilder
    val rc = Process(cmd).!(ProcessLogger(l => out.append(l).append('\n'), _ => ()))
    assert(rc == 0, s"make itself failed for $name: ${cmd.mkString(" ")}")
    out.toString.linesIterator.toSeq.lastOption.getOrElse("").trim
  }

  /** The config's own statement of each system's rate ("" = no UART). */
  private def stated(name: String, config: JopConfig): Map[Option[String], String] = {
    val desc = HwVerifyDescriptor.generate(config, name, Seq.empty).linesIterator
      .map(_.split("=", 2)).collect { case Array(k, v) => k -> v }.toMap
    val hasUart = config.resolvedSystems.map(s => s.name -> s.effectiveDevices.values.exists(_.deviceType.key == "uart")).toMap
    val first = config.resolvedSystems.head.name
    val each: Seq[(Option[String], String)] = if (config.resolvedSystems.size > 1)
      config.resolvedSystems.map(s => (Some(s.name): Option[String]) -> (if (hasUart(s.name)) desc(s"BAUD_${s.name}") else ""))
    else Seq.empty
    (each :+ ((None: Option[String]) -> (if (hasUart(first)) desc("BAUD") else ""))).toMap
  }

  test("the presets are found, multi-system ones included") {
    assert(presets.size > 40, s"found ${presets.size} presets")
    assert(presets.exists(_._2.resolvedSystems.size > 1), "no multi-system preset was found")
  }

  test("every preset's summary yields the rate its config states, for every system") {
    val results = for {
      (name, config) <- presets
      summary = JopTopVerilog.configSummary(name, config)
      (system, want) <- stated(name, config).toSeq.sortBy(_._1)
      got = derived(name, config.entityName, summary, system)
    } yield (s"$name${system.fold("")(s => s" SYSTEM=$s")}", got, want)
    val wrong = results.collect { case (what, got, want) if got != want =>
      s"$what: derived '$got', the config states '$want'" }
    info(s"${presets.size} presets, ${results.size} derivations, " +
      s"rates seen: ${results.map(_._3).distinct.sorted.mkString(", ")}")
    assert(wrong.isEmpty, s"${wrong.size} derivation(s) wrong:\n  " + wrong.mkString("\n  "))
  }

  /** Every real dual preset runs both halves at 2 Mbaud, so the case above
    * cannot tell "this system's rate" from "the first system's" -- and the
    * derivation used to take the first (`head -1`), right only because the two
    * agreed. Give the halves different rates and ask for each. */
  test("a multi-system summary yields the rate of the system asked for, and refuses an unknown one") {
    val dual = JopConfig.wukongDualIndependentSmp()
    val split = dual.copy(systems = dual.systems.map { s =>
      if (s.name != "sdr") s
      else s.copy(devices = s.devices.map { case (k, d) =>
        k -> (if (d.deviceType.key == "uart") d.copy(params = d.params + ("baudRate" -> 1000000)) else d)
      })
    })
    val summary = JopTopVerilog.configSummary("dualSplitRates", split)
    val want = stated("dualSplitRates", split)
    assert(want(Some("sdr")) == "1000000" && want(Some("ddr3")) == "2000000",
      s"the split config is not split: $want")
    for (sys <- Seq(Some("ddr3"), Some("sdr"), None))
      assert(derived("dualSplitRates", split.entityName, summary, sys) == want(sys),
        s"SYSTEM=${sys.getOrElse("(none)")}")
    assert(derived("dualSplitRates", split.entityName, summary, Some("nosuch")) == "",
      "SYSTEM=nosuch must refuse, not fall back to the first system's rate")
  }
}
