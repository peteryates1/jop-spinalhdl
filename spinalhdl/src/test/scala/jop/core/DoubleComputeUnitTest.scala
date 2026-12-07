// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.core

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

class DoubleComputeUnitTest extends AnyFunSuite {

  // ========================================================================
  // Helpers
  // ========================================================================
  def doubleBits(d: Double): BigInt = {
    val raw = java.lang.Double.doubleToRawLongBits(d)
    BigInt(raw) & BigInt("FFFFFFFFFFFFFFFF", 16)
  }
  def bitsDouble(b: BigInt): Double =
    java.lang.Double.longBitsToDouble((b & BigInt("FFFFFFFFFFFFFFFF", 16)).toLong)
  def floatBits(f: Float): BigInt =
    BigInt(java.lang.Float.floatToRawIntBits(f).toLong & 0xFFFFFFFFL)
  def int32Bits(i: Int): BigInt = BigInt(i.toLong & 0xFFFFFFFFL)
  def long64Bits(l: Long): BigInt = BigInt(l) & BigInt("FFFFFFFFFFFFFFFF", 16)

  val CANONICAL_NAN = BigInt("7FF8000000000000", 16)
  val POS_INF       = BigInt("7FF0000000000000", 16)
  val NEG_INF       = BigInt("FFF0000000000000", 16)
  val POS_ZERO      = BigInt(0)

  // Single-precision constants for D2F results
  val SP_CANONICAL_NAN = BigInt("7FC00000", 16)
  val SP_POS_INF       = BigInt("7F800000", 16)

  // 4-bit op codes (must match DoubleComputeUnit RTL)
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

  val fullConfig = DoubleComputeUnitConfig(
    withAdd = true, withMul = true, withDiv = true,
    withI2D = true, withD2I = true, withL2D = true, withD2L = true,
    withF2D = true, withD2F = true, withDcmp = true
  )

  val simConfig = jop.utils.JopSimDefaults.config

  def compileFull() = simConfig.compile(DoubleComputeUnit(fullConfig))

  /** Start a DCU op and wait for completion. Returns 64-bit result. */
  private def startAndWait(dut: DoubleComputeUnit, op: Int)
                          (implicit cd: ClockDomain): BigInt = {
    dut.io.op      #= op
    dut.io.start   #= true
    cd.waitSampling()
    dut.io.start   #= false
    cd.waitSampling()

    var cycles = 0
    while (dut.io.busy.toBoolean && cycles < 200) {
      cd.waitSampling()
      cycles += 1
    }
    assert(cycles < 200, s"DPU timed out after 200 cycles (op=$op)")
    (dut.io.resultHi.toBigInt << 32) | dut.io.resultLo.toBigInt
  }

  /** Binary double op: value1 (opa) op value2 (opb), both 64-bit doubles.
    * operands(3:2)=value1, operands(1:0)=value2 */
  def runOp(dut: DoubleComputeUnit, opa: BigInt, opb: BigInt, op: Int)
           (implicit cd: ClockDomain): BigInt = {
    dut.io.operands(0) #= opb & BigInt("FFFFFFFF", 16)
    dut.io.operands(1) #= (opb >> 32) & BigInt("FFFFFFFF", 16)
    dut.io.operands(2) #= opa & BigInt("FFFFFFFF", 16)
    dut.io.operands(3) #= (opa >> 32) & BigInt("FFFFFFFF", 16)
    startAndWait(dut, op)
  }

  /** Single 32-bit input op (i2d, f2d): value in operands(0) */
  def runSingle32(dut: DoubleComputeUnit, value: BigInt, op: Int)
                 (implicit cd: ClockDomain): BigInt = {
    dut.io.operands(0) #= value & BigInt("FFFFFFFF", 16)
    dut.io.operands(1) #= 0
    dut.io.operands(2) #= 0
    dut.io.operands(3) #= 0
    startAndWait(dut, op)
  }

  /** Single 64-bit input op (d2i, d2f, d2l): double in operands(1):operands(0) */
  def runSingle64(dut: DoubleComputeUnit, value: BigInt, op: Int)
                 (implicit cd: ClockDomain): BigInt = {
    dut.io.operands(0) #= value & BigInt("FFFFFFFF", 16)
    dut.io.operands(1) #= (value >> 32) & BigInt("FFFFFFFF", 16)
    dut.io.operands(2) #= 0
    dut.io.operands(3) #= 0
    startAndWait(dut, op)
  }

  def runDouble(dut: DoubleComputeUnit, a: Double, b: Double, op: Int)
               (implicit cd: ClockDomain): BigInt =
    runOp(dut, doubleBits(a), doubleBits(b), op)

