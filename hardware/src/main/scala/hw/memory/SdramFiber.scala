// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.memory

import spinal.core._
import spinal.core.fiber.Fiber
import spinal.lib._
import spinal.lib.bus.tilelink
import spinal.lib.system.tag.PMA

import hw.SystemAssembly

/**
 * A board's SDR SDRAM in a TileLink system (status item 220, step 3.6): a node to
 * place on a bus, as main memory that programs run from.
 *
 *   val sdram = new SdramFiber(assembly)
 *   sdram.up at 0x80000000L of mainBus
 *
 * Its size, its controller and whether it can mask bytes are the board's
 * (TilelinkSdram.on). The system connects `thread.memory.io.sdram` to the pins
 * (BoardPins.sdram).
 */
class SdramFiber(val assembly: SystemAssembly) extends Area {
  val chip = TilelinkSdram.chipOf(assembly)
  val up = tilelink.fabric.Node.up()
  up.addTag(PMA.MAIN)
  up.addTag(PMA.EXECUTABLE)

  val thread = Fiber build new Area {
    up.m2s.supported.load(up.m2s.proposed.intersect(tilelink.M2sTransfers.allGetPut)
      .copy(addressWidth = log2Up(chip.sizeBytes), dataWidth = 32))
    up.s2m.none()
    val memory = TilelinkSdram.on(up.bus.p, assembly)
    memory.io.bus << up.bus
  }
}
