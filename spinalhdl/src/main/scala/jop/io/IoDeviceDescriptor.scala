// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import jop.config.JopCoreConfig
import jop.memory.JopIoSpace

/**
 * Descriptor for a pluggable JOP I/O device.
 *
 * Devices declare their size (addrBits) and optional fixed address.
 * The IoAddressAllocator assigns base addresses at generation time.
 *
 * @param name           Unique device name (used as key in ioDevices map)
 * @param addrBits       Sub-address width: device occupies 2^addrBits addresses (1-4,
 *                       or 1-7 in the wide window)
 * @param interruptCount Number of interrupt outputs to Sys
 * @param fixedBase      Fixed base address in I/O space (e.g. Some(0x80) for Sys),
 *                       or None for auto-allocation
 * @param perCore        True = each core gets its own instance (default)
 * @param shared         Reserved for future shared-bus devices
 * @param registerNames  (subAddr, name) pairs for Const.java generation
 * @param wide           Placed in the wide window, not the core's page (item 220)
 * @param factory        Creates a device instance given the core config
 */
case class IoDeviceDescriptor(
  name:           String,
  addrBits:       Int,
  interruptCount: Int = 0,
  fixedBase:      Option[Int] = None,
  perCore:        Boolean = true,
  shared:         Boolean = false,
  registerNames:  Seq[(Int, String)] = Seq.empty,
  wide:           Boolean = false,
  factory:        JopCoreConfig => Component with HasBusIo
) {
  /** The core's page has room for 16 words a device; the wide window's limit is
    * the block an absent wide device is given (JopIoSpace.ABSENT_WIDE_SIZE). */
  private def maxAddrBits: Int = if (wide) log2Up(JopIoSpace.ABSENT_WIDE_SIZE) else 4
  require(addrBits >= 1 && addrBits <= maxAddrBits,
    s"addrBits must be 1-$maxAddrBits, got $addrBits for device '$name'")
  require(!wide || fixedBase.isEmpty, s"device '$name' is in the wide window, which has no fixed places")
  require(fixedBase.forall(b => (b & ((1 << addrBits) - 1)) == 0),
    s"fixedBase must be aligned to 2^$addrBits for device '$name'")

  /** Number of addresses this device occupies */
  def size: Int = 1 << addrBits
}
