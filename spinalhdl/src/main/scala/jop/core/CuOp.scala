// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.core

/**
 * THE COMPUTE-UNIT OPERATIONS -- the definition (status item 192).
 *
 * `sthw n` starts a compute-unit operation: bits [5:4] of its 6-bit operand
 * pick the unit (ComputeUnitTop), bits [3:0] the operation within it (each
 * unit's `io.op`). The units decode the names below, and asm/src/cu.inc
 * (`asmInclude`) gives the microcode `CU_<name>` for each whole operand, so
 * jvm.asm writes `sthw CU_LMUL` where it wrote `sthw 34` with the meaning in a
 * comment. ComputeUnitOpTest holds both sides to this.
 */
object CuOp {
  /** The unit, operand bits [5:4]. */
  val ICU = 0
  val FCU = 1
  val LCU = 2
  val DCU = 3

  object Icu {
    val IMUL      = 0
    val IDIV      = 1
    val IREM      = 2
    val IMUL_WIDE = 3  // the full 64-bit product, for lmul_sw
    val all = Seq("IMUL" -> IMUL, "IDIV" -> IDIV, "IREM" -> IREM, "IMUL_WIDE" -> IMUL_WIDE)
  }
  object Fcu {
    val FADD  = 0
    val FSUB  = 1
    val FMUL  = 2
    val FDIV  = 3
    val FCMPL = 4
    val FCMPG = 5
    val I2F   = 6
    val F2I   = 7
    val all = Seq("FADD" -> FADD, "FSUB" -> FSUB, "FMUL" -> FMUL, "FDIV" -> FDIV,
      "FCMPL" -> FCMPL, "FCMPG" -> FCMPG, "I2F" -> I2F, "F2I" -> F2I)
  }
  object Lcu {
    val LADD  = 0
    val LSUB  = 1
    val LMUL  = 2
    val LDIV  = 3
    val LREM  = 4
    val LCMP  = 5
    val LSHL  = 6
    val LSHR  = 7
    val LUSHR = 8
    val all = Seq("LADD" -> LADD, "LSUB" -> LSUB, "LMUL" -> LMUL, "LDIV" -> LDIV, "LREM" -> LREM,
      "LCMP" -> LCMP, "LSHL" -> LSHL, "LSHR" -> LSHR, "LUSHR" -> LUSHR)
  }
  object Dcu {
    val DADD  = 0
    val DSUB  = 1
    val DMUL  = 2
    val DDIV  = 3
    val DCMPL = 4
    val DCMPG = 5
    val F2D   = 6
    val D2F   = 7
    val I2D   = 8
    val D2I   = 9
    val L2D   = 10
    val D2L   = 11
    val all = Seq("DADD" -> DADD, "DSUB" -> DSUB, "DMUL" -> DMUL, "DDIV" -> DDIV,
      "DCMPL" -> DCMPL, "DCMPG" -> DCMPG, "F2D" -> F2D, "D2F" -> D2F, "I2D" -> I2D,
      "D2I" -> D2I, "L2D" -> L2D, "D2L" -> D2L)
  }

  /** Every operation as (name, unit, op). */
  def all: Seq[(String, Int, Int)] =
    Seq(ICU -> Icu.all, FCU -> Fcu.all, LCU -> Lcu.all, DCU -> Dcu.all).flatMap { case (u, ops) =>
      ops.map { case (n, o) => (n, u, o) } }

  /** The whole `sthw` operand. */
  def operand(unit: Int, op: Int): Int = (unit << 4) | op

  for ((u, ops) <- Seq(ICU -> Icu.all, FCU -> Fcu.all, LCU -> Lcu.all, DCU -> Dcu.all)) {
    require(ops.map(_._2).distinct.size == ops.size, s"two operations of unit $u share a number: $ops")
    require(ops.forall { case (_, o) => o >= 0 && o < 16 }, s"an operation of unit $u is outside 4 bits: $ops")
  }
  require(all.map(_._1).distinct.size == all.size, s"two operations share a name: $all")

  /** asm/src/cu.inc, exactly. */
  def asmInclude: String =
    """// SPDX-License-Identifier: GPL-3.0-or-later
      |// Copyright (C) 2026 Peter Yates
      |//
      |// The compute-unit operations for `sthw` -- a COPY of jop.core.CuOp, which
      |// is the definition (status item 192). ComputeUnitOpTest fails if this
      |// file differs from CuOp.asmInclude. Bits [5:4] are the unit (ICU 0,
      |// FCU 1, LCU 2, DCU 3), bits [3:0] the operation.
      |""".stripMargin +
    all.map { case (n, u, o) => s"#define CU_$n ${operand(u, o)}\n" }.mkString
}
