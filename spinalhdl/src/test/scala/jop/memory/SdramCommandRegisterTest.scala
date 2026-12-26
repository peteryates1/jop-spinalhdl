// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import hw.MemoryDevice
import hw.memory.{BmbSdramCtrl32, SdramDeviceInfo, W9825G6JH6}

/**
 * THE ALTERA SDR BRIDGE REGISTERS A BMB COMMAND BEFORE THE SDRAM CONTROLLER --
 * status item 73.
 *
 * Unregistered, a command ran from a master (BmbMemoryController's
 * `addrReg`/`bcFillCount`, or VgaBmbDma's clock-crossing FIFO) through the BMB
 * arbiter, BmbSdramCtrl32's 32-to-16 split (the `address + 1` adder for the
 * high half) and AlteraSdramAdapter into the Altera controller's input FIFO
 * (`efifo_module|entry_1`) in ONE cycle: `ep4cgx150DbVgaDma` missed setup by
 * 1.011 ns on exactly that path.
 *
 * The property checked is structural, not a timing number: in the generated
 * Verilog, NOTHING the adapter's command port sees may depend combinationally
 * on the bridge's BMB command input. The walk goes backwards from every
 * `.io_bus_cmd_*` connection of the AlteraSdramAdapter instance through
 * continuous assigns and `always @(*)` blocks, and stops at flip-flops (the
 * targets of `<=` in a clocked block). Reaching an `io_bmb_cmd_*` input means a
 * combinational path from the arbiter into the controller.
 */
class SdramCommandRegisterTest extends AnyFunSuite {

  private val md = MemoryDevice.W9825G6JH6

  private def verilog(make: => Component, top: String): String = {
    val dir = Files.createTempDirectory("sdramcmd").toString
    SpinalConfig(targetDirectory = dir).generateVerilog(make)
    new String(Files.readAllBytes(Paths.get(s"$dir/$top.v")), "UTF-8")
  }

  private def bridge(registerCmd: Option[Boolean]) = BmbSdramCtrl32(
    bmbParameter  = JopMemoryConfig().bmbParameter,
    layout        = SdramDeviceInfo.layoutFor(md),
    timing        = SdramDeviceInfo.timingFor(md),
    CAS           = md.casLatency,
    useAlteraCtrl = true,
    clockFreqHz   = 80000000L,
    registerCmd   = registerCmd)

  /** The text of `module <name> ... endmodule`. */
  private def module(v: String, name: String): String = {
    val start = s"""(?m)^module\\s+$name\\b""".r.findFirstMatchIn(v)
      .getOrElse(fail(s"no `module $name` in the generated Verilog")).start
    v.substring(start, v.indexOf("endmodule", start))
  }

  private val Ident = """\b[A-Za-z_][A-Za-z0-9_$]*\b""".r
  private def idents(s: String): Set[String] = Ident.findAllIn(s).toSet

  /**
   * Every signal in the combinational cone of the adapter instance's command
   * inputs, inside the bridge module. Conservative: every identifier read
   * anywhere in an `always @(*)` block is taken to drive every signal that
   * block assigns.
   */
  private def adapterCmdCone(v: String): (Set[String], Set[String]) = {
    val m = module(v, "BmbSdramCtrl32")
    // The bridge's INPUT ports -- the m2sPipe's own registers are named
    // io_bmb_cmd_rData_* / io_bmb_cmd_rValid, so a name prefix is not enough.
    val inputs = """\binput\s+(?:wire\s+)?(?:\[[^\]]*\]\s*)?(\w+)""".r.findAllMatchIn(m).map(_.group(1)).toSet

    val inst = """(?s)AlteraSdramAdapter\s+\w+\s*\((.*?)\);""".r.findFirstMatchIn(m)
      .getOrElse(fail("BmbSdramCtrl32 instantiates no AlteraSdramAdapter"))
      .group(1)
    val roots = """\.(io_bus_cmd_\w+)\s*\(([^()]*)\)""".r.findAllMatchIn(inst)
      .filterNot(_.group(1) == "io_bus_cmd_ready")      // the adapter's OUTPUT
      .flatMap(p => idents(p.group(2))).toSet
    assert(roots.nonEmpty, "found no io_bus_cmd_* inputs on the adapter instance")

    val drivers = scala.collection.mutable.Map[String, Set[String]]().withDefaultValue(Set())
    for (a <- """(?s)assign\s+(\w+)(?:\s*\[[^\]]*\])?\s*=(.*?);""".r.findAllMatchIn(m))
      drivers(a.group(1)) ++= idents(a.group(2))
    // Each `always @(*) begin ... end` block, up to the next always/assign/instance.
    for (b <- """(?s)always\s*@\(\*\)(.*?)(?=\n\s*(?:always|assign|initial)\b|\z)""".r.findAllMatchIn(m)) {
      val body = b.group(1)
      val lhs  = """(\w+)(?:\s*\[[^\]]*\])?\s*=(?!=)""".r.findAllMatchIn(body).map(_.group(1)).toSet
      val read = idents(body)
      lhs.foreach(l => drivers(l) ++= read)
    }

    val seen = scala.collection.mutable.Set[String]()
    var todo = roots.toList
    while (todo.nonEmpty) {
      val s = todo.head; todo = todo.tail
      if (seen.add(s)) todo = drivers(s).toList ++ todo
    }
    (seen.toSet, inputs)
  }

  /** The bridge's BMB command inputs the cone reaches. */
  private def bmbCmdInputs(coneAndInputs: (Set[String], Set[String])): Set[String] = {
    val (cone, inputs) = coneAndInputs
    assert(inputs.contains("io_bmb_cmd_payload_fragment_address"),
      s"the port scan found no io_bmb_cmd_payload_fragment_address input among ${inputs.size} inputs")
    cone.intersect(inputs).filter(_.startsWith("io_bmb_cmd_"))
  }

  test("an Altera bridge registers the BMB command: no combinational path from io_bmb_cmd into the adapter") {
    val cone = adapterCmdCone(verilog(bridge(None), "BmbSdramCtrl32"))
    val leaks = bmbCmdInputs(cone)
    assert(leaks.isEmpty,
      s"the adapter's command inputs depend combinationally on ${leaks.toSeq.sorted.mkString(", ")} " +
      "-- the arbiter, the bridge and the Altera input FIFO are one cycle again (item 73)")
  }

  test("the control: with registerCmd = false the BMB command reaches the adapter in the same cycle") {
    val cone = adapterCmdCone(verilog(bridge(Some(false)), "BmbSdramCtrl32"))
    assert(bmbCmdInputs(cone).contains("io_bmb_cmd_payload_fragment_address"),
      s"the walk should reach io_bmb_cmd_payload_fragment_address without the register; it reached " +
      bmbCmdInputs(cone).toSeq.sorted.mkString(", "))
  }
}
