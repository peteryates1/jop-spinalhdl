// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.config

import org.scalatest.funsuite.AnyFunSuite

/**
 * A CH340-class console bridge runs at 1 Mbaud at most (status item 210).
 *
 * Measured 2026-12-19 with UartStream / uart_stream_check.py, 1.56 MB at full
 * line rate, the same UART RTL on every board: the EP4CGX150's CP2102N at
 * 2 Mbaud 0 errors; the Wukong's CH340N at 2 Mbaud 17,543 per million --
 * bytes changed and moved, text readable while numbers were wrong -- and at
 * 1 Mbaud 72 (whole chunks lost under saturation, none garbled); the
 * A-E115FB's CH340 at 2 Mbaud 1,172. `wukongFull` alone had been moved to
 * 1 Mbaud for this; every other Wukong preset inherited 2 Mbaud.
 */
class ConsoleRateTest extends AnyFunSuite {
  private def ch340(part: Option[String]) = ConsoleRate.isCh340(part)

  test("a CH340-class console defaults to 1 Mbaud; others to 2 Mbaud") {
    assert(ConsoleRate.default(Some("CH340N")) == 1000000)
    assert(ConsoleRate.default(Some("CH340")) == 1000000)
    assert(ConsoleRate.default(Some("CP2102N")) == 2000000)
    assert(ConsoleRate.default(Some("PICO_UART0")) == 2000000)
  }

  test("no preset runs a CH340-class console above 1 Mbaud") {
    val over = for {
      name <- ConstraintSnapshots.presetNames
      sys  <- ConstraintSnapshots.resolve(name).resolvedSystems
      u    <- sys.effectiveDevices.values if u.deviceType == DeviceType.Uart && ch340(u.devicePart)
      rate =  ConsoleRate.of(u) if rate > 1000000
    } yield s"$name/${sys.name}: ${u.devicePart.get} at $rate"
    assert(over.isEmpty, s"CH340-class consoles above 1 Mbaud:\n${over.mkString("\n")}")
  }

  test("the presets checked include CH340 consoles on both boards") {
    val parts = for {
      name <- ConstraintSnapshots.presetNames
      sys  <- ConstraintSnapshots.resolve(name).resolvedSystems
      u    <- sys.effectiveDevices.values if u.deviceType == DeviceType.Uart
    } yield u.devicePart
    assert(parts.contains(Some("CH340N")) && parts.contains(Some("CH340")), s"parts seen: ${parts.distinct}")
  }
}
