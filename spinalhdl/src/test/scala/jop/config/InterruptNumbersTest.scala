// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

import jop.generate.ConstGenerator
import jop.io.DeviceTypes

/**
 * Every device's interrupt number reaches Java (status item 220): Const.java's
 * INT_ constants, for addInterruptHandler. Until 2026-12-26 only a device
 * described with RegIf had one, and JopCore's numbering was written nowhere.
 * JopCore wires by the same function (DeviceTypes.interruptNumbers).
 */
class InterruptNumbersTest extends AnyFunSuite {
  import DeviceType._

  /** Each constant, its device type, and which of the type's interrupts it is. */
  private val constants = Seq(
    ("INT_UART_RX", Uart, 0), ("INT_UART_TX", Uart, 1), ("INT_ETH", Ethernet, 0), ("INT_SD_SPI", SdSpi, 0),
    ("INT_SD", SdNative, 0), ("INT_VGA_DMA", VgaDma, 0), ("INT_VGA", VgaText, 0), ("INT_GPIO", Gpio, 0),
    ("INT_BUTTONS", Buttons, 0))

  private def ints(c: JopConfig): Map[String, Int] =
    """public static final int (\w+) = (-?\d+);""".r.findAllMatchIn(ConstGenerator.generate(c))
      .map(m => m.group(1) -> m.group(2).toInt).toMap

  test("every interrupt of every built-in type has a constant") {
    for (t <- DeviceRegistry.builtin.types)
      assert(constants.count(_._2 == t) == t.interruptCount, s"${t.key} has ${t.interruptCount} interrupts")
  }

  test("in every design, each is the number its device has in every core, or -1") {
    var present = 0
    for ((name, c) <- AllConfigs.named) {
      val k = ints(c)
      for ((constant, t, i) <- constants) {
        val numbers = for (s <- c.systems; cc <- s.coreConfigs; dev <- DeviceTypes.nameOf(cc.effectiveDevices, t))
          yield DeviceTypes.interruptNumbers(cc.effectiveDevices)(dev) + i
        if (numbers.isEmpty) assert(k(constant) == -1, s"$name: $constant")
        else {
          present += 1
          assert(numbers.forall(_ == k(constant)), s"$name: $constant is ${k(constant)}, the cores have $numbers")
          assert(k(constant) >= 1 && k(constant) < k("NUM_INTERRUPTS"), s"$name: $constant")
        }
      }
      val taken = constants.map(x => k(x._1)).filter(_ >= 0)
      assert(taken.distinct == taken, s"$name: two devices on one interrupt number")
    }
    assert(present > 100, s"only $present device interrupts in all the designs")
  }
}
