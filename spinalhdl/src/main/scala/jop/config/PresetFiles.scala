// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters._

/**
 * The presets that are data files (status item 220, step 3.2.3):
 * `<dir>/<name>.toml`, each a whole configuration as ConfigToml reads it. The
 * resolver (JopTopVerilog.resolvePreset) takes a preset from here before its
 * Scala definitions, and its switches vary either alike.
 *
 * `default` is `presets/` at the repository's root, read relative to the
 * working directory as `setup/` is: every build and test runs sbt from there.
 */
case class PresetFiles(dir: Path) {

  /** The file preset `name` would be. */
  def file(name: String): Path = dir.resolve(s"$name.toml")

  /** The presets here, by name. */
  def names: Seq[String] =
    if (!Files.isDirectory(dir)) Nil
    else {
      val s = Files.list(dir)
      try s.iterator.asScala.map(_.getFileName.toString).filter(_.endsWith(".toml")).map(_.stripSuffix(".toml"))
        .toSeq.sorted
      finally s.close()
    }

  /** Preset `name`, if it is a file here; a file that does not read is
    * refused, naming it. */
  def read(name: String, registry: DeviceRegistry = DeviceRegistry.builtin): Option[JopConfig] = {
    val f = file(name)
    if (!Files.isRegularFile(f)) None
    else Some(try ConfigToml.read(new String(Files.readAllBytes(f), StandardCharsets.UTF_8), registry)
      catch { case e: IllegalArgumentException => throw new IllegalArgumentException(s"$f: ${e.getMessage}", e) })
  }
}

object PresetFiles {
  val default: PresetFiles = PresetFiles(Paths.get("presets"))
}
