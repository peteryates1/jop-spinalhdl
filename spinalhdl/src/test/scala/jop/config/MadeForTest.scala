// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.ConstGenerator

/** What a program says at its start that it was made for (status item 249). */
class MadeForTest extends AnyFunSuite {
  private def says(preset: String, switches: String*): String = {
    val const = ConstGenerator.generate(Presets.resolve(preset, (preset +: switches).toArray), NetIdentity.shared, preset +: switches)
    """public static final String MADE_FOR = "(.*)";""".r.findFirstMatchIn(const).getOrElse(fail("Const has no MADE_FOR")).group(1)
  }

  test("the design, its board, cores and clock") {
    assert(says("xc7k325tSmp") == "xc7k325tSmp on qmtech-xc7k325t, 2 cores, 100 MHz")
    assert(says("xc7k325tDdr3") == "xc7k325tDdr3 on qmtech-xc7k325t, 1 core, 100 MHz")
  }

  test("its switches, in one order whichever they were given in") {
    val a = says("xc7k325tSmp", "cores=4", "l2sets=2048")
    assert(a == says("xc7k325tSmp", "l2sets=2048", "cores=4"))
    assert(a.contains("cores=4") && a.contains("l2sets=2048") && a.endsWith(" on qmtech-xc7k325t, 4 cores, 100 MHz"))
  }

  test("each system of a design with two") {
    val two = AllConfigs.presets.collectFirst { case (name, c) if c.systems.size > 1 => name }.get
    assert(says(two).count(_ == ',') >= 3 && says(two).contains(" and "), says(two))
  }

  test("every preset's is one short line that Java and a terminal take") {
    for ((name, _) <- AllConfigs.presets) {
      val s = says(name)
      assert(s.matches("[ -!#-\\[\\]-~]{10,120}") && s.startsWith(name + " on "), s)
    }
  }
}
