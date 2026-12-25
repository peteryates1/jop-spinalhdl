// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator

/**
 * A stack with no cache: its size (`stack=<words>`, `ramWidth`) and the margin
 * above its overflow threshold (item 197).
 *
 * The invoke microcode moves SP up by the callee's `varcnt` -- a 5-bit field,
 * up to 31 words -- in ONE `stsp`, then pushes a 5-word frame. If the margin
 * above the threshold is smaller than that, a call made just under the
 * threshold lands SP past the top of the RAM, wraps into the microcode scratch
 * and is never seen as an overflow: `jvm.SpOvWrap` hangs (red at 256 words
 * with 16, and at 512 with 16; green at 512 with 64).
 */
class StackDepthTest extends AnyFunSuite {

  private val MaxInvokeJump = 31 + 5
  /** The StackOverflowError handler's depth above the overflow point --
    * except(), handleException(), f_athrow's frame walk: 47 words, measured
    * 2026-12-07 (item 198). Without a stack cache it runs on top of the
    * overflowed stack when the margin holds it, so the error can be caught. */
  private val SpovHandlerWords = 47
  /** Java SP = the SP register + 2 (A and B hold the top two words). */
  private val TosWords = 2

  private def core(spec: Option[String]): JopCoreConfig = {
    val base = Presets("ep4cgx150Serial")
    spec.fold(base)(s => StackOverride(base, s)).system.coreConfig
  }

  test("the default stack is 512 words with a 96-word margin (items 197, 198)") {
    val c = core(None)
    assert(c.ramWidth == 9)
    assert(c.stackConfig.stackOverflowThreshold == 511 - 96)
    assert(c.stackConfig.overflowMargin >= MaxInvokeJump)
  }

  test("stack=256 restores the original JOP stack, and its 16-word margin") {
    assert(core(Some("256")).ramWidth == 8)
    assert(core(Some("256")).stackConfig.stackOverflowThreshold == 239)
  }

  test("stack=512 and stack=1024 take a 96-word margin") {
    assert(core(Some("512")).ramWidth == 9)
    assert(core(Some("512")).stackConfig.stackOverflowThreshold == 511 - 96)
    assert(core(Some("1024")).ramWidth == 10)
    assert(core(Some("1024")).stackConfig.stackOverflowThreshold == 1023 - 96)
  }

  test("a margin can be stated, for the red run: stack=512/16") {
    assert(core(Some("512/16")).stackConfig.stackOverflowThreshold == 511 - 16)
  }

  test("every DEFAULT margin from 512 words up holds one invoke's jump (item 197)") {
    for (w <- Seq(512, 1024, 2048, 4096)) {
      val m = core(Some(w.toString)).stackConfig.overflowMargin
      assert(m >= MaxInvokeJump, s"stack=$w: margin $m < $MaxInvokeJump, an invoke can wrap SP")
    }
  }

  test("a size that is not a power of two, or below 256, is refused") {
    for (bad <- Seq("300", "128", "0"))
      intercept[IllegalArgumentException](core(Some(bad)))
  }

  test("Const.STACK_SIZE and STACK_LIMIT follow the override") {
    def const(args: String*) =
      ConstGenerator.generate(jop.system.JopTopVerilog.resolvePreset("ep4cgx150Serial",
        ("ep4cgx150Serial" +: args).toArray))
    val k512 = const("stack=512")
    assert(k512.contains("STACK_SIZE = 512;"), k512)
    assert(k512.contains("STACK_LIMIT = 415;"), k512)
    val kDef = const()
    assert(kDef.contains("STACK_SIZE = 512;"))
    assert(kDef.contains("STACK_LIMIT = 415;"))
    val k256 = const("stack=256")
    assert(k256.contains("STACK_SIZE = 256;"))
    assert(k256.contains("STACK_LIMIT = 239;"))
  }

  test("every DEFAULT margin from 512 words up holds an invoke's jump AND the overflow handler (item 198)") {
    // The overflow is taken as high as one invoke's jump past the threshold;
    // the handler then needs SpovHandlerWords more, all below the RAM's top.
    for (w <- Seq("512", "1024", "2048")) {
      val m = core(Some(w)).stackConfig.overflowMargin
      assert(m >= MaxInvokeJump + SpovHandlerWords + TosWords,
        s"stack=$w: margin $m < ${MaxInvokeJump + SpovHandlerWords + TosWords} -- a StackOverflowError after a large frame could not be caught")
    }
  }
}
