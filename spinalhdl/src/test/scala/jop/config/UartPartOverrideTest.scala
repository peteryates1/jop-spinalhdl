// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import hw._
import jop.generate.XdcGenerator
import jop.system.JopTopVerilog

/**
 * `uart=<part>` moves a build's console onto another UART the assembly wires
 * (status item 105).
 *
 * The override checked the part against the FPGA board's devices only, so
 * `wukongDualIndependent uart=J11_UART` was refused although the pin resolver
 * finds J11_UART on the assembly's second board. Since 2026-10-10 it searched
 * every board -- but for a part NAME, which is a weaker question than the one
 * the constraints ask: does this part's TXD and RXD reach FPGA balls? An LED
 * passed. And on a two-system design it moved BOTH systems' consoles onto the
 * one part, two UARTs driving one pair of balls, with no complaint.
 *
 * So the check is now the pin resolver's own: the part must resolve, through
 * the assembly, to every signal the UART takes; `uart=<system>:<part>` moves
 * one system's console; and no two systems may end up on the same balls.
 */
class UartPartOverrideTest extends AnyFunSuite {

  private def dual(arg: String): JopConfig =
    JopTopVerilog.resolvePreset("wukongDualIndependent", Array("wukongDualIndependent", arg))

  private def uartPart(c: JopConfig, system: String): Option[String] =
    c.systems.find(_.name == system).get.devices.values
      .find(_.deviceType == DeviceType.Uart).flatMap(_.devicePart)

  private def refused(body: => Any): String =
    intercept[IllegalArgumentException](body).getMessage

  test("a UART on the assembly's second board is accepted, and its pins resolve") {
    // J11_UART is on the J11 adapter board, not on the Wukong.
    assert(!Board.named("qmtech-wukong-xc7a100t").devices.exists(_.part == "J11_UART"))
    val base = Presets("wukongDdr3").copy(assembly = SystemAssembly.named("wukong-xc7a100t-dual"))
    val c = UartPartOverride(base, "J11_UART")
    assert(uartPart(c, c.system.name).contains("J11_UART"))
    val xdc = XdcGenerator.generate(c)
    assert(xdc.contains("PACKAGE_PIN A5 [get_ports {ser_txd}]"), xdc)
    assert(xdc.contains("PACKAGE_PIN A4 [get_ports {ser_rxd}]"), xdc)
  }

  test("a UART on the second board is found whichever order the boards are listed in") {
    val a = SystemAssembly.named("wukong-xc7a100t-dual")
    val base = Presets("wukongDdr3").copy(assembly = a.copy(boards = a.boards.reverse))
    assert(!base.assembly.boards.head.hasFpga)
    assert(uartPart(UartPartOverride(base, "J11_UART"), base.system.name).contains("J11_UART"))
  }

  test("a part whose TXD and RXD do not reach the FPGA is refused, even one the board carries") {
    // The Wukong carries an LED and an SDRAM: real parts, and not UARTs.
    for (part <- Seq("LED", "W9825G6JH6")) {
      assert(Presets("wukongDdr3").assembly.allDevices.exists(_.part == part), part)
      val m = refused(UartPartOverride(Presets("wukongDdr3"), part))
      assert(m.contains(part) && m.contains("CH340N"), m)
    }
    assert(refused(UartPartOverride(Presets("wukongDdr3"), "NO_SUCH_PART")).contains("NO_SUCH_PART"))
  }

  test("uart=<system>:<part> moves one system's console and leaves the other's") {
    val c = dual("uart=ddr3:CH340N")
    assert(uartPart(c, "ddr3").contains("CH340N"))
    assert(uartPart(c, "sdr").contains("J11_UART"))
    // The second board's part, named for the system already on it: accepted.
    assert(uartPart(dual("uart=sdr:J11_UART"), "sdr").contains("J11_UART"))
  }

  test("a bare part that would put both systems' consoles on one pair of balls is refused") {
    val m = refused(dual("uart=J11_UART"))
    assert(m.contains("ddr3") && m.contains("sdr") && m.contains("<system>:<part>"), m)
  }

  test("a system moved onto the other system's balls is refused, though the part names differ") {
    // PICO_UART0 reaches A5/A4 through the Wukong's J11 header: the balls
    // the sdr system's J11_UART already drives.
    val m = refused(dual("uart=ddr3:PICO_UART0"))
    assert(m.contains("A5") || m.contains("A4"), m)
  }

  test("a system the design does not have is refused") {
    val m = refused(dual("uart=nosuch:CH340N"))
    assert(m.contains("nosuch") && m.contains("ddr3") && m.contains("sdr"), m)
  }
}
