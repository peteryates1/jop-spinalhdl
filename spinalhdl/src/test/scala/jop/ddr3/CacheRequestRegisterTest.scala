// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.ddr3

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/**
 * THE L2 CACHE REGISTERS A REQUEST BEFORE ITS COMMAND FIFO -- status item 200.
 *
 * Unregistered, a request ran from a core's memory controller through the BMB
 * arbiter and the bridge into the FIFO's write port in one cycle. That was the
 * A-E115FB 2-core's worst path at every failing fitter seed, and which seed
 * passed moved with unrelated edits. The fix is a register slice in front of
 * the FIFO, so the FIFO's write data must come from a flip-flop.
 */
class CacheRequestRegisterTest extends AnyFunSuite {

  private def verilog(cfg: CacheConfig): String = {
    val dir = Files.createTempDirectory("cachereq").toString
    SpinalConfig(targetDirectory = dir).generateVerilog(new LruCacheCore(cfg))
    new String(Files.readAllBytes(Paths.get(s"$dir/LruCacheCore.v")), "UTF-8")
  }

  /** The signal the FIFO's push address is driven from, and whether it is a reg. */
  private def pushSource(v: String): (String, Boolean) = {
    // The FIFO is a submodule: its push address is a port connection,
    // `.io_push_payload_addr (<signal>[n:0])`. Only cmdFifo carries an address.
    val src = """\.io_push_payload_addr\s*\(\s*(\w+)""".r
      .findFirstMatchIn(v).map(_.group(1))
      .getOrElse(fail("the generated cache connects no `.io_push_payload_addr (<signal>)`"))
    // Follow plain aliases (`assign a = b;`, as `stage()`'s payload is) to the
    // signal that really drives the port.
    def alias(n: String) = s"""assign\\s+$n\\s*=\\s*(\\w+)\\s*;""".r.findFirstMatchIn(v).map(_.group(1))
    var driver = src
    var hops = 0
    while (alias(driver).isDefined && hops < 4) { driver = alias(driver).get; hops += 1 }
    val isReg = s"""(?m)^\\s*reg\\s+(\\[[^\\]]*\\]\\s*)?$driver\\s*;""".r.findFirstIn(v).isDefined
    (driver, isReg)
  }

  test("the command FIFO's write data comes from a register, for the DDR2 and DDR3 geometries") {
    for (cfg <- Seq(CacheConfig(addrWidth = 28, dataWidth = 128, setCount = 512),
                    CacheConfig(addrWidth = 30, dataWidth = 256, setCount = 256, idWidth = 2, mshrCount = 4))) {
      val (src, isReg) = pushSource(verilog(cfg))
      assert(isReg, s"cmdFifo's push address is driven by `$src`, which is no register (dataWidth ${cfg.dataWidth})")
    }
  }

  test("the control: without the register the write data is the frontend's own input") {
    val (src, isReg) = pushSource(verilog(CacheConfig(registerRequest = false)))
    assert(!isReg && src.startsWith("io_frontend_req"),
      s"with registerRequest = false the push should be the input itself, got `$src` (reg=$isReg)")
  }
}
