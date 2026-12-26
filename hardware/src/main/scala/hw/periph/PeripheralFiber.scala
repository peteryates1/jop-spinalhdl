// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import spinal.core._
import spinal.core.fiber.Fiber
import spinal.lib._
import spinal.lib.bus.amba3.apb.Apb3
import spinal.lib.bus.tilelink
import spinal.lib.misc.InterruptNode

/**
 * A RegIf peripheral in a TileLink system (status item 220, step 3.6): a node to
 * place on a bus, and an interrupt to connect to a controller.
 *
 *   val uart = new PeripheralFiber(new Uart(Apb3RegisterBus, 16, divider))(_.levelInterrupt)
 *   uart.node at 0x10001000 of bus32
 *   plic.mapUpInterrupt(1, uart.interrupt)
 *
 * The peripheral takes its window's size from its registers, so the address map
 * is the system's `at` lines and nothing else. A write is a whole word: it
 * tells the fabric that it supports no less. A byte load reads its byte of the
 * register.
 *
 * @param make  the peripheral, on APB3; RegIf has no TileLink adapter in
 *              SpinalHDL 1.12.2
 * @param level its interrupt as a LEVEL, which a RISC-V PLIC takes; read inside
 *              the peripheral, so it may be logic made for the purpose
 */
class PeripheralFiber[C <: Component with RegisterDevice with RegisterPort[Apb3]](make: => C)(level: C => Bool) extends Area {
  val node = tilelink.fabric.Node.slave()
  val interrupt = InterruptNode.master()

  val logic = Fiber build new Area {
    val device = make
    node.m2s.supported.load(tilelink.SlaveFactory.getSupported(
      addressWidth = log2Up(device.registerWords) + 2, dataWidth = 32, allowBurst = false, node.m2s.proposed))
    node.s2m.none()

    val bridge = new tilelink.Apb3Bridge(node.bus.p.node)
    bridge.io.up << node.bus
    device.ioBus << bridge.io.down
    // RegIf compares the whole byte address, and a byte load's has its lane in
    // the low two bits: without this it read 0 from every lane but the first.
    device.ioBus.PADDR(1 downto 0) := 0

    interrupt.flag := device.rework {
      val request = out(Bool()).setName("interruptLevel")
      request := level(device)
      request
    }
  }
}
