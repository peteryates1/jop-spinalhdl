// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import jop.system.JopTopVerilog

/**
 * The build says whether its clock can make its console's rate, on every board.
 *
 * A rate it cannot make reads as a dead board ("FPGA not responding"). Until
 * 2026-12-26 only the EP4CGX150's builds were checked: JopTopVerilog asked for
 * that board by name (status item 220, step 3.7).
 */
class BaudCheckTest extends AnyFunSuite {
  test("every preset with a console has its rate checked, whatever its board") {
    val checked = for ((name, c) <- AllConfigs.named; sys = c.resolvedSystems.head;
                       if sys.effectiveDevices.values.exists(_.deviceType == jop.config.DeviceType.Uart)) yield {
      val line = JopTopVerilog.baudCheck(sys)
      assert(line.exists(_.contains("exact at")), s"$name: ${line.getOrElse("no check")}")
      c.assembly.fpgaBoard.name
    }
    assert(checked.distinct.size >= 8, checked.distinct.mkString(", "))
  }

  test("a rate the clock cannot make is named, with the one it makes") {
    val c = Presets("max1000Sdram")
    val sys = c.resolvedSystems.head
    val fast = sys.copy(clkFreq = spinal.core.HertzNumber(3000000), plls = Seq.empty)
    assert(JopTopVerilog.baudCheck(fast).exists(_.contains("NOT achievable at 3 MHz")), JopTopVerilog.baudCheck(fast))
  }

  test("a system with no console has nothing to check") {
    val sys = Presets("max1000Sdram").resolvedSystems.head
    assert(JopTopVerilog.baudCheck(sys.copy(devices = Map.empty)).isEmpty)
  }
}
