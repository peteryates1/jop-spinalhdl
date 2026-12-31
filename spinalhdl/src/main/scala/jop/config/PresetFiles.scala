// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters._

/**
 * The presets, as data files (status item 220, steps 3.2.3-3.2.4):
 * `<dir>/<assembly>/<name>.toml`, each a whole configuration as ConfigToml
 * reads it, grouped in a folder per assembly (the owner's choice,
 * 2026-12-25). A preset's name stays flat: `wukongSdram` is found in
 * whichever folder holds it, and a name in two folders is refused. The
 * resolver (Presets.resolve) reads them, and the switches vary them.
 *
 * `default` is `presets/` at the repository's root, read relative to the
 * working directory as `setup/` is: every build and test runs sbt from there.
 */
case class PresetFiles(dir: Path) {
  import PresetFiles.nameOf

  private def list(d: Path): Seq[Path] =
    if (!Files.isDirectory(d)) Nil
    else { val s = Files.list(d); try s.iterator.asScala.toSeq.sorted finally s.close() }

  /** Every preset file, `<dir>/<assembly>/<name>.toml`. */
  private def files: Seq[Path] =
    list(dir).filter(Files.isDirectory(_)).flatMap(list).filter(p => Files.isRegularFile(p) && p.toString.endsWith(".toml"))

  /** The presets here, by name. */
  def names: Seq[String] = files.map(nameOf).distinct.sorted

  /** The presets for `assembly`, which their folder names. */
  def of(assembly: String): Seq[String] = list(dir.resolve(assembly)).filter(_.toString.endsWith(".toml")).map(nameOf)

  /** Preset `name`'s file, if it is one here; a name in two folders is
    * refused, naming both. */
  def find(name: String): Option[Path] = files.filter(nameOf(_) == name) match {
    case Seq()  => None
    case Seq(f) => Some(f)
    case many   => throw new IllegalArgumentException(
      s"preset $name is in ${many.size} folders: ${many.map(_.getParent.getFileName).mkString(", ")}")
  }

  /** Preset `name`'s file; refused if there is none. */
  def file(name: String): Path = find(name).getOrElse(throw new IllegalArgumentException(s"no preset $name in $dir"))

  /** Preset `name`, if it is a file here. */
  def read(name: String, registry: DeviceRegistry = DeviceRegistry.builtin): Option[JopConfig] =
    find(name).map(PresetFiles.load(_, registry))
}

object PresetFiles {
  val default: PresetFiles = PresetFiles(Paths.get("presets"))

  /** Those of the components too. */
  def everywhere: Seq[PresetFiles] = default +: Components.default.presets

  def nameOf(p: Path): String = p.getFileName.toString.stripSuffix(".toml")

  /** The configuration in this file; one that does not read is refused, naming it. */
  def load(f: Path, registry: DeviceRegistry = DeviceRegistry.builtin): JopConfig =
    try ConfigToml.read(new String(Files.readAllBytes(f), StandardCharsets.UTF_8), registry)
    catch { case e: IllegalArgumentException => throw new IllegalArgumentException(s"$f: ${e.getMessage}", e) }
}
