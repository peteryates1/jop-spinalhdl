// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw.binding

import java.nio.file.Files
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/**
 * `Request.make` makes a component's ports from requests, in request order,
 * named as requested (status item 216). An Analog request is a raw inout the
 * design drives itself, as the Atari 800's SDRAM data bus is -- no tri-state
 * and no InOutWrapper (step 5).
 *
 * PROVED RED 2026-12-25: with an Analog bus made as an output, the test failed.
 */
class RequestMakeTest extends AnyFunSuite {
  test("ports are made in request order, named as requested; an Analog bus is a raw inout") {
    class Top extends Component {
      val ports = Request.make(Seq(
        PortRequest.bool("CLK", "clk_in", PortDir.In),
        PortRequest.bool("TX", "uart_tx", PortDir.Out),
        PortRequest.bus("sdram_dq", PortDir.Analog, Seq("DQ0", "DQ1", "DQ2"))))
      ports("TX") := ports("CLK")
    }
    val dir = Files.createTempDirectory("request-make").toString
    val top = SpinalConfig(targetDirectory = dir).generateVerilog(new Top).toplevel
    val ios = top.getOrdredNodeIo.map(io => (io.getName(), io.isInput, io.isOutput, io.isInOut, io.getBitsWidth))
    assert(ios == Seq(("clk_in", true, false, false, 1), ("uart_tx", false, true, false, 1),
      ("sdram_dq", false, false, true, 3)), ios)
  }
}