  def initIo(dut: DoubleComputeUnit): Unit = {
    dut.io.operands(0) #= 0
    dut.io.operands(1) #= 0
    dut.io.operands(2) #= 0
    dut.io.operands(3) #= 0
    dut.io.op      #= 0
    dut.io.start   #= false
  }

  def assertDouble(actual: BigInt, expected: Double, msg: String): Unit = {
    val expBits = doubleBits(expected)
    assert(actual == expBits,
      f"$msg: expected $expected%.15g (0x${expBits}%016X), got ${bitsDouble(actual)}%.15g (0x${actual}%016X)")
  }

  def assertBits64(actual: BigInt, expected: BigInt, msg: String): Unit = {
    assert(actual == expected,
      f"$msg: expected 0x${expected}%016X, got 0x${actual}%016X")
  }

  def assertBits32(actual: BigInt, expected: BigInt, msg: String): Unit = {
    val a32 = actual & BigInt("FFFFFFFF", 16)
    val e32 = expected & BigInt("FFFFFFFF", 16)
    assert(a32 == e32,
      f"$msg: expected 0x${e32}%08X, got 0x${a32}%08X")
  }

  def assertNaN64(actual: BigInt, msg: String): Unit = {
    val exp = (actual >> 52) & BigInt("7FF", 16)
    val frac = actual & BigInt("FFFFFFFFFFFFF", 16)
    assert(exp == BigInt("7FF", 16) && frac != 0, f"$msg: expected NaN, got 0x${actual}%016X")
  }

  def assertNaN32(actual: BigInt, msg: String): Unit = {
    val low32 = actual & BigInt("FFFFFFFF", 16)
    val exp = (low32 >> 23) & 0xFF
    val frac = low32 & BigInt("7FFFFF", 16)
    assert(exp == 0xFF && frac != 0, f"$msg: expected SP NaN, got 0x${low32}%08X")
  }

