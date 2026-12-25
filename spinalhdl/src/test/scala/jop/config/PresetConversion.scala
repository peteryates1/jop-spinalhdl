// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}

import jop.system.JopTopVerilog

/**
 * Writes the Scala presets as data files (status item 220, step 3.2.4):
 *
 *   sbt "Test/runMain jop.config.PresetConversion <preset> ..."
 *
 * writes presets/<preset>.toml for each, from the case resolveBase still has
 * for it. A tool for the conversion, which goes with the Scala presets.
 *
 * WITHOUT WHAT RESOLUTION DERIVES (the owner's choice, 2026-12-25). Many Scala
 * presets are built from another's `base.system` -- the RESOLVED system -- so
 * they carry sync RAM, the memory style and its microcode path, and
 * sometimes the method cache's step for the core count, all of which
 * resolution fills in again. `unresolved` tries every field of every core
 * configuration at its default, and keeps the default wherever the configuration
 * as built does not change (equal, and printing the same): exactly what
 * resolution re-derives goes, and nothing a preset chose. A stepped method
 * cache left in a file would be wrong under `cores=`, too.
 *
 * Each file's header carries its Scala definition's doc comment, so what the
 * definitions knew outlives them.
 */
object PresetConversion {

  private val resolverSource = Paths.get("spinalhdl/src/main/scala/jop/system/JopTopVerilog.scala")
  private val presetSource = Paths.get("spinalhdl/src/main/scala/jop/config/JopConfig.scala")

  private def text(p: java.nio.file.Path) = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  /** resolveBase's cases: each preset still in Scala, and the expression it is. */
  lazy val scalaCases: Seq[(String, String)] = {
    val src = text(resolverSource)
    val body = src.substring(src.indexOf("private def resolveBase"), src.indexOf("case other =>"))
    """(?m)^\s*case\s+"(\w+)"\s*=>\s*(.+?)\s*$""".r.findAllMatchIn(body).map(m => m.group(1) -> m.group(2)).toSeq
  }

  /** The configuration as built: its systems resolved. */
  def built(c: JopConfig): JopConfig = c.copy(systems = c.resolvedSystems)

  private def same(a: JopConfig, b: JopConfig): Boolean = a == b && a.toString == b.toString

  /** `c` without what resolution derives: each core configuration's field
    * at its default wherever the configuration as built does not change. */
  def unresolved(c: JopConfig): JopConfig = {
    val target = built(c)
    val spec = ConfigToml.coreSpec
    val dflt = JopCoreConfig()
    def minimize(cc: JopCoreConfig, place: JopCoreConfig => JopConfig): JopCoreConfig =
      spec.fields.indices.foldLeft(cc) { (cur, i) =>
        val d = dflt.productElement(i)
        if (cur.productElement(i) == d) cur
        else scala.util.Try(spec.construct(cur.productIterator.toIndexedSeq.updated(i, d)).asInstanceOf[JopCoreConfig])
          .toOption.filter(cand => scala.util.Try(same(built(place(cand)), target)).getOrElse(false)).getOrElse(cur)
      }
    val out = c.copy(systems = c.systems.zipWithIndex.map { case (sys, si) =>
      def inConfig(s: JopSystem) = c.copy(systems = c.systems.updated(si, s))
      val core = minimize(sys.coreConfig, cc => inConfig(sys.copy(coreConfig = cc)))
      val s1 = sys.copy(coreConfig = core)
      s1.copy(perCoreConfigs = s1.perCoreConfigs.map(pcc => pcc.indices.foldLeft(pcc) { (cur, k) =>
        cur.updated(k, minimize(cur(k), cc => inConfig(s1.copy(perCoreConfigs = Some(cur.updated(k, cc))))))
      }))
    })
    require(same(built(out), target), s"${c.designName}: leaving out what resolution derives changed the design")
    out
  }

