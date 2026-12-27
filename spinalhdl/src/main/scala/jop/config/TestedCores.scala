// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.tomlj.Toml

/**
 * The cores CI tests (status item 220, step 3.9): tested.toml names each with a
 * preset that has it, and CI runs DoAll on every one, every night. Each choice a
 * core offers was tested before; most combinations of them were not.
 */
case class TestedCore(name: String, preset: String, what: String) {
  /** The core, as that preset builds it. */
  lazy val config: JopCoreConfig = {
    val c = Presets(preset)
    val s = c.resolvedSystems.head
    c.builtCoreConfig(s, s.coreConfigs.head)
  }
  lazy val options: Map[String, String] = TestedCores.optionsOf(config)
}

object TestedCores {
  /** What makes a core another one, as far as DoAll in simulation can tell: each
    * option and its value, as built. tested.toml says what is left out. */
  def optionsOf(b: JopCoreConfig): Map[String, String] = {
    val m = b.memConfig
    def cache(on: Boolean, ways: Int, fields: Int) = if (on) s"${1 << ways} x ${1 << fields}" else "none"
    b.resolved.map { case (name, i) => name -> i.toString.toLowerCase } ++ Map(
      "DSP multiplier" -> (if (b.useDspMul) "yes" else "no"),
      "stack cache"    -> (if (!b.useStackCache) "no" else m.stackRegionWordsPerCore match {
        case 8192 => "yes" case words => s"for $words words" }),
      "stack RAM"      -> s"${1 << b.ramWidth} words",
      "method cache"   -> s"${1 << b.jpcWidth} bytes in ${1 << b.blockBits} blocks",
      "object cache"   -> cache(m.useOcache, m.ocacheWayBits, m.ocacheIndexBits),
      "array cache"    -> cache(m.useAcache, m.acacheWayBits, m.acacheFieldBits),
      "card table"     -> (if (m.hasCardTable) "yes" else "no"))
  }

  /** The cores `file` names. */
  def read(file: Path): Seq[TestedCore] = {
    val t = Toml.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
    require(!t.hasErrors, s"$file: ${t.errors.get(0)}")
    val cores = t.getArrayOrEmpty("core")
    require(!cores.isEmpty, s"$file names no core")
    (0 until cores.size).map { i =>
      val c = cores.getTable(i)
      def get(key: String) = Option(c.getString(key)).getOrElse(
        throw new IllegalArgumentException(s"$file: core ${i + 1} has no $key"))
      TestedCore(get("name"), get("preset"), get("what"))
    }
  }

  /** Read from the working directory, as presets/ is. */
  private val file = Paths.get("tested.toml")
  lazy val all: Seq[TestedCore] = if (Files.exists(file)) read(file) else Nil

  def named(name: String): TestedCore = all.find(_.name == name).getOrElse(throw new IllegalArgumentException(
    s"no tested core '$name' (tested.toml has ${all.map(_.name).mkString(", ")})"))

  /** Whether core `b` is one of them, for a build's summary: which, or else the
    * closest and what differs. */
  def describe(b: JopCoreConfig, cores: Seq[TestedCore] = all): String = {
    val mine = optionsOf(b)
    if (cores.isEmpty) "no tested.toml here to compare it with"
    else cores.find(_.options == mine) match {
      case Some(t) => s"""tested, "${t.name}": ${t.what}"""
      case None =>
        def differs(t: TestedCore) = mine.toSeq.filter { case (k, v) => t.options(k) != v }.sortBy(_._1)
        val t = cores.minBy(differs(_).size)
        val d = differs(t)
        s"""NOT among the tested ones (tested.toml). Closest is "${t.name}"; here """ +
          d.take(4).map { case (k, v) => s"$k is $v, not ${t.options(k)}" }.mkString(", ") +
          (if (d.size > 4) s", and ${d.size - 4} more" else "")
    }
  }
}
