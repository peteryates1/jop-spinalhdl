// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._

/**
 * A standalone design -- an exerciser or a test top that is not JopTop --
 * that elaborates its own top.
 *
 * `elaborate` is the design's one SpinalHDL generation call. Its build calls
 * it into the build tree, and TopPortSnapshotTest into its own directory, so
 * the test freezes the very top the build makes (status item 216, step 3,
 * which moves these tops' ports to requests).
 */
trait StandaloneDesign extends jop.config.BoardDesign {
  /** Generate the design's top into `targetDirectory`, as its build does. */
  def elaborate(targetDirectory: String): SpinalReport[Component]
}