  /** What JopConfig.scala says about `def <fn>` (or `val <fn>`): the doc
    * comment or `//` block just above it, then the `//` comments in its body,
    * in order -- the rationale its fields carry, which the file must keep. */
  def docComment(fn: String): Seq[String] = {
    val lines = text(presetSource).split("\n").toSeq
    val at = lines.indexWhere(l => l.matches(s"""  (def|val|lazy val)\\s+$fn\\b.*"""))
    if (at < 0) return Nil
    def clean(l: String) = l.trim.stripPrefix("/**").stripSuffix("*/").trim.stripPrefix("*")
      .stripPrefix("//").stripPrefix(" ").replaceAll("\\s+$", "")
    // Above: a /** */ block ending on the line before, or a run of // lines.
    val above =
      if (at > 0 && lines(at - 1).trim.endsWith("*/")) {
        val start = (at - 1 to 0 by -1).find(i => lines(i).trim.startsWith("/**")).getOrElse(at - 1)
        lines.slice(start, at).map(clean)
      } else {
        val start = (at - 1 to 0 by -1).takeWhile(i => lines(i).trim.startsWith("//")).lastOption.getOrElse(at)
        lines.slice(start, at).map(clean)
      }
    // Its body: up to the next member at the object's indentation.
    val end = ((at + 1) until lines.size).find(i => lines(i).matches("  (def|val|lazy val|private|/\\*\\*|//).*") ||
      lines(i).startsWith("}")).getOrElse(lines.size)
    val inside = lines.slice(at + 1, end).filter(_.trim.startsWith("//")).map(clean)
    def trimmed(xs: Seq[String]) = xs.dropWhile(_.isEmpty).reverse.dropWhile(_.isEmpty).reverse
    trimmed(trimmed(above) ++ (if (inside.isEmpty) Nil else Seq("") ++ trimmed(inside)))
  }

  /** The `//` comment just above `case "<name>"` in resolveBase, which goes
    * with the case. */
  def resolverComment(name: String): Seq[String] = {
    val lines = text(resolverSource).split("\n").toSeq
    val at = lines.indexWhere(_.matches(s"""\\s*case\\s+"$name"\\s*=>.*"""))
    if (at <= 0) Nil
    else {
      val start = (at - 1 to 0 by -1).takeWhile(i => lines(i).trim.startsWith("//")).lastOption.getOrElse(at)
      lines.slice(start, at).map(_.trim.stripPrefix("//").stripPrefix(" ").replaceAll("\\s+$", ""))
    }
  }

  /** Preset `name`'s data file, from its Scala case. */
  def file(name: String): String = {
    val expr = scalaCases.toMap.getOrElse(name, throw new IllegalArgumentException(s"no Scala case for $name"))
    val fn = """JopConfig\.(\w+)""".r.findFirstMatchIn(expr).map(_.group(1)).getOrElse(
      throw new IllegalArgumentException(s"$name: its case is not a JopConfig definition ($expr)"))
    val noFiles = PresetFiles(Paths.get("presets-none-during-conversion"))
    val c = unresolved(JopTopVerilog.resolvePreset(name, Array(name), noFiles))
    val doc = docComment(fn)
    val said = resolverComment(name)
    val about =
      (if (doc.isEmpty) Seq(s"$name.") else (s"$name -- from JopConfig.$fn:" +: doc)) ++
      (if (said.isEmpty) Nil else Seq("", "From its case in JopTopVerilog.resolveBase:") ++ said) ++
      Seq("", "A preset as data (status item 220, step 3.2.4): the build reads it as",
        "written, and the switches vary it (cores=, mhz=, ...). Each field is named",
        "as in its configuration class; one left out has its class's default.")
    "# SPDX-License-Identifier: GPL-3.0-or-later\n# Copyright (C) 2026 Peter Yates\n\n" +
      about.map(l => if (l.isEmpty) "#" else s"# $l").mkString("\n") + "\n\n" + ConfigToml.write(c)
  }

  /** `[--out <dir>] <preset> ...`: the files go to `dir`, presets/ unless given. */
  def main(args: Array[String]): Unit = {
    val (dir, names) = args.toSeq match {
      case "--out" +: d +: rest => (Paths.get(d), rest)
      case rest                 => (Paths.get("presets"), rest)
    }
    for (name <- if (names == Seq("all")) scalaCases.map(_._1) else names) {
      val p = dir.resolve(s"$name.toml")
      Files.createDirectories(p.getParent)
      Files.write(p, file(name).getBytes(StandardCharsets.UTF_8))
      println(s"wrote $p")
    }
  }
}
