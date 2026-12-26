// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters._

/**
 * The components plugged into this checkout (status item 220, step 3.8): each
 * folder in components/, or link to one, a device from a repository of its own.
 * components/README.md says what one holds.
 *
 * The build compiles their sources (build.sbt), and the make files take them as
 * inputs (fpga/scala.mk, java/config.mk). Here are their presets.
 */
case class Components(dir: Path) {
  def names: Seq[String] =
    if (!Files.isDirectory(dir)) Nil
    else { val s = Files.list(dir); try s.iterator.asScala.filter(Files.isDirectory(_)).map(_.getFileName.toString).toSeq.sorted finally s.close() }

  def presets: Seq[PresetFiles] = names.map(n => PresetFiles(dir.resolve(n).resolve("presets")))
}

object Components {
  /** Read from the working directory, as presets/ is. */
  val default: Components = Components(Paths.get("components"))
}
