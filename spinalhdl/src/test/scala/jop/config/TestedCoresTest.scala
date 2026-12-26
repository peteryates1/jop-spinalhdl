// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.system.JopTopVerilog

/**
 * tested.toml (status item 220, step 3.9): the cores CI runs DoAll on. Every
 * preset's core is one of them, so what this repository ships is tested as a
 * whole and not only choice by choice.
 */
class TestedCoresTest extends AnyFunSuite {
  test("every core of every preset is on the list") {
    val missing = for ((name, c) <- AllConfigs.presets; s <- c.resolvedSystems; core <- s.coreConfigs;
                       said = TestedCores.describe(c.builtCoreConfig(s, core)); if !said.startsWith("tested, "))
      yield s"$name/${s.name}: $said"
    assert(missing.isEmpty, missing.distinct.mkString("\n", "\n",
      "\nAdd the core to tested.toml, so that CI tests it, or give the preset one that is there."))
  }

  test("no two entries are one core, or have one name, and each is some preset's") {
    val all = TestedCores.all
    assert(all.map(_.name).distinct == all.map(_.name) && all.size >= 18)
    for (Seq(a, b) <- all.combinations(2)) assert(a.options != b.options, s"${a.name} and ${b.name} are the same core")
    assert(all.forall(_.name.matches("[a-z][a-z-]*")), "a name is a CI job's and a script's argument")
  }

  test("each choice a bytecode offers is in some tested core") {
    val offered = BytecodeConfig.all.flatMap(e => (e.constraint match {
      case ImpConstraint.Asm         => Seq("microcode", "hardware")
      case ImpConstraint.JavaOk      => Seq("java", "microcode", "hardware")
      case ImpConstraint.NoMicrocode => Seq("java", "hardware")
      case ImpConstraint.JavaOnly    => Seq("java")
    }).map(e.name -> _))
    val tested = TestedCores.all.flatMap(_.options).toSet
    assert(offered.filterNot(tested) == Nil)
  }

  test("a build's summary says which core it is, and what differs in one that is not tested") {
    def summary(name: String, switches: String*) = {
      val s = JopTopVerilog.configSummary(name, Presets(name, switches: _*))
      s.linesIterator.filter(_.contains("Core: ")).mkString("\n")
    }
    assert(summary("ep4cgx150Serial").contains("tested, \"div\""))
    val one = summary("ep4cgx150Serial", "bc=fmul:hw")
    assert(one.contains("NOT among the tested ones") && one.contains("\"div\"; here fmul is hardware, not java"), one)
    assert(!one.contains("more"), one)
    // As built: the board's rule gives eight cores another method cache.
    val smp = summary("wukongDdr3Smp", "cores=8")
    assert(smp.contains("\"div\"; here method cache is 16384 bytes in 32 blocks, not 8192 bytes in 64 blocks"), smp)
    // Both systems of a two-system design.
    assert(summary("wukongDualSmp").linesIterator.size == 2)
    assert(TestedCores.describe(JopCoreConfig(), Nil).contains("no tested.toml"))
  }

  test("a difference of many options is summed up") {
    val said = TestedCores.describe(JopCoreConfig(bytecodes = Map("double" -> "hw")), TestedCores.all.filter(_.name == "default"))
    assert(said.contains(", and "), said)
  }

  test("a broken file is refused, naming what is missing") {
    val f = java.nio.file.Files.createTempFile("tested", ".toml")
    try for ((text, why) <- Seq("[[core]]\nname = \"a\"\npreset = \"b\"\n" -> "core 1 has no what", "" -> "names no core", "[[core" -> "line")) {
      java.nio.file.Files.write(f, text.getBytes("UTF-8"))
      val m = intercept[IllegalArgumentException](TestedCores.read(f)).getMessage
      assert(m.contains(why), m)
    } finally java.nio.file.Files.delete(f)
  }
}
