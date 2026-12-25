// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/**
 * Every configuration, by name, for the tests that must hold for each
 * (status item 220, step 3.2.4):
 *  - the presets: the data files, presets/<assembly>/<name>.toml, each as the build
 *    resolves it;
 *  - the Scala configurations that are not presets -- JopConfig's zero-argument
 *    members (simulation, auMinimal, wukongDual, wukongBramFull) -- found by
 *    reflection, as these tests found the presets when the presets were
 *    Scala.
 *
 * A preset file leaves out what resolution derives (sync RAM, the memory
 * style, the method cache's step), so a test of those reads the resolved
 * systems (`config.resolvedSystems`, or `config.system`), not the raw ones.
 */
object AllConfigs {
  lazy val presets: Seq[(String, JopConfig)] = PresetFiles.default.names.map(n => n -> Presets(n))

  lazy val scala: Seq[(String, JopConfig)] = JopConfig.getClass.getMethods.toSeq
    .filter(m => m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig])
    .map(m => m.getName -> m.invoke(JopConfig).asInstanceOf[JopConfig])
    .sortBy(_._1)

  lazy val named: Seq[(String, JopConfig)] = presets ++ scala
}
