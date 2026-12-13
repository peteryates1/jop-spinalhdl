// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.internals._

/**
 * THE OBJECT CACHE COMPARES EACH HANDLE SOURCE ON ITS OWN -- status item 41.
 *
 * getfield looks the O$ up with io.aout (TOS) in IDLE, putfield with addrReg in
 * PF_WAIT. The controller used to feed ONE handle input, `aoutAddr` overridden
 * by `addrReg` in PF_WAIT, so a state-selected 30-bit mux sat in front of all
 * sixteen tag compares, and the hit then decides addrReg, handleIndex and the
 * state: the worst path of `ae115fbDdr2SmpMshr 4 4` at fitter seed 1 (-0.995
 * ns), PF_WAIT -> handle mux -> tag compare -> hit -> addrReg. Now the cache
 * compares both sources against every tag and the state picks among one-bit
 * answers last (item 163's per-source shape). The same function exactly.
 *
 * Structural: each of the cache's two handle inputs has a single, unconditional
 * driver in the controller -- no when, so no mux, in front of a compare.
 */
class ObjectCacheHandleTest extends AnyFunSuite {

  private def unconditional(bt: BaseType): Boolean = {
    var n = 0
    var rootOnly = true
    bt.foreachStatements { s =>
      n += 1
      if (s.parentScope != bt.rootScopeStatement) rootOnly = false
    }
    n == 1 && rootOnly
  }

  test("each O$ handle input is driven by one unconditional assignment") {
    var dut: BmbMemoryController = null
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("ochandle").toString)
      .generateVerilog { dut = BmbMemoryController(JopMemoryConfig()); dut }
    val oc = dut.objectCache.get
    assert(unconditional(oc.io.handle),
      "the O$ handle input is assigned under a condition (a state mux in front of the tag compare)")
    assert(unconditional(oc.io.handleAlt),
      "the O$ alternate handle input is assigned under a condition")
  }
}
