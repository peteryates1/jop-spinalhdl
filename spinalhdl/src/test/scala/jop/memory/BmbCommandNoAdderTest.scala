// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.internals._

import scala.collection.mutable

/**
 * NO ADDER BETWEEN A REGISTER AND THE BMB COMMAND ADDRESS -- status item 41.
 *
 * On SMP the four cores' command addresses meet in the BMB arbiter's output
 * mux, and from there go to the card table's snoop register and the L2's
 * request register. Quartus folded that mux into one core's
 * `acFillAddr + acFillCount` carry chain (a mux in front of an adder operand
 * is cheaper in LEs than one behind it), so EVERY core's address -- and the
 * arbiter's choice, which arrives last -- ran through a 30-bit carry chain:
 * 7.7 ns of the A-E115FB 4-core's worst path (-2.082 ns at 75 MHz), and in
 * every path family, whichever core it started from.
 *
 * So the address a controller puts on the bus is a choice among registers and
 * its own inputs (`io.aout`), never a sum. The array-cache fill keeps a running
 * element address instead of base + count, and the array-bounds read latches
 * `handle + MTAB_ALEN` a state earlier.
 */
class BmbCommandNoAdderTest extends AnyFunSuite {

  /** Every adder/subtractor in the combinational fan-in of `root`'s data,
    * stopping at registers and at the component's own inputs. Conditions
    * (which only select) are not followed: only what an assignment copies. */
  private def addersFeeding(dut: Component, root: BaseType): Seq[String] = {
    val seen = mutable.HashSet[Any]()
    val found = mutable.ArrayBuffer[String]()
    def walk(e: Expression): Unit = if (seen.add(e)) e match {
      case bt: BaseType =>
        val stop = bt.isReg || (bt.component == dut && bt.isInput)
        if (!stop) bt.foreachStatements(s => s.foreachDrivingExpression(walk))
      case op: Operator.BitVector.Add => found += s"Add(${op.left} , ${op.right})"; op.foreachDrivingExpression(walk)
      case op: Operator.BitVector.Sub => found += s"Sub(${op.left} , ${op.right})"; op.foreachDrivingExpression(walk)
      case other => other.foreachDrivingExpression(walk)
    }
    walk(root)
    found.toSeq
  }

  private def check(name: String, cfg: JopMemoryConfig): Unit = {
    var dut: BmbMemoryController = null
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("bmbnoadd").toString)
      .generateVerilog { dut = BmbMemoryController(cfg); dut }
    val addr = addersFeeding(dut, dut.io.bmb.cmd.fragment.address)
    assert(addr.isEmpty, s"$name: the BMB command address is computed through ${addr.size} adder(s): ${addr.mkString("; ")}")
    val data = addersFeeding(dut, dut.io.bmb.cmd.fragment.data)
    assert(data.isEmpty, s"$name: the BMB command data is computed through ${data.size} adder(s): ${data.mkString("; ")}")
  }

  test("the default controller (array cache, single-word fills) drives the BMB address from registers") {
    check("default", JopMemoryConfig())
  }

  test("the A-E115FB 4-core DDR2 core's controller drives the BMB address from registers") {
    // As built: builtCoreConfig widens the address to the 1 GB SODIMM.
    val cfg = jop.config.Presets("ae115fbDdr2SmpMshr", "cores=4")
    val sys = cfg.system
    check("ae115fbDdr2SmpMshr 4", cfg.builtCoreConfig(sys, sys.coreConfig).memConfig)
  }

  test("the control: the walk does find an adder that feeds the address") {
    // A minimal component with the shape the check refuses: a register plus a
    // register on an output. If the walk could not see through to it, the two
    // tests above would pass vacuously.
    var dut: BmbNoAdderControlShape = null
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("bmbnoadd").toString)
      .generateVerilog { dut = new BmbNoAdderControlShape; dut }
    assert(addersFeeding(dut, dut.o).size == 1)
  }
}

/** The control's shape: an output computed as a sum of two registers. */
class BmbNoAdderControlShape extends Component {
  val o = out(UInt(8 bits))
  val a = Reg(UInt(8 bits)) init (0)
  val b = Reg(UInt(2 bits)) init (0)
  a := a + 1
  b := b + 1
  o := (a + b.resize(8)) |<< 1
}
