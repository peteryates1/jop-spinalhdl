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
 * NO COUNTER COMPARE IN FRONT OF THE BMB COMMAND VALID -- status item 41.
 *
 * On SMP a core's command valid feeds the BMB arbiter's round-robin choice,
 * which selects every core's address and decides every core's ready: it is
 * the head of every failing path family on the A-E115FB 4-core. The latest
 * starters were the zero-fill loop's `zeroCur === zeroEnd` and the method
 * fill's `bcFillCount + 1 >= bcFillLen`, each two or three LUT levels and a
 * carry chain ahead of the arbiter. Both are now registers kept equal to what
 * they replace (`zeroAtEnd`, `bcFillMore`), updated where their operands are.
 *
 * So, in the combinational fan-in of io.bmb.cmd.valid -- through assignment
 * sources AND the when/switch conditions that guard them -- there is no adder,
 * no magnitude compare, and no equality between two non-constant operands
 * wider than 8 bits. Decodes of one value against constants (the I/O window,
 * the null `arraylength`'s `== 1`) are allowed: they are one value's own
 * logic, not a counter racing a limit.
 */
class BmbCommandValidTest extends AnyFunSuite {

  private def isConst(e: Expression): Boolean = e match {
    case _: Literal => true
    case bt: BaseType => false
    case other =>
      var all = true
      var any = false
      other.foreachDrivingExpression { d => any = true; if (!isConst(d)) all = false }
      any && all
  }

  /** Offending operators in the fan-in of `root`, data and conditions. */
  private def offenders(dut: Component, root: BaseType): Seq[String] = {
    val seen = mutable.HashSet[Any]()
    val found = mutable.ArrayBuffer[String]()
    def scopes(s: Statement): Unit = {
      var scope = s.parentScope
      while (scope != null && scope.parentStatement != null) {
        scope.parentStatement match {
          case w: WhenStatement   => walk(w.cond)
          case sw: SwitchStatement => walk(sw.value)
          case _ =>
        }
        scope = scope.parentStatement.parentScope
      }
    }
    def walk(e: Expression): Unit = if (seen.add(e)) {
      e match {
        case bt: BaseType =>
          val stop = bt.isReg || (bt.component == dut && bt.isInput)
          if (!stop) bt.foreachStatements { s => s.foreachDrivingExpression(walk); scopes(s) }
          return
        case op: Operator.BitVector.Add => found += s"Add(${op.left}, ${op.right})"
        case op: Operator.BitVector.Sub => found += s"Sub(${op.left}, ${op.right})"
        case op: Operator.UInt.Smaller => found += s"<(${op.left}, ${op.right})"
        case op: Operator.UInt.SmallerOrEqual => found += s"<=(${op.left}, ${op.right})"
        case op: Operator.SInt.Smaller => found += s"<(${op.left}, ${op.right})"
        case op: Operator.SInt.SmallerOrEqual => found += s"<=(${op.left}, ${op.right})"
        case op: Operator.BitVector.Equal
          if !isConst(op.left) && !isConst(op.right) &&
             op.left.asInstanceOf[WidthProvider].getWidth > 8 =>
          found += s"==(${op.left}, ${op.right})"
        case op: Operator.BitVector.NotEqual
          if !isConst(op.left) && !isConst(op.right) &&
             op.left.asInstanceOf[WidthProvider].getWidth > 8 =>
          found += s"!=(${op.left}, ${op.right})"
        case _ =>
      }
      e.foreachDrivingExpression(walk)
    }
    walk(root)
    found.distinct.toSeq
  }

  private def check(name: String, cfg: JopMemoryConfig): Unit = {
    var dut: BmbMemoryController = null
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("bmbvalid").toString)
      .generateVerilog { dut = BmbMemoryController(cfg); dut }
    val bad = offenders(dut, dut.io.bmb.cmd.valid)
    assert(bad.isEmpty, s"$name: io.bmb.cmd.valid is decided through ${bad.size} compare(s)/adder(s): ${bad.mkString("; ")}")
  }

  test("the default controller decides its command valid without a counter compare") {
    check("default", JopMemoryConfig())
  }

  test("the A-E115FB 4-core DDR2 core's controller decides its command valid without a counter compare") {
    val cfg = jop.config.Presets("ae115fbDdr2SmpMshr", "cores=4")
    val sys = cfg.system
    check("ae115fbDdr2SmpMshr 4", cfg.builtCoreConfig(sys, sys.coreConfig).memConfig)
  }

  test("the control: the walk follows a when-condition into a compare") {
    var dut: BmbValidControlShape = null
    SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("bmbvalid").toString)
      .generateVerilog { dut = new BmbValidControlShape; dut }
    assert(offenders(dut, dut.v).size == 1)
  }
}

/** The control's shape: a valid raised under a counter-against-limit compare. */
class BmbValidControlShape extends Component {
  val v = out Bool()
  val cnt = Reg(UInt(16 bits)) init (0)
  val lim = Reg(UInt(16 bits)) init (0)
  cnt := cnt + 1
  lim := lim + 3
  v := False
  when(cnt === lim) { v := True }
}
