// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

/** A design that is no preset of the repository's, as $JOP_DESIGN names it (status item 231). */
class OwnDesignTest extends AnyFunSuite {
  private def design[T](name: String)(body: Path => T): T = {
    val f = Files.createTempDirectory("design").resolve(s"$name.toml")
    Files.copy(PresetFiles.default.file("wukongSdram"), f)
    try body(f) finally { Files.delete(f); Files.delete(f.getParent) }
  }

  test("it goes by its file's name, and the switches change it as they do a preset") {
    design("mine") { f =>
      assert(Presets.resolve("mine", Array("mine"), own = Some(f)) == Presets("wukongSdram"))
      assert(Presets.resolve("mine", Array("mine", "stackcache=2048"), own = Some(f)) == Presets("wukongSdram", "stackcache=2048"))
      assert(Presets.resolve("minimum", Array("minimum"), own = Some(f)) == Presets("minimum"))
    }
  }

  test("one with a preset's name is refused, and so is a mistake in it, naming the file") {
    design("minimum") { f =>
      val m = intercept[IllegalArgumentException](Presets.resolve("minimum", Array("minimum"), own = Some(f))).getMessage
      assert(m.contains(f.toString) && m.contains("is called minimum too"), m)
    }
    design("mine") { f =>
      Files.write(f, "assembly = \"nowhere\"\n".getBytes)
      val m = intercept[IllegalArgumentException](Presets.resolve("mine", Array("mine"), own = Some(f))).getMessage
      assert(m.startsWith(s"$f: ") && m.contains("nowhere"), m)
    }
  }
}
