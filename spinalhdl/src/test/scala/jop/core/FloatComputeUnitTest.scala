// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.core

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

class FloatComputeUnitTest extends AnyFunSuite {

  // ========================================================================
  // Helpers
  // ========================================================================
  def floatBits(f: Float): Long = java.lang.Float.floatToRawIntBits(f).toLong & 0xFFFFFFFFL
  def bitsFloat(b: Long): Float = java.lang.Float.intBitsToFloat((b & 0xFFFFFFFFL).toInt)
  def int32Bits(i: Int): Long   = i.toLong & 0xFFFFFFFFL

  val CANONICAL_NAN = 0x7FC00000L
  val POS_INF       = 0x7F800000L
  val NEG_INF       = 0xFF800000L

  // 4-bit op codes
  val FADD  = 0
  val FSUB  = 1
  val FMUL  = 2
  val FDIV  = 3
  val FCMPL = 4
  val FCMPG = 5
  val I2F   = 6
  val F2I   = 7

  val fullConfig = FloatComputeUnitConfig(
    withAdd = true, withMul = true, withDiv = true,
    withI2F = true, withF2I = true, withFcmp = true
  )

  val simConfig = jop.utils.JopSimDefaults.config

  def compileFull() = simConfig.compile(FloatComputeUnit(fullConfig))

  /** Run one FPU operation, return lower-32-bit result. */
  def runOp(dut: FloatComputeUnit, opa: Long, opb: Long, op: Int)
           (implicit cd: ClockDomain): Long = {
    dut.io.operands(0) #= (opa & 0xFFFFFFFFL)
    dut.io.operands(1) #= (opb & 0xFFFFFFFFL)
    dut.io.op          #= op
    dut.io.start       #= true
    cd.waitSampling()
    dut.io.start       #= false
    cd.waitSampling()

    var cycles = 0
    while (dut.io.busy.toBoolean && cycles < 100) {
      cd.waitSampling()
      cycles += 1
    }
    assert(cycles < 100, s"FPU timed out after 100 cycles (op=$op)")
    dut.io.resultLo.toBigInt.toLong
  }

  /** Run float op. For pipeline-order consistency:
    * operands(0)=TOS in pipeline, operands(1)=NOS in pipeline.
    * Non-commutative ops (fsub/fdiv/fcmp) swap internally so
    * opaReg=value1(NOS), opbReg=value2(TOS). */
  def runFloat(dut: FloatComputeUnit, a: Float, b: Float, op: Int)
              (implicit cd: ClockDomain): Long =
    runOp(dut, floatBits(a), floatBits(b), op)

  def initIo(dut: FloatComputeUnit): Unit = {
    dut.io.operands(0) #= 0
    dut.io.operands(1) #= 0
    dut.io.op          #= 0
    dut.io.start       #= false
  }

  def assertFloat(actual: Long, expected: Float, msg: String): Unit = {
    val expBits = floatBits(expected)
    assert(actual == expBits,
      f"$msg: expected ${expected}%.7g (0x${expBits}%08X), got ${bitsFloat(actual)}%.7g (0x${actual}%08X)")
  }

  def assertBits(actual: Long, expected: Long, msg: String): Unit = {
    assert(actual == expected,
      f"$msg: expected 0x${expected}%08X, got 0x${actual}%08X")
  }

  def assertNaN(actual: Long, msg: String): Unit = {
    val exp = (actual >> 23) & 0xFF
    val frac = actual & 0x7FFFFF
    assert(exp == 0xFF && frac != 0, f"$msg: expected NaN, got 0x${actual}%08X")
  }

