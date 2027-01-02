// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop

import spinal.core._
import spinal.core.internals._

import scala.collection.mutable

/**
 * The combinational fan-in of a signal in an elaborated design, for the
 * structural timing tests (status item 41).
 *
 * It follows BOTH what a signal is assigned and the when/switch conditions
 * the assignment sits under. A walk of values alone misses
 * `when(rsp.fire) { valid := True }` entirely -- SnoopRegisterTest's first
 * version passed with the snoop unregistered for exactly that reason.
 */
object FanIn {

  /** Every signal in the combinational fan-in of `root`, `root` included.
    * The walk stops AT (and includes) any signal `stop` accepts; registers
    * always stop it. */
  def signals(root: BaseType, stop: BaseType => Boolean = _ => false): Set[BaseType] =
    expressions(root, stop).collect { case bt: BaseType => bt }

  /** Every expression -- signals and operators -- in the combinational
    * fan-in of `root`, on the same walk as `signals`. */
  def expressions(root: BaseType, stop: BaseType => Boolean = _ => false): Set[Expression] = {
    val seen = mutable.HashSet[Any]()
    val out = mutable.HashSet[Expression]()
    def walk(e: Expression): Unit = if (seen.add(e)) e match {
      case bt: BaseType =>
        out += bt
        if (!bt.isReg && !stop(bt)) bt.foreachStatements { s =>
          s.foreachDrivingExpression(walk)
          var scope = s.parentScope
          while (scope != null && scope.parentStatement != null) {
            scope.parentStatement.foreachDrivingExpression(walk)
            scope = scope.parentStatement.parentScope
          }
        }
      case other =>
        out += other
        other.foreachDrivingExpression(walk)
    }
    walk(root)
    out.toSet
  }

  /** Every signal that decides, in a cycle, what register `reg` holds in the
    * next one: what it is assigned, and when. `signals` stops at a register. */
  def loading(reg: BaseType): Set[BaseType] = {
    assert(reg.isReg, s"$reg is not a register")
    val roots = mutable.HashSet[Expression]()
    reg.foreachStatements { s =>
      s.foreachDrivingExpression(roots += _)
      var scope = s.parentScope
      while (scope != null && scope.parentStatement != null) {
        scope.parentStatement.foreachDrivingExpression(roots += _)
        scope = scope.parentStatement.parentScope
      }
    }
    val seen = mutable.HashSet[BaseType]()
    def walk(e: Expression): Unit = e match {
      case bt: BaseType => seen ++= signals(bt)
      case other => other.foreachDrivingExpression(walk)
    }
    roots.foreach(walk)
    seen.toSet
  }

  /** Whether `c` is `root` or inside it. */
  def within(c: Component, root: Component): Boolean =
    c == root || (c.parent != null && within(c.parent, root))
}
