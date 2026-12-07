// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._

/**
 * Result of address allocation for one device.
 *
 * @param descriptor The original device descriptor
 * @param baseAddr   Assigned base address in I/O space (0x80-0xFF)
 */
case class AllocatedDevice(
  descriptor: IoDeviceDescriptor,
  baseAddr:   Int
) {
  /** Address-match predicate for this device (operates on 8-bit ioAddr) */
  def isSelected(ioAddr: UInt): Bool =
    ioAddr(7 downto descriptor.addrBits) === (baseAddr >> descriptor.addrBits)

  /** Extract sub-address for this device (width = addrBits) */
  def subAddr(ioAddr: UInt): UInt =
    ioAddr(descriptor.addrBits - 1 downto 0)
}

/**
 * I/O address allocator for JOP's pluggable device system.
 *
 * JOP I/O addresses are the low byte of negative word addresses,
 * giving range 0x80-0xFF (128 addresses, accessed via bipush -128..-1).
 *
 * Fixed devices (Sys, Uart) are placed first. Remaining devices
 * are packed downward from 0xED, largest first, respecting alignment.
 */
object IoAddressAllocator {

  /** Allocate I/O addresses for all descriptors.
   *
   *  @param descriptors All device descriptors (fixed + auto)
   *  @return Allocated devices with assigned base addresses
   *  @throws IllegalArgumentException if allocation fails (overlap or out of space)
   */
  def allocate(descriptors: Seq[IoDeviceDescriptor]): Seq[AllocatedDevice] = {
    val (fixed, auto) = descriptors.partition(_.fixedBase.isDefined)

    // Track occupied addresses (128 slots: 0x80-0xFF)
    val occupied = Array.fill(128)(false)

    // Mark a range as occupied
    def markRange(base: Int, size: Int): Unit = {
      for (i <- 0 until size) {
        val idx = base - 0x80 + i
        require(idx >= 0 && idx < 128,
          s"Address ${base + i} (0x${(base + i).toHexString}) out of I/O range 0x80-0xFF")
        require(!occupied(idx),
          s"Address ${base + i} (0x${(base + i).toHexString}) already occupied")
        occupied(idx) = true
      }
    }

    // Place fixed devices
    val fixedAllocated = fixed.map { d =>
      val base = d.fixedBase.get
      markRange(base, d.size)
      AllocatedDevice(d, base)
    }

    // Reserve the memory-controller zero-fill DMA registers
    // (JopIoSpace.ZERO_BASE = 0xEC-0xED). These are decoded by
    // BmbMemoryController, not an I/O slave, so they are not in `descriptors`;
    // reserve them here so no auto device is placed on top of them.
    markRange(0xEC, 2)

    // Reserve the card-table registers (JopIoSpace.CARD_BASE = 0xE0-0xE7),
    // decoded in JopCore. Only used when hasCardTable, but reserve unconditionally
    // so the address map is stable across configs.
    markRange(0xE0, 8)

    // Sort auto devices by size (largest first for best packing)
    val sortedAuto = auto.sortBy(-_.size)

    // Allocate auto devices packing downward from 0xED
    val autoAllocated = sortedAuto.map { d =>
      val alignment = d.size  // 2^addrBits alignment
      // Scan downward from 0xED to find first aligned slot that fits
      // (0xE0-0xE1 = boot device, 0xF0-0xFF = Sys)
      val candidates = (0xED to 0x80 by -1).filter(addr =>
        (addr & (alignment - 1)) == 0 &&  // aligned
        addr + d.size - 1 <= 0xED &&       // fits below boot region
        (0 until d.size).forall(i => !occupied(addr - 0x80 + i))  // not occupied
      )
      require(candidates.nonEmpty,
        s"Cannot allocate ${d.size} addresses for device '${d.name}' — I/O space full")
      val base = candidates.head
      markRange(base, d.size)
      AllocatedDevice(d, base)
    }

    fixedAllocated ++ autoAllocated
  }

  /** Print allocation map for debugging */
  def printAllocation(devices: Seq[AllocatedDevice]): Unit = {
    println("=== JOP I/O Address Allocation ===")
    devices.sortBy(_.baseAddr).foreach { ad =>
      val end = ad.baseAddr + ad.descriptor.size - 1
      val fixed = if (ad.descriptor.fixedBase.isDefined) " (fixed)" else " (auto)"
      println(f"  0x${ad.baseAddr}%02X-0x${end}%02X  ${ad.descriptor.name}%-16s  ${ad.descriptor.size}%2d addrs$fixed")
    }
    println("==================================")
  }
}