  // ========================================================================
  // ADD tests
  // ========================================================================
  test("add_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 1.5, 2.5, DADD), 4.0, "1.5 + 2.5")
      assertDouble(runDouble(dut, 100.0, 0.5, DADD), 100.5, "100.0 + 0.5")
      assertDouble(runDouble(dut, -1.5, -2.5, DADD), -4.0, "-1.5 + -2.5")
    }
  }

  test("add_cancellation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      val r = runDouble(dut, 1.0, -1.0, DADD)
      assertBits64(r, POS_ZERO, "1.0 + (-1.0) = +0")
    }
  }

  test("add_inf_handling") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runDouble(dut, Double.PositiveInfinity, 1.0, DADD), POS_INF, "Inf + 1 = Inf")
      assertBits64(runDouble(dut, Double.NegativeInfinity, 1.0, DADD), NEG_INF, "-Inf + 1 = -Inf")
      assertNaN64(runDouble(dut, Double.PositiveInfinity, Double.NegativeInfinity, DADD), "Inf + (-Inf) = NaN")
    }
  }

  test("add_nan_propagation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertNaN64(runDouble(dut, Double.NaN, 1.0, DADD), "NaN + 1 = NaN")
      assertNaN64(runDouble(dut, 1.0, Double.NaN, DADD), "1 + NaN = NaN")
    }
  }

  test("add_zero_handling") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 0.0, 5.0, DADD), 5.0, "0 + 5 = 5")
      assertDouble(runDouble(dut, 5.0, 0.0, DADD), 5.0, "5 + 0 = 5")
    }
  }

  // ========================================================================
  // SUB tests
  // ========================================================================
  test("sub_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 5.0, 3.0, DSUB), 2.0, "5.0 - 3.0")
      assertDouble(runDouble(dut, 3.0, 5.0, DSUB), -2.0, "3.0 - 5.0")
    }
  }

  test("sub_cancellation") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      val r = runDouble(dut, 1.0, 1.0, DSUB)
      assertBits64(r, POS_ZERO, "1.0 - 1.0 = +0")
    }
  }

  // ========================================================================
  // MUL tests
  // ========================================================================
  test("mul_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 3.0, 4.0, DMUL), 12.0, "3.0 * 4.0")
      assertDouble(runDouble(dut, -2.0, 3.0, DMUL), -6.0, "-2.0 * 3.0")
      assertDouble(runDouble(dut, 0.5, 0.5, DMUL), 0.25, "0.5 * 0.5")
    }
  }

  test("mul_special_values") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertNaN64(runDouble(dut, Double.PositiveInfinity, 0.0, DMUL), "Inf * 0 = NaN")
      assertBits64(runDouble(dut, Double.PositiveInfinity, 2.0, DMUL), POS_INF, "Inf * 2 = Inf")
      assertBits64(runDouble(dut, 0.0, 0.0, DMUL), POS_ZERO, "0 * 0 = +0")
      assertNaN64(runDouble(dut, Double.NaN, 1.0, DMUL), "NaN * 1 = NaN")
    }
  }

  test("mul_sign") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, -3.0, -4.0, DMUL), 12.0, "(-3) * (-4) = +12")
      val r = runDouble(dut, -0.0, 1.0, DMUL)
      assert((r >> 63) == 1, s"(-0) * 1 should be negative zero, got 0x${r.toString(16)}")
    }
  }

  test("mul_overflow_to_inf") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runDouble(dut, Double.MaxValue, 2.0, DMUL), POS_INF, "MaxValue * 2 = Inf")
    }
  }

  test("mul_underflow_to_zero") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 1e-200, 1e-200, DMUL), 0.0, "1e-200 * 1e-200 -> 0 (FTZ)")
    }
  }

  // ========================================================================
  // DIV tests
  // ========================================================================
  test("div_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(20000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 7.0, 2.0, DDIV), 3.5, "7.0 / 2.0")
      assertDouble(runDouble(dut, 12.0, 4.0, DDIV), 3.0, "12.0 / 4.0")
    }
  }

  /**
   * Quotients that do NOT terminate in binary.
   *
   * Both cases above divide exactly — 7/2 and 12/4 — so a divider that drops
   * quotient bits still passes them. `Math.sqrt(9.0)` returned 3.345 instead of
   * 3.0 on hardware while the float version was correct, and Newton's iteration
   * cannot settle at 3.345 with accurate arithmetic, so the double divide is
   * the suspect. These are the divisions that iteration actually performs.
   */
  test("div_inexact") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(20000); initIo(dut); cd.waitSampling(5)

      assertDouble(runDouble(dut, 1.0, 3.0, DDIV), 1.0 / 3.0, "1.0 / 3.0")
      assertDouble(runDouble(dut, 10.0, 3.0, DDIV), 10.0 / 3.0, "10.0 / 3.0")
      assertDouble(runDouble(dut, 9.0, 5.0, DDIV), 9.0 / 5.0, "9.0 / 5.0")
      assertDouble(runDouble(dut, 2.0, 7.0, DDIV), 2.0 / 7.0, "2.0 / 7.0")

      // The exact steps Math.sqrt(9.0) walks through.
      assertDouble(runDouble(dut, 9.0, 5.0, DDIV), 1.8, "sqrt step: 9/5")
      assertDouble(runDouble(dut, 9.0, 3.4, DDIV), 9.0 / 3.4, "sqrt step: 9/3.4")
      assertDouble(runDouble(dut, 9.0, 3.023529411764706, DDIV),
                   9.0 / 3.023529411764706, "sqrt step: 9/3.0235")
    }
  }

  test("div_special_values") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(20000); initIo(dut); cd.waitSampling(5)

      assertBits64(runDouble(dut, 1.0, 0.0, DDIV), POS_INF, "1 / 0 = +Inf")
      assertBits64(runDouble(dut, -1.0, 0.0, DDIV), NEG_INF, "-1 / 0 = -Inf")
      assertNaN64(runDouble(dut, 0.0, 0.0, DDIV), "0 / 0 = NaN")
      assertNaN64(runDouble(dut, Double.PositiveInfinity, Double.PositiveInfinity, DDIV), "Inf / Inf = NaN")
      assertBits64(runDouble(dut, 1.0, Double.PositiveInfinity, DDIV), POS_ZERO, "1 / Inf = +0")
    }
  }

  // ========================================================================
  // I2D tests
  // ========================================================================
  test("i2d_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runSingle32(dut, int32Bits(1), I2D), 1.0, "i2d(1)")
      assertDouble(runSingle32(dut, int32Bits(0), I2D), 0.0, "i2d(0)")
      assertDouble(runSingle32(dut, int32Bits(-1), I2D), -1.0, "i2d(-1)")
      assertDouble(runSingle32(dut, int32Bits(42), I2D), 42.0, "i2d(42)")
      assertDouble(runSingle32(dut, int32Bits(256), I2D), 256.0, "i2d(256)")
    }
  }

  test("i2d_large") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // INT_MAX: 2147483647 -> exact in double
      assertDouble(runSingle32(dut, int32Bits(0x7FFFFFFF), I2D), 2147483647.0, "i2d(INT_MAX)")
    }
  }

  // ========================================================================
  // D2I tests
  // ========================================================================
  test("d2i_truncate") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runSingle64(dut, doubleBits(3.7), D2I), int32Bits(3), "d2i(3.7)")
      assertBits32(runSingle64(dut, doubleBits(-2.3), D2I), int32Bits(-2), "d2i(-2.3)")
      assertBits32(runSingle64(dut, doubleBits(0.5), D2I), int32Bits(0), "d2i(0.5)")
      assertBits32(runSingle64(dut, doubleBits(-0.9), D2I), int32Bits(0), "d2i(-0.9)")
      assertBits32(runSingle64(dut, doubleBits(100.0), D2I), int32Bits(100), "d2i(100.0)")
    }
  }

  test("d2i_special") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runSingle64(dut, doubleBits(Double.NaN), D2I), BigInt(0), "d2i(NaN) = 0")
      assertBits32(runSingle64(dut, doubleBits(Double.PositiveInfinity), D2I), int32Bits(0x7FFFFFFF), "d2i(+Inf) = INT_MAX")
      assertBits32(runSingle64(dut, doubleBits(Double.NegativeInfinity), D2I), int32Bits(0x80000000.toInt), "d2i(-Inf) = INT_MIN")
      assertBits32(runSingle64(dut, doubleBits(0.0), D2I), BigInt(0), "d2i(0.0) = 0")
    }
  }

  // ========================================================================
  // L2D tests
  // ========================================================================
  test("l2d_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runSingle64(dut, long64Bits(1L), L2D), 1.0, "l2d(1)")
      assertDouble(runSingle64(dut, long64Bits(0L), L2D), 0.0, "l2d(0)")
      assertDouble(runSingle64(dut, long64Bits(-1L), L2D), -1.0, "l2d(-1)")
      assertDouble(runSingle64(dut, long64Bits(1000000L), L2D), 1000000.0, "l2d(1000000)")
    }
  }

  test("l2d_large") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // LONG_MAX: 9223372036854775807 -> rounds in double
      val r = runSingle64(dut, long64Bits(Long.MaxValue), L2D)
      assertDouble(r, Long.MaxValue.toDouble, "l2d(LONG_MAX)")
    }
  }

  // ========================================================================
  // D2L tests
  // ========================================================================
  test("d2l_truncate") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runSingle64(dut, doubleBits(3.7), D2L), long64Bits(3L), "d2l(3.7)")
      assertBits64(runSingle64(dut, doubleBits(-2.3), D2L), long64Bits(-2L), "d2l(-2.3)")
      assertBits64(runSingle64(dut, doubleBits(0.5), D2L), long64Bits(0L), "d2l(0.5)")
    }
  }

  test("d2l_special") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runSingle64(dut, doubleBits(Double.NaN), D2L), BigInt(0), "d2l(NaN) = 0")
      assertBits64(runSingle64(dut, doubleBits(Double.PositiveInfinity), D2L), long64Bits(Long.MaxValue), "d2l(+Inf) = LONG_MAX")
      assertBits64(runSingle64(dut, doubleBits(Double.NegativeInfinity), D2L), long64Bits(Long.MinValue), "d2l(-Inf) = LONG_MIN")
    }
  }

  // ========================================================================
  // F2D tests
  // ========================================================================
  test("f2d_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertDouble(runSingle32(dut, floatBits(1.5f), F2D), 1.5, "f2d(1.5f)")
      assertDouble(runSingle32(dut, floatBits(-3.25f), F2D), -3.25, "f2d(-3.25f)")
      assertDouble(runSingle32(dut, floatBits(42.0f), F2D), 42.0, "f2d(42.0f)")
    }
  }

  test("f2d_special") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runSingle32(dut, floatBits(0.0f), F2D), POS_ZERO, "f2d(0) = 0")
      assertBits64(runSingle32(dut, floatBits(Float.PositiveInfinity), F2D), POS_INF, "f2d(+Inf)")
      assertBits64(runSingle32(dut, floatBits(Float.NegativeInfinity), F2D), NEG_INF, "f2d(-Inf)")
      assertNaN64(runSingle32(dut, floatBits(Float.NaN), F2D), "f2d(NaN)")
    }
  }

  // ========================================================================
  // D2F tests
  // ========================================================================
  test("d2f_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runSingle64(dut, doubleBits(1.5), D2F), floatBits(1.5f), "d2f(1.5)")
      assertBits32(runSingle64(dut, doubleBits(-3.25), D2F), floatBits(-3.25f), "d2f(-3.25)")
      assertBits32(runSingle64(dut, doubleBits(42.0), D2F), floatBits(42.0f), "d2f(42.0)")
    }
  }

  test("d2f_special") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runSingle64(dut, doubleBits(Double.PositiveInfinity), D2F), SP_POS_INF, "d2f(+Inf)")
      assertNaN32(runSingle64(dut, doubleBits(Double.NaN), D2F), "d2f(NaN)")
      assertBits32(runSingle64(dut, doubleBits(0.0), D2F), BigInt(0), "d2f(0)")
    }
  }

  test("d2f_overflow") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Double value too large for float -> Inf
      assertBits32(runSingle64(dut, doubleBits(1e308), D2F), SP_POS_INF, "d2f(1e308) = +Inf_f")
    }
  }

  test("d2f_underflow") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      // Double value too small for float -> zero
      assertBits32(runSingle64(dut, doubleBits(1e-200), D2F), BigInt(0), "d2f(1e-200) = 0")
    }
  }

  // ========================================================================
  // DCMPL / DCMPG tests
  // ========================================================================
  test("dcmpl_normal") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runDouble(dut, 1.0, 2.0, DCMPL), int32Bits(-1), "dcmpl: 1 < 2 -> -1")
      assertBits32(runDouble(dut, 2.0, 1.0, DCMPL), int32Bits(1), "dcmpl: 2 > 1 -> +1")
      assertBits32(runDouble(dut, 1.0, 1.0, DCMPL), int32Bits(0), "dcmpl: 1 == 1 -> 0")
      assertBits32(runDouble(dut, -1.0, 1.0, DCMPL), int32Bits(-1), "dcmpl: -1 < 1 -> -1")
      assertBits32(runDouble(dut, -2.0, -1.0, DCMPL), int32Bits(-1), "dcmpl: -2 < -1 -> -1")
    }
  }

  /**
   * Exactly ONE operand zero, against a magnitude below 1.0.
   *
   * Same defect the FCU had (current-status item 28): unpackDouble flushes zero
   * to exp := 0, the UNBIASED exponent of 1.0, so the exponent compare treated
   * 0.0 as ~1.0 and called every magnitude below 1.0 "less than zero". The
   * existing dcmp tests all use 1.0/2.0, where exponent >= 0 happens to give
   * the right answer, so nothing caught it.
   *
   * Convention here: runDouble(dut, x, y, op) puts x in value1 and y in
   * value2 — the OPPOSITE of FloatComputeUnitTest's helper. Assertions read
   * value1 <op> value2.
   */
  test("dcmp_one_operand_zero") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runDouble(dut, 0.75, 0.0, DCMPG), int32Bits(1),  "dcmpg: 0.75 > 0 -> +1")
      assertBits32(runDouble(dut, 0.75, 0.0, DCMPL), int32Bits(1),  "dcmpl: 0.75 > 0 -> +1")
      assertBits32(runDouble(dut, 0.0, 0.75, DCMPG), int32Bits(-1), "dcmpg: 0 < 0.75 -> -1")

      assertBits32(runDouble(dut, 0.25, 0.0, DCMPL),  int32Bits(1),  "dcmpl: 0.25 > 0 -> +1")
      assertBits32(runDouble(dut, -0.75, 0.0, DCMPL), int32Bits(-1), "dcmpl: -0.75 < 0 -> -1")
      assertBits32(runDouble(dut, 0.0, -0.75, DCMPL), int32Bits(1),  "dcmpl: 0 > -0.75 -> +1")

      assertBits32(runDouble(dut, 0.75, -0.0, DCMPG), int32Bits(1),  "dcmpg: 0.75 > -0.0 -> +1")

      // >= 1.0 against zero already worked; keep them as regression guards.
      assertBits32(runDouble(dut, 1.0, 0.0, DCMPL), int32Bits(1),  "dcmpl: 1.0 > 0 -> +1")
      assertBits32(runDouble(dut, 0.0, 2.0, DCMPL), int32Bits(-1), "dcmpl: 0 < 2.0 -> -1")
    }
  }

  test("dcmpl_nan") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runDouble(dut, Double.NaN, 1.0, DCMPL), int32Bits(-1), "dcmpl: NaN,1 -> -1")
      assertBits32(runDouble(dut, 1.0, Double.NaN, DCMPL), int32Bits(-1), "dcmpl: 1,NaN -> -1")
    }
  }

  test("dcmpg_nan") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runDouble(dut, Double.NaN, 1.0, DCMPG), int32Bits(1), "dcmpg: NaN,1 -> +1")
      assertBits32(runDouble(dut, 1.0, Double.NaN, DCMPG), int32Bits(1), "dcmpg: 1,NaN -> +1")
    }
  }

  test("dcmp_zeros") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits32(runDouble(dut, 0.0, -0.0, DCMPL), int32Bits(0), "dcmpl: +0 == -0")
      assertBits32(runDouble(dut, -0.0, 0.0, DCMPG), int32Bits(0), "dcmpg: -0 == +0")
    }
  }

  // ========================================================================
  // Overflow / underflow
  // ========================================================================
  test("add_overflow_to_inf") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(10000); initIo(dut); cd.waitSampling(5)

      assertBits64(runDouble(dut, Double.MaxValue, Double.MaxValue, DADD), POS_INF, "MaxValue + MaxValue = Inf")
    }
  }

  // ========================================================================
  // Config test: disabled ops don't block FSM
  // ========================================================================
  // ========================================================================
  // Status item 184 -- found by boundary review B14, red before the fix
  // ========================================================================
  test("add_mixed_sign_rounding") {
    // The sticky bit was ORed in after the subtraction, and the left
    // normalisation then rounded 1 ulp high: 1.0 - 0x1.8p-54 gave 1.0.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val small = java.lang.Double.longBitsToDouble(0x3C98000000000000L) // 0x1.8p-54
      // runDouble(dut, a, b, op) computes a op b.
      assertDouble(runDouble(dut, 1.0, small, DSUB), 1.0 - small, "1.0 - 0x1.8p-54")
      assertDouble(runDouble(dut, 1.0, -small, DADD), 1.0 + -small, "1.0 + -0x1.8p-54")
      assertDouble(runDouble(dut, small, 1.0, DSUB), small - 1.0, "0x1.8p-54 - 1.0")
    }
  }

  test("random_differential_against_jvm") {
    // Every arithmetic and conversion op against the JVM, bit-exact, on
    // normal operands with normal results -- subnormals are item 190.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(200000000); initIo(dut); cd.waitSampling(5)
      val rnd = new scala.util.Random(184)
      def normal(b: Long): Boolean = { val e = (b >>> 52) & 0x7FF; e != 0 && e != 0x7FF }
      def normalF(b: Int): Boolean = { val e = (b >>> 23) & 0xFF; e != 0 && e != 0xFF }
      def special(b: Long) = b == 0L || (b & 0x7FFFFFFFFFFFFFFFL) == 0x7FF0000000000000L
      def randNormal(): Long = { var b = 0L; do b = rnd.nextLong() while (!normal(b)); b }
      def near(a: Long): Long = {
        val e = ((a >>> 52) & 0x7FF) + rnd.nextInt(121) - 60
        if (e < 1 || e > 2046) randNormal()
        else (rnd.nextLong() & 0x800FFFFFFFFFFFFFL) | (e << 52)
      }
      def jd(b: Long) = java.lang.Double.longBitsToDouble(b)
      def jb(d: Double) = java.lang.Double.doubleToRawLongBits(d)
      def u(b: Long) = BigInt(b) & BigInt("FFFFFFFFFFFFFFFF", 16)
      val wrong = scala.collection.mutable.LinkedHashMap[String, Int]().withDefaultValue(0)
      val first = scala.collection.mutable.ArrayBuffer[String]()
      def check(name: String, got: BigInt, want: BigInt, what: String): Unit =
        if (got != want) {
          wrong(name) += 1
          if (first.size < 12) first += f"$name $what: want 0x$want%X got 0x$got%X"
        }
      def m32(x: BigInt) = x & BigInt("FFFFFFFF", 16)
      var n = 0
      for (_ <- 0 until 3000) {
        val a = randNormal()
        // A third: only low bits changed, so dadd or dsub cancels massively.
        val b = rnd.nextInt(3) match {
          case 0 => a ^ (rnd.nextLong() & ((1L << (1 + rnd.nextInt(52))) - 1))
          case 1 => near(a)
          case _ => randNormal()
        }
        val what = f"0x$a%016X, 0x$b%016X"
        val sum = jb(jd(a) + jd(b)); val dif = jb(jd(a) - jd(b))
        val prd = jb(jd(a) * jd(b)); val quo = jb(jd(a) / jd(b))
        if (normal(sum) || special(sum)) check("dadd", runOp(dut, u(a), u(b), DADD), u(sum), what)
        if (normal(dif) || special(dif)) check("dsub", runOp(dut, u(a), u(b), DSUB), u(dif), what)
        if (normal(prd) || special(prd)) check("dmul", runOp(dut, u(a), u(b), DMUL), u(prd), what)
        if (normal(quo) || special(quo)) check("ddiv", runOp(dut, u(a), u(b), DDIV), u(quo), what)
        check("d2i", m32(runSingle64(dut, u(a), D2I)), BigInt(jd(a).toInt.toLong & 0xFFFFFFFFL), what)
        check("d2l", runSingle64(dut, u(a), D2L), u(jd(a).toLong), what)
        val f = java.lang.Float.floatToRawIntBits(jd(a).toFloat)
        if (normalF(f) || (f & 0x7FFFFFFF) == 0x7F800000)
          check("d2f", m32(runSingle64(dut, u(a), D2F)), BigInt(f.toLong & 0xFFFFFFFFL), what)
        val i = rnd.nextInt() >> rnd.nextInt(32)
        check("i2d", runSingle32(dut, BigInt(i.toLong & 0xFFFFFFFFL), I2D), u(jb(i.toDouble)), s"$i")
        val l = rnd.nextLong() >> rnd.nextInt(64)
        check("l2d", runSingle64(dut, u(l), L2D), u(jb(l.toDouble)), s"$l")
        var fb = 0; do fb = rnd.nextInt() while (!normalF(fb))
        check("f2d", runSingle32(dut, BigInt(fb.toLong & 0xFFFFFFFFL), F2D),
          u(jb(java.lang.Float.intBitsToFloat(fb).toDouble)), f"0x$fb%08X")
        n += 1
      }
      println(s"[184] double differential: $n operand pairs, wrong: " +
        (if (wrong.isEmpty) "none" else wrong.mkString(", ")))
      first.foreach(s => println(s"  $s"))
      assert(wrong.isEmpty, s"hardware double differs from the JVM: ${wrong.mkString(", ")}; first: ${first.headOption.getOrElse("")}")
    }
  }

  // ========================================================================
  // Status item 190 -- gradual underflow, red before the fix
  // ========================================================================
  test("sub_massive_cancellation") {
    // As the FCU: the left-shift count (6 bits) was taken as SIGNED, so a
    // cancellation of 32 or more bits moved the exponent the wrong way.
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      for (k <- Seq(31, 32, 40, 52)) {
        val a = 1.0 + Math.pow(2, -k)
        assertDouble(runDouble(dut, a, 1.0, DSUB), a - 1.0, s"(1 + 2^-$k) - 1")
        assertDouble(runDouble(dut, a, -1.0, DADD), a + -1.0, s"(1 + 2^-$k) + -1")
      }
    }
  }

  test("subnormal_cases") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(100000); initIo(dut); cd.waitSampling(5)
      val minV = java.lang.Double.MIN_VALUE
      val minN = java.lang.Double.MIN_NORMAL
      // runDouble(dut, a, b, op) computes a op b.
      assertBits32(runDouble(dut, minV, 0.0, DCMPL), int32Bits(1), "dcmpl(MIN_VALUE, 0)")
      assertBits32(runDouble(dut, 0.0, minV, DCMPG), int32Bits(-1), "dcmpg(0, MIN_VALUE)")
      assertDouble(runDouble(dut, minN, 0.5, DMUL), minN * 0.5, "MIN_NORMAL * 0.5")
      assertDouble(runDouble(dut, minN, minV, DSUB), minN - minV, "MIN_NORMAL - MIN_VALUE")
      assertDouble(runDouble(dut, minV, minV, DADD), minV + minV, "MIN_VALUE + MIN_VALUE")
      val fMin = Float.MinPositiveValue
      assertDouble(runSingle32(dut, floatBits(fMin), F2D), fMin.toDouble, "(double)Float.MIN_VALUE")
      val d = 1.5e-40 // a float subnormal
      assertBits32(runSingle64(dut, doubleBits(d), D2F), floatBits(d.toFloat), "d2f(1.5e-40)")
      // 2.5 float-subnormal ulps plus a little: Java gives 3 ulps. The bits
      // that make it MORE than a tie are shifted down below the float round
      // bit by the underflow shift; ignored, it rounds to even, 2.
      val nearTie = Math.scalb(2.5 + Math.pow(2, -20), -149)
      assertBits32(runSingle64(dut, doubleBits(nearTie), D2F), floatBits(nearTie.toFloat), "d2f(2.5 ulp + e)")
      val belowTie = Math.scalb(2.5 - Math.pow(2, -20), -149)
      assertBits32(runSingle64(dut, doubleBits(belowTie), D2F), floatBits(belowTie.toFloat), "d2f(2.5 ulp - e)")
    }
  }

  test("subnormal_differential_against_jvm") {
    compileFull().doSim(seed = 42) { dut =>
      implicit val cd: ClockDomain = dut.clockDomain
      cd.forkStimulus(10); SimTimeout(200000000); initIo(dut); cd.waitSampling(5)
      val rnd = new scala.util.Random(190)
      def finiteNonZero(b: Long) = (b & 0x7FF0000000000000L) != 0x7FF0000000000000L && (b & 0x7FFFFFFFFFFFFFFFL) != 0
      def withExp(e: Long) = (rnd.nextLong() & 0x800FFFFFFFFFFFFFL) | (e << 52)
      def draw(): Long = {
        var b = 0L
        do {
          b = rnd.nextInt(12) match {
            case 0 | 1 | 2 | 3 => rnd.nextLong() & 0x800FFFFFFFFFFFFFL // subnormal
            case 4 | 5 | 6 => withExp(1 + rnd.nextInt(60))              // small normal
            case 7 => withExp(1023 - 30 + rnd.nextInt(60))              // around 1
            case 8 | 9 => withExp(1023 - 150 + rnd.nextInt(30))         // float-subnormal range (d2f)
            case _ => withExp(1900 + rnd.nextInt(146))                  // large
          }
        } while (!finiteNonZero(b))
        b
      }
      def jd(b: Long) = java.lang.Double.longBitsToDouble(b)
      def jb(d: Double) = java.lang.Double.doubleToRawLongBits(d)
      def u(b: Long) = BigInt(b) & BigInt("FFFFFFFFFFFFFFFF", 16)
      def u32(i: Int) = BigInt(i.toLong & 0xFFFFFFFFL)
      def m32(x: BigInt) = x & BigInt("FFFFFFFF", 16)
      def cmp(x: Double, y: Double, nan: Int) =
        if (x.isNaN || y.isNaN) nan else if (x < y) -1 else if (x > y) 1 else 0
      val wrong = scala.collection.mutable.LinkedHashMap[String, Int]().withDefaultValue(0)
      val first = scala.collection.mutable.ArrayBuffer[String]()
      def check(name: String, got: BigInt, want: BigInt, what: String, nanOk: Boolean = false): Unit = {
        val bothNaN = nanOk && jd(got.toLong).isNaN && jd(want.toLong).isNaN
        if (got != want && !bothNaN) {
          wrong(name) += 1
          if (first.size < 12) first += f"$name $what: want 0x$want%X got 0x$got%X"
        }
      }
      val pairs = 3000
      for (_ <- 0 until pairs) {
        val a = draw(); val b = draw()
        val what = f"0x$a%016X, 0x$b%016X"
        check("dadd", runOp(dut, u(a), u(b), DADD), u(jb(jd(a) + jd(b))), what, nanOk = true)
        check("dsub", runOp(dut, u(a), u(b), DSUB), u(jb(jd(a) - jd(b))), what, nanOk = true)
        check("dmul", runOp(dut, u(a), u(b), DMUL), u(jb(jd(a) * jd(b))), what, nanOk = true)
        check("ddiv", runOp(dut, u(a), u(b), DDIV), u(jb(jd(a) / jd(b))), what, nanOk = true)
        check("dcmpl", m32(runOp(dut, u(a), u(b), DCMPL)), u32(cmp(jd(a), jd(b), -1)), what)
        check("dcmpg", m32(runOp(dut, u(a), u(b), DCMPG)), u32(cmp(jd(a), jd(b), 1)), what)
        check("d2i", m32(runSingle64(dut, u(a), D2I)), u32(jd(a).toInt), what)
        check("d2l", runSingle64(dut, u(a), D2L), u(jd(a).toLong), what)
        val f = java.lang.Float.floatToRawIntBits(jd(a).toFloat)
        check("d2f", m32(runSingle64(dut, u(a), D2F)), u32(f), what)
        var fb = 0
        do fb = if (rnd.nextBoolean()) rnd.nextInt() & 0x807FFFFF else rnd.nextInt()
        while ((fb & 0x7F800000) == 0x7F800000)
        check("f2d", runSingle32(dut, u32(fb), F2D),
          u(jb(java.lang.Float.intBitsToFloat(fb).toDouble)), f"0x$fb%08X")
      }
      println(s"[190] double subnormal differential: $pairs operand pairs, wrong: " +
        (if (wrong.isEmpty) "none" else wrong.mkString(", ")))
      first.foreach(s => println(s"  $s"))
      assert(wrong.isEmpty, s"hardware double differs from the JVM: ${wrong.mkString(", ")}; first: ${first.headOption.getOrElse("")}")
    }
  }

  test("minimal_config_compiles") {
    val minConfig = DoubleComputeUnitConfig(
      withAdd = false, withMul = false, withDiv = false,
      withI2D = false, withD2I = false, withL2D = false, withD2L = false,
      withF2D = false, withD2F = false, withDcmp = false
    )
    simConfig.compile(DoubleComputeUnit(minConfig)).doSim(seed = 42) { dut =>
      dut.clockDomain.forkStimulus(10)
      SimTimeout(1000)
      dut.io.operands(0) #= 0
      dut.io.operands(1) #= 0
      dut.io.operands(2) #= 0
      dut.io.operands(3) #= 0
      dut.io.op      #= 0
      dut.io.start   #= false
      dut.clockDomain.waitSampling(10)
    }
  }
}