  // ========================================================================
  // ADD tests
  // ========================================================================
  test("add_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertFloat(runFloat(dut, 1.5f, 2.5f, FADD), 4.0f, "1.5 + 2.5")
      assertFloat(runFloat(dut, 100.0f, 0.5f, FADD), 100.5f, "100.0 + 0.5")
      assertFloat(runFloat(dut, -1.5f, -2.5f, FADD), -4.0f, "-1.5 + -2.5")
    }
  }

  test("add_cancellation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      val r = runFloat(dut, 1.0f, -1.0f, FADD)
      assertBits(r, 0x00000000L, "1.0 + (-1.0) = +0")
    }
  }

  test("add_inf_handling") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.PositiveInfinity, 1.0f, FADD), POS_INF, "Inf + 1 = Inf")
      assertBits(runFloat(dut, Float.NegativeInfinity, 1.0f, FADD), NEG_INF, "-Inf + 1 = -Inf")
      assertNaN(runFloat(dut, Float.PositiveInfinity, Float.NegativeInfinity, FADD), "Inf + (-Inf) = NaN")
    }
  }

  test("add_nan_propagation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertNaN(runFloat(dut, Float.NaN, 1.0f, FADD), "NaN + 1 = NaN")
      assertNaN(runFloat(dut, 1.0f, Float.NaN, FADD), "1 + NaN = NaN")
    }
  }

  test("add_zero_handling") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertFloat(runFloat(dut, 0.0f, 5.0f, FADD), 5.0f, "0 + 5 = 5")
      assertFloat(runFloat(dut, 5.0f, 0.0f, FADD), 5.0f, "5 + 0 = 5")
    }
  }

  // ========================================================================
  // SUB tests
  // ========================================================================
  test("sub_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Pipeline order: operands(0)=TOS=value2, operands(1)=NOS=value1. CU computes value1-value2.
      assertFloat(runFloat(dut, 3.0f, 5.0f, FSUB), 2.0f, "5.0 - 3.0")
      assertFloat(runFloat(dut, 5.0f, 3.0f, FSUB), -2.0f, "3.0 - 5.0")
    }
  }

  test("sub_cancellation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      val r = runFloat(dut, 1.0f, 1.0f, FSUB)
      assertBits(r, 0x00000000L, "1.0 - 1.0 = +0")
    }
  }

  // ========================================================================
  // MUL tests
  // ========================================================================
  test("mul_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertFloat(runFloat(dut, 3.0f, 4.0f, FMUL), 12.0f, "3.0 * 4.0")
      assertFloat(runFloat(dut, -2.0f, 3.0f, FMUL), -6.0f, "-2.0 * 3.0")
      assertFloat(runFloat(dut, 0.5f, 0.5f, FMUL), 0.25f, "0.5 * 0.5")
    }
  }

  test("mul_special_values") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertNaN(runFloat(dut, Float.PositiveInfinity, 0.0f, FMUL), "Inf * 0 = NaN")
      assertBits(runFloat(dut, Float.PositiveInfinity, 2.0f, FMUL), POS_INF, "Inf * 2 = Inf")
      assertBits(runFloat(dut, 0.0f, 0.0f, FMUL), 0x00000000L, "0 * 0 = +0")
      assertNaN(runFloat(dut, Float.NaN, 1.0f, FMUL), "NaN * 1 = NaN")
    }
  }

  test("mul_sign") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertFloat(runFloat(dut, -3.0f, -4.0f, FMUL), 12.0f, "(-3) * (-4) = +12")
      val r = runFloat(dut, -0.0f, 1.0f, FMUL)
      assert((r >> 31) == 1, s"(-0) * 1 should be negative zero, got 0x${r.toHexString}")
    }
  }

  // ========================================================================
  // DIV tests
  // ========================================================================
  test("div_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Pipeline order: operands(0)=TOS=value2, operands(1)=NOS=value1. CU computes value1/value2.
      assertFloat(runFloat(dut, 2.0f, 7.0f, FDIV), 3.5f, "7.0 / 2.0")
      assertFloat(runFloat(dut, 4.0f, 12.0f, FDIV), 3.0f, "12.0 / 4.0")
    }
  }

  /**
   * Quotients that do NOT terminate in binary, i.e. dividend < divisor.
   *
   * The existing div cases all divide exactly, so a divider that loses the last
   * quotient bit still passes them. That bit loss put resMant's leading 1 one
   * position low and ROUND read a zero as the hidden bit — see the DCU, where
   * the same defect made Math.sqrt(9.0) return 3.345.
   */
  test("div_inexact") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(20000); initIo(dut); cd.waitSampling(5)

      assertFloat(runFloat(dut, 3.0f, 1.0f, FDIV), 1.0f / 3.0f, "1.0 / 3.0")
      assertFloat(runFloat(dut, 3.0f, 10.0f, FDIV), 10.0f / 3.0f, "10.0 / 3.0")
      assertFloat(runFloat(dut, 5.0f, 9.0f, FDIV), 9.0f / 5.0f, "9.0 / 5.0")
      assertFloat(runFloat(dut, 7.0f, 2.0f, FDIV), 2.0f / 7.0f, "2.0 / 7.0")
    }
  }

  test("div_special_values") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Pipeline order: operands(0)=TOS=value2(divisor), operands(1)=NOS=value1(dividend)
      assertBits(runFloat(dut, 0.0f, 1.0f, FDIV), POS_INF, "1 / 0 = +Inf")
      assertBits(runFloat(dut, 0.0f, -1.0f, FDIV), NEG_INF, "-1 / 0 = -Inf")
      assertNaN(runFloat(dut, 0.0f, 0.0f, FDIV), "0 / 0 = NaN")
      assertNaN(runFloat(dut, Float.PositiveInfinity, Float.PositiveInfinity, FDIV), "Inf / Inf = NaN")
      assertBits(runFloat(dut, Float.PositiveInfinity, 1.0f, FDIV), 0x00000000L, "1 / Inf = +0")
    }
  }

  // ========================================================================
  // I2F tests
  // ========================================================================
  test("i2f_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertFloat(runOp(dut, int32Bits(1), 0, I2F), 1.0f, "i2f(1)")
      assertFloat(runOp(dut, int32Bits(0), 0, I2F), 0.0f, "i2f(0)")
      assertFloat(runOp(dut, int32Bits(-1), 0, I2F), -1.0f, "i2f(-1)")
      assertFloat(runOp(dut, int32Bits(42), 0, I2F), 42.0f, "i2f(42)")
      assertFloat(runOp(dut, int32Bits(256), 0, I2F), 256.0f, "i2f(256)")
    }
  }

  test("i2f_large") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // INT_MAX: 2147483647 -> rounds to 2.14748365E9 in float
      val r = runOp(dut, int32Bits(0x7FFFFFFF), 0, I2F)
      assertFloat(r, 2147483647.toFloat, "i2f(INT_MAX)")
    }
  }

  // ========================================================================
  // F2I tests
  // ========================================================================
  test("f2i_truncate") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, 3.7f, 0, F2I), int32Bits(3), "f2i(3.7)")
      assertBits(runFloat(dut, -2.3f, 0, F2I), int32Bits(-2), "f2i(-2.3)")
      assertBits(runFloat(dut, 0.5f, 0, F2I), int32Bits(0), "f2i(0.5)")
      assertBits(runFloat(dut, -0.9f, 0, F2I), int32Bits(0), "f2i(-0.9)")
      assertBits(runFloat(dut, 100.0f, 0, F2I), int32Bits(100), "f2i(100.0)")
    }
  }

  test("f2i_special") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.NaN, 0, F2I), 0, "f2i(NaN) = 0")
      assertBits(runFloat(dut, Float.PositiveInfinity, 0, F2I), int32Bits(0x7FFFFFFF), "f2i(+Inf) = INT_MAX")
      assertBits(runFloat(dut, Float.NegativeInfinity, 0, F2I), int32Bits(0x80000000.toInt), "f2i(-Inf) = INT_MIN")
      assertBits(runFloat(dut, 0.0f, 0, F2I), 0, "f2i(0.0) = 0")
    }
  }

  // ========================================================================
  // FCMPL / FCMPG tests
  // ========================================================================
  test("fcmpl_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Pipeline order: operands(0)=TOS=value2, operands(1)=NOS=value1. CU compares value1 vs value2.
      assertBits(runFloat(dut, 2.0f, 1.0f, FCMPL), int32Bits(-1), "fcmpl: 1 < 2 -> -1")
      assertBits(runFloat(dut, 1.0f, 2.0f, FCMPL), int32Bits(1), "fcmpl: 2 > 1 -> +1")
      assertBits(runFloat(dut, 1.0f, 1.0f, FCMPL), int32Bits(0), "fcmpl: 1 == 1 -> 0")
      assertBits(runFloat(dut, 1.0f, -1.0f, FCMPL), int32Bits(-1), "fcmpl: -1 < 1 -> -1")
      assertBits(runFloat(dut, -1.0f, -2.0f, FCMPL), int32Bits(-1), "fcmpl: -2 < -1 -> -1")
    }
  }

  test("fcmpl_nan") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.NaN, 1.0f, FCMPL), int32Bits(-1), "fcmpl: NaN,1 -> -1")
      assertBits(runFloat(dut, 1.0f, Float.NaN, FCMPL), int32Bits(-1), "fcmpl: 1,NaN -> -1")
    }
  }

  test("fcmpg_nan") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.NaN, 1.0f, FCMPG), int32Bits(1), "fcmpg: NaN,1 -> +1")
      assertBits(runFloat(dut, 1.0f, Float.NaN, FCMPG), int32Bits(1), "fcmpg: 1,NaN -> +1")
    }
  }

  test("fcmp_zeros") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, 0.0f, -0.0f, FCMPL), int32Bits(0), "fcmpl: +0 == -0")
      assertBits(runFloat(dut, -0.0f, 0.0f, FCMPG), int32Bits(0), "fcmpg: -0 == +0")
    }
  }

  /**
   * Exactly ONE operand zero, against a magnitude below 1.0.
   *
   * This is the case the suite missed, and it was wrong in hardware for months.
   * `unpackFloat` flushes zero to `exp := 0`, which is the UNBIASED exponent of
   * 1.0f, so the exponent compare treated 0.0 as if it were ~1.0 and called
   * every magnitude < 1.0 "less than zero". `0.75f <= 0` came out TRUE, which
   * made HashMap's constructor throw on its default load factor and took
   * CollectionTest down on any FCU build (current-status item 28).
   *
   * It stayed hidden because every other fcmp case here uses 1.0/2.0 — at
   * exponent >= 0 the comparison happens to come out right — and `fcmp_zeros`
   * only ever tested zero against zero.
   *
   * runFloat(dut, x, y, op) puts y in value1 and x in value2, so the assertion
   * text below reads value1 <op> value2.
   */
  test("fcmp_one_operand_zero") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // The exact expression that failed: HashMap's `loadFactor <= 0`.
      assertBits(runFloat(dut, 0.0f, 0.75f, FCMPG), int32Bits(1),  "fcmpg: 0.75 > 0 -> +1")
      assertBits(runFloat(dut, 0.0f, 0.75f, FCMPL), int32Bits(1),  "fcmpl: 0.75 > 0 -> +1")
      assertBits(runFloat(dut, 0.75f, 0.0f, FCMPG), int32Bits(-1), "fcmpg: 0 < 0.75 -> -1")

      // Other sub-1.0 magnitudes, both signs.
      assertBits(runFloat(dut, 0.0f, 0.5f, FCMPL),   int32Bits(1),  "fcmpl: 0.5 > 0 -> +1")
      assertBits(runFloat(dut, 0.0f, -0.75f, FCMPL), int32Bits(-1), "fcmpl: -0.75 < 0 -> -1")
      assertBits(runFloat(dut, -0.75f, 0.0f, FCMPL), int32Bits(1),  "fcmpl: 0 > -0.75 -> +1")

      // Against negative zero, which must behave as zero.
      assertBits(runFloat(dut, -0.0f, 0.75f, FCMPG), int32Bits(1),  "fcmpg: 0.75 > -0.0 -> +1")

      // Magnitudes >= 1.0 against zero: these already worked, keep them honest.
      assertBits(runFloat(dut, 0.0f, 1.0f, FCMPL), int32Bits(1),  "fcmpl: 1.0 > 0 -> +1")
      assertBits(runFloat(dut, 0.0f, 2.0f, FCMPL), int32Bits(1),  "fcmpl: 2.0 > 0 -> +1")
      assertBits(runFloat(dut, 1.0f, 0.0f, FCMPL), int32Bits(-1), "fcmpl: 0 < 1.0 -> -1")
    }
  }

  // ========================================================================
  // Overflow / underflow
  // ========================================================================
  test("add_overflow_to_inf") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.MaxValue, Float.MaxValue, FADD), POS_INF, "MaxValue + MaxValue = Inf")
    }
  }

  test("mul_overflow_to_inf") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits(runFloat(dut, Float.MaxValue, 2.0f, FMUL), POS_INF, "MaxValue * 2 = Inf")
    }
  }

  test("mul_underflow_to_zero") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Below the smallest normal (~1.18e-38) Java underflows GRADUALLY: 1e-40
      // is a subnormal, not 0 (this asserted 0, flush-to-zero, until item 190).
      assertFloat(runFloat(dut, 1e-20f, 1e-20f, FMUL), 1e-20f * 1e-20f, "1e-20 * 1e-20 -> subnormal")
      // Below the smallest subnormal (~1.4e-45) it is 0.
      assertFloat(runFloat(dut, 1e-30f, 1e-30f, FMUL), 0.0f, "1e-30 * 1e-30 -> 0")
    }
  }

  // ========================================================================
  // Config test: disabled ops don't block FSM
  // ========================================================================
  // ========================================================================
  // Status item 184 -- found by boundary review B14, red before the fix
  // ========================================================================
  test("f2i_exponents_24_to_30") {
    // f2i shifted RIGHT by (23 - exp) mod 32 for exp 24..30, where it must
    // shift left: (int)16777216f was 0.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val cases = Seq(16777216f, -16777216f, 33554432f, 1.23456792e8f, -8.5e8f,
        1.07374182e9f, 2.14748352e9f, -2.14748365e9f, 1.6777218e7f, 6.7108864e7f)
      for (f <- cases)
        assertBits(runFloat(dut, f, 0, F2I), int32Bits(f.toInt), s"f2i($f)")
      // Saturation either side of the range.
      assertBits(runFloat(dut, 2.14748365e9f, 0, F2I), int32Bits(Int.MaxValue), "f2i(2^31)")
      assertBits(runFloat(dut, -2.14748365e9f, 0, F2I), int32Bits(Int.MinValue), "f2i(-2^31)")
      assertBits(runFloat(dut, 1e20f, 0, F2I), int32Bits(Int.MaxValue), "f2i(1e20)")
    }
  }

  test("add_mixed_sign_rounding") {
    // The sticky bit was ORed in after the subtraction, and the left
    // normalisation then rounded 1 ulp high: 1.0f - 0x1.8p-25f gave 1.0f.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val small = java.lang.Float.intBitsToFloat(0x33400000) // 0x1.8p-25f
      // runFloat(dut, a, b, FSUB) computes b - a.
      assertFloat(runFloat(dut, small, 1.0f, FSUB), 1.0f - small, "1.0f - 0x1.8p-25f")
      assertFloat(runFloat(dut, -small, 1.0f, FADD), 1.0f + -small, "1.0f + -0x1.8p-25f")
      assertFloat(runFloat(dut, 1.0f, small, FSUB), small - 1.0f, "0x1.8p-25f - 1.0f")
    }
  }

  test("random_differential_against_jvm") {
    // Every arithmetic and conversion op against the JVM, bit-exact, on
    // normal operands with normal results -- subnormals are item 190.
    // Operand pairs are drawn near each other's exponent half the time, so
    // add/sub cancel and round.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000000); initIo(dut); cd.waitSampling(5)
      val rnd = new scala.util.Random(184)
      def normal(b: Int): Boolean = { val e = (b >>> 23) & 0xFF; e != 0 && e != 0xFF }
      def randNormal(): Int = {
        var b = 0
        do b = rnd.nextInt() while (!normal(b)); b
      }
      def near(a: Int): Int = {
        val e = ((a >>> 23) & 0xFF) + rnd.nextInt(51) - 25
        if (e < 1 || e > 254) randNormal()
        else (rnd.nextInt() & 0x807FFFFF) | (e << 23)
      }
      def jf(b: Int) = java.lang.Float.intBitsToFloat(b)
      def jb(f: Float) = java.lang.Float.floatToRawIntBits(f)
      val wrong = scala.collection.mutable.LinkedHashMap[String, Int]().withDefaultValue(0)
      val first = scala.collection.mutable.ArrayBuffer[String]()
      def check(name: String, got: Long, want: Int, what: String): Unit = {
        val w = want.toLong & 0xFFFFFFFFL
        val ok = if (name == "f2i" || normal(want)) got == w else
          (java.lang.Float.isNaN(jf(want)) && java.lang.Float.isNaN(jf(got.toInt))) || got == w
        if (!ok) {
          wrong(name) += 1
          if (first.size < 12) first += f"$name $what: want 0x$w%08X got 0x$got%08X"
        }
      }
      var n = 0
      for (_ <- 0 until 6000) {
        val a = randNormal()
        // A third: the same exponent and only low bits changed, so fadd or
        // fsub cancels massively (ADD_NORM's long left shifts, which a
        // signed shift count got wrong until 2026-12-06).
        val b = rnd.nextInt(3) match {
          case 0 => a ^ (rnd.nextInt() & ((1 << (1 + rnd.nextInt(23))) - 1))
          case 1 => near(a)
          case _ => randNormal()
        }
        // runFloat(dut, x, y, op) computes y op x.
        val sum = jb(jf(a) + jf(b)); val dif = jb(jf(a) - jf(b))
        val prd = jb(jf(a) * jf(b)); val quo = jb(jf(a) / jf(b))
        if (normal(sum) || sum == 0 || (sum & 0x7FFFFFFF) == 0x7F800000)
          check("fadd", runOp(dut, b, a, FADD), sum, f"0x$a%08X + 0x$b%08X")
        if (normal(dif) || dif == 0 || (dif & 0x7FFFFFFF) == 0x7F800000)
          check("fsub", runOp(dut, b, a, FSUB), dif, f"0x$a%08X - 0x$b%08X")
        if (normal(prd) || (prd & 0x7FFFFFFF) == 0x7F800000)
          check("fmul", runOp(dut, b, a, FMUL), prd, f"0x$a%08X * 0x$b%08X")
        if (normal(quo) || (quo & 0x7FFFFFFF) == 0x7F800000)
          check("fdiv", runOp(dut, b, a, FDIV), quo, f"0x$a%08X / 0x$b%08X")
        check("f2i", runOp(dut, a, 0, F2I), jf(a).toInt, f"0x$a%08X")
        val i = rnd.nextInt() >> rnd.nextInt(32)
        check("i2f", runOp(dut, i, 0, I2F), jb(i.toFloat), s"$i")
        n += 1
      }
      println(s"[184] float differential: $n operand pairs, wrong: " +
        (if (wrong.isEmpty) "none" else wrong.mkString(", ")))
      first.foreach(s => println(s"  $s"))
      assert(wrong.isEmpty, s"hardware float differs from the JVM: ${wrong.mkString(", ")}; first: ${first.headOption.getOrElse("")}")
    }
  }

  // ========================================================================
  // Status item 190 -- gradual underflow, red before the fix
  // ========================================================================
  test("sub_massive_cancellation") {
    // Found 2026-12-06 by item 190's large differential: ADD_NORM took the
    // left-shift count (5 bits, up to 25) as SIGNED before widening it, so a
    // shift of 16 or more moved the exponent the wrong way. Equal exponents
    // and mantissas agreeing in their top 16+ bits are rare in random pairs.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val a = java.lang.Float.intBitsToFloat(0x3F800001) // 1 + 2^-23
      // runFloat(dut, x, y, FSUB) computes y - x.
      assertFloat(runFloat(dut, 1.0f, a, FSUB), a - 1.0f, "(1 + 2^-23) - 1")
      val b = java.lang.Float.intBitsToFloat(0x3F810000) // 1 + 2^-7
      val c = java.lang.Float.intBitsToFloat(0x3F810001)
      assertFloat(runFloat(dut, b, c, FSUB), c - b, "shift 16")
      assertFloat(runFloat(dut, -b, c, FADD), c + -b, "shift 16, fadd")
      val s1 = java.lang.Float.intBitsToFloat(0x0057C000)
      val s2 = java.lang.Float.intBitsToFloat(0x0057C062)
      assertFloat(runFloat(dut, s2, s1, FSUB), s1 - s2, "subnormal - nearby subnormal")
    }
  }

  test("subnormal_cases") {
    // The hardware flushed subnormal operands and results to zero; Java
    // requires gradual underflow (the user's decision, 2026-12-03).
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val minV = Float.MinPositiveValue
      val minN = java.lang.Float.MIN_NORMAL
      // runFloat(dut, x, y, op) computes y op x.
      assertBits(runFloat(dut, 0f, minV, FCMPL), int32Bits(1), "fcmpl(MIN_VALUE, 0f)")
      assertBits(runFloat(dut, minV, 0f, FCMPG), int32Bits(-1), "fcmpg(0f, MIN_VALUE)")
      assertFloat(runFloat(dut, 0.5f, minN, FMUL), minN * 0.5f, "MIN_NORMAL * 0.5f")
      assertFloat(runFloat(dut, minV, minN, FSUB), minN - minV, "MIN_NORMAL - MIN_VALUE")
      assertFloat(runFloat(dut, minV, minV, FADD), minV + minV, "MIN_VALUE + MIN_VALUE")
      val s1 = java.lang.Float.intBitsToFloat(0x00300000)
      val s2 = java.lang.Float.intBitsToFloat(0x00000300)
      assertFloat(runFloat(dut, s2, s1, FDIV), s1 / s2, "subnormal / subnormal")
      assertFloat(runFloat(dut, 0f, s1, FADD), s1 + 0f, "subnormal + 0")
      assertFloat(runFloat(dut, 1e30f, s1, FMUL), s1 * 1e30f, "subnormal * 1e30")
      assertBits(runFloat(dut, s1, 0, F2I), 0, "f2i(subnormal)")
    }
  }

  test("subnormal_differential_against_jvm") {
    // As random_differential_against_jvm, with operands drawn subnormal or
    // small enough that products, quotients and differences land in the
    // subnormal range -- and fcmpl/fcmpg, whose answer the flush changed.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000000); initIo(dut); cd.waitSampling(5)
      val rnd = new scala.util.Random(190)
      def finiteNonZero(b: Int) = (b & 0x7F800000) != 0x7F800000 && (b & 0x7FFFFFFF) != 0
      def draw(): Int = {
        var b = 0
        do {
          b = rnd.nextInt(10) match {
            case 0 | 1 | 2 | 3 => rnd.nextInt() & 0x807FFFFF                         // subnormal
            case 4 | 5 | 6 => (rnd.nextInt() & 0x807FFFFF) | ((1 + rnd.nextInt(40)) << 23) // small normal
            case 7 => (rnd.nextInt() & 0x807FFFFF) | ((100 + rnd.nextInt(60)) << 23)    // around 1
            case _ => (rnd.nextInt() & 0x807FFFFF) | ((200 + rnd.nextInt(54)) << 23)    // large
          }
        } while (!finiteNonZero(b))
        b
      }
      def jf(b: Int) = java.lang.Float.intBitsToFloat(b)
      def jb(f: Float) = java.lang.Float.floatToRawIntBits(f)
      def cmp(x: Float, y: Float, nan: Int) =
        if (x.isNaN || y.isNaN) nan else if (x < y) -1 else if (x > y) 1 else 0
      val wrong = scala.collection.mutable.LinkedHashMap[String, Int]().withDefaultValue(0)
      val first = scala.collection.mutable.ArrayBuffer[String]()
      def check(name: String, got: Long, want: Int, what: String): Unit = {
        val w = want.toLong & 0xFFFFFFFFL
        val bothNaN = name.startsWith("f") && !name.startsWith("fcmp") && name != "f2i" &&
          java.lang.Float.isNaN(jf(want)) && java.lang.Float.isNaN(jf(got.toInt))
        if (got != w && !bothNaN) {
          wrong(name) += 1
          if (first.size < 12) first += f"$name $what: want 0x$w%08X got 0x$got%08X"
        }
      }
      val pairs = 6000
      for (_ <- 0 until pairs) {
        val a = draw(); val b = draw()
        val what = f"0x$a%08X, 0x$b%08X"
        check("fadd", runOp(dut, b, a, FADD), jb(jf(a) + jf(b)), what)
        check("fsub", runOp(dut, b, a, FSUB), jb(jf(a) - jf(b)), what)
        check("fmul", runOp(dut, b, a, FMUL), jb(jf(a) * jf(b)), what)
        check("fdiv", runOp(dut, b, a, FDIV), jb(jf(a) / jf(b)), what)
        check("fcmpl", runOp(dut, b, a, FCMPL), cmp(jf(a), jf(b), -1), what)
        check("fcmpg", runOp(dut, b, a, FCMPG), cmp(jf(a), jf(b), 1), what)
        check("f2i", runOp(dut, a, 0, F2I), jf(a).toInt, what)
      }
      println(s"[190] float subnormal differential: $pairs operand pairs, wrong: " +
        (if (wrong.isEmpty) "none" else wrong.mkString(", ")))
      first.foreach(s => println(s"  $s"))
      assert(wrong.isEmpty, s"hardware float differs from the JVM: ${wrong.mkString(", ")}; first: ${first.headOption.getOrElse("")}")
    }
  }

  test("minimal_config_compiles") {
    val minConfig = FloatComputeUnitConfig(
      withAdd = false, withMul = false, withDiv = false,
      withI2F = false, withF2I = false, withFcmp = false
    )
    // Just verify it compiles and simulates without crashing
    simConfig.compile(FloatComputeUnit(minConfig)).doSim(seed = 42) { dut =>
      dut.clockDomain.forkStimulus(10)
      SimTimeout(1000)
      dut.io.operands(0) #= 0
      dut.io.operands(1) #= 0
      dut.io.op          #= 0
      dut.io.start       #= false
      dut.clockDomain.waitSampling(10)
    }
  }
}
