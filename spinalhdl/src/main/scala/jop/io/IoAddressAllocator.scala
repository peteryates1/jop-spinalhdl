// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import jop.config.{DeviceInstance, JopCoreConfig}
import jop.memory.JopIoSpace

/**
 * Result of address allocation for one device.
 *
 * @param descriptor The original device descriptor
 * @param baseAddr   Assigned base address in I/O space: 0x80-0xFF in the core's
 *                   page, 0x8000-0xFEFF in the wide window (JopIoSpace)
 */
case class AllocatedDevice(
  descriptor: IoDeviceDescriptor,
  baseAddr:   Int
) {
  /** Address-match predicate for this device, on the whole ioAddr. A device in
    * the wide window compares all of it. */
  def isSelected(ioAddr: UInt): Bool =
    if (JopIoSpace.isWide(baseAddr)) {
      require(ioAddr.getWidth == 16, s"'${descriptor.name}' is in the wide window, and this core decodes ${ioAddr.getWidth} bits")
      ioAddr(15 downto descriptor.addrBits) === (baseAddr >> descriptor.addrBits)
    } else JopIoSpace.inCorePage(ioAddr, ioAddr(7 downto descriptor.addrBits) === (baseAddr >> descriptor.addrBits))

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
 *
 * A generic device (`wide`; status item 220, step 3.4) is packed the same way
 * from the top of the wide window, -257, so it takes nothing from the core's
 * page and moves no device there.
 */
object IoAddressAllocator {

  /** Allocate I/O addresses for all descriptors.
   *
   *  @param descriptors All device descriptors (fixed + auto)
   *  @return Allocated devices with assigned base addresses
   *  @throws IllegalArgumentException if allocation fails (overlap or out of space)
   */
  def allocate(descriptors: Seq[IoDeviceDescriptor]): Seq[AllocatedDevice] = {
    val (wide, corePage) = descriptors.partition(_.wide)
    val (fixed, auto) = corePage.partition(_.fixedBase.isDefined)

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

    // Reserve the absent block (JopIoSpace.ABSENT_BASE, status item 121):
    // Const.java points every device a build lacks here, so nothing may be.
    markRange(jop.memory.JopIoSpace.ABSENT_BASE, jop.memory.JopIoSpace.ABSENT_SIZE)

    // Sort auto devices by size (largest first for best packing), then by
    // NAME. The order used to be the device Map's, which is hash order past
    // four entries, so two same-size devices could swap places between two
    // runs over different sets (status item 122). No fixed order reproduces
    // every preset's old map; this one moves only xc7a100tDbFull's SD Native
    // and VGA text controllers (0xB0 <-> 0xC0).
    val sortedAuto = auto.sortBy(d => (-d.size, d.name))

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

    // The wide window, from its top down. Largest first, so each base is a
    // multiple of its size with no search: the sizes are powers of two.
    val wideSorted = wide.sortBy(d => (-d.size, d.name))
    val wideEnds = wideSorted.scanLeft(JopIoSpace.WIDE_TOP + 1)(_ - _.size)
    require(wideEnds.last >= JopIoSpace.WIDE_BASE, s"the wide I/O window is full: ${wide.map(_.name).mkString(", ")}")
    val wideAllocated = wideSorted.zip(wideEnds.tail).map { case (d, base) => AllocatedDevice(d, base) }

    fixedAllocated ++ autoAllocated ++ wideAllocated
  }

  /**
   * ONE ALLOCATION FOR THE WHOLE BUILD -- status item 122.
   *
   * Every system's devices, allocated together: name -> base address. Each
   * system's boot device sits at the fixed boot address, so the boot devices
   * share that one slot here. JopConfig.builtCoreConfig hands this to every
   * core (`JopCoreConfig.ioBases`), and ConstGenerator writes Const.java from
   * it, so the RTL and the software cannot place a device differently. They
   * used to allocate separately -- each core over its own devices,
   * Const.java over the union -- and agreed only while every system had the
   * same devices.
   */
  def addressMap(systems: Seq[Map[String, DeviceInstance]]): Map[String, Int] = {
    val boots = systems.flatMap(DeviceTypes.bootDeviceName(_)).toSet
    val all = systems.flatten
    for ((name, insts) <- all.groupBy(_._1); types = insts.map(_._2.deviceType).distinct)
      require(types.size == 1, s"device '$name' is a ${types.mkString(" in one system and a ")} in another")
    val others = all.toMap -- boots
    val bootSlot = boots.headOption.map(b => b -> all.toMap.apply(b)).toMap
    val placed = allocate(DeviceTypes.toDescriptorsForAllocation(others ++ bootSlot, bootSlot.keys.headOption))
      .map(ad => ad.descriptor.name -> ad.baseAddr).toMap
    placed ++ boots.map(_ -> jop.memory.JopIoSpace.UART_BASE)
  }

  /** Where a core's devices sit: name -> base address. A built core takes them
    * from the build's one allocation (`ioBases`); a core built alone, as the
    * test harnesses build one, allocates over its own devices. */
  def placement(cc: JopCoreConfig): Map[String, Int] = {
    val devs = cc.effectiveDevices
    if (cc.ioBases.isEmpty) addressMap(Seq(devs))
    else {
      val boot = DeviceTypes.bootDeviceName(devs)
      devs.keys.map { n =>
        n -> (if (boot.contains(n)) jop.memory.JopIoSpace.UART_BASE
              else cc.ioBases.getOrElse(n, throw new IllegalArgumentException(
                s"device '$n' is not in the build's I/O allocation (${cc.ioBases.keys.mkString(", ")})")))
      }.toMap
    }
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
