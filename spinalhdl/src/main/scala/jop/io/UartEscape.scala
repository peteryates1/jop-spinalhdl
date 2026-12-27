// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * A break and then a byte, on a UART somebody already has: the byte says what is asked
 * for. The board's reset is one (jop.system.UartResetEscape, whose comment has the reasons), and the
 * debugger, who shares the console's line, is the other (jop.debug.DebugLink).
 */
case class UartEscape(ctrl: JopUartCtrl, clkFreq: HertzNumber, windowMs: Double = 100.0) extends Area {
  // Finite, so a stray break cannot leave the trigger armed indefinitely
  // waiting for an unrelated 'R' from a later application. See the note above
  // on why this is milliseconds and not bit-times.
  val windowCycles = (clkFreq.toBigDecimal * BigDecimal(windowMs) / 1000).toBigInt
  val timeout = Reg(UInt(log2Up(windowCycles + 1) bits)) init(0)

  val armed = Reg(Bool()) init(False)
  val sawBreak = Reg(Bool()) init(False)

  // UartCtrlRx gates start-bit detection on !break, so no frames are decoded
  // while the line is held low; `read.valid` below is always a real byte.
  when(ctrl.io.readBreak) {
    sawBreak := True
    armed := False
  } elsewhen(sawBreak) {
    // Break released and the line is idle again -- now accept one byte.
    sawBreak := False
    armed := True
    timeout := windowCycles
  }

  when(armed) {
    when(timeout === 0) {
      armed := False
    } otherwise {
      timeout := timeout - 1
    }
    when(ctrl.io.read.valid) { armed := False }
  }

  /** One cycle, as the byte arrives. */
  def asked(byte: Int): Bool = armed && ctrl.io.read.valid && ctrl.io.read.payload === byte
}
