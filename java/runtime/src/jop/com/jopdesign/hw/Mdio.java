// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.hw;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * Hardware object for the MDIO PHY management controller (BmbMdio).
 *
 * IEEE 802.3 clause 22 MDIO for PHY register access. Also provides
 * PHY hardware reset control and Ethernet interrupt management.
 *
 * Fields map to sequential I/O registers at Const.IO_MDIO:
 *   +0  command      R: bit0=busy  W: bit0=go, bit1=write(1)/read(0)
 *   +1  data         R: read data[15:0]  W: write data[15:0]
 *   +2  address      W: regAddr[4:0], phyAddr[9:5]
 *   +3  phyReset     W: bit0=reset (active-high register, active-low output)
 *   +4  intControl   R: interrupt pending  W: interrupt enable mask
 */
public final class Mdio extends HardwareObject {

	// The handle make() builds: a whole handle, Const.HANDLE_SIZE words, as
	// this class's FIRST static ints (item 212; DeviceRegisterMapTest).
	private static int handle, handle1, handle2, handle3, handle4, handle5, handle6, handle7;

	// Command bits
	// The map is jop.io.MdioRegs, by way of Const (status item 211).
	public static final int CMD_GO    = Const.MDIO_CMD_GO;
	public static final int CMD_WRITE = Const.MDIO_CMD_WRITE;

	// Interrupt bits (addr 4)
	public static final int INT_ETH_RX   = Const.MDIO_INT_ETH_RX;
	public static final int INT_ETH_TX   = Const.MDIO_INT_ETH_TX;
	public static final int INT_MDIO     = Const.MDIO_INT_MDIO;

	// Singleton
	private static Mdio instance = null;

	/** null when this build has no Ethernet (MDIO) (Const.HAS_ETHERNET): its address is
	 *  then IO_ABSENT, which nothing answers (status item 121). */
	public static Mdio getInstance() {
		if (!Const.HAS_ETHERNET) return null;
		if (instance == null)
			instance = (Mdio) make(new Mdio(), Const.IO_MDIO, Native.rdIntMem(Const.RAM_CP));
		return instance;
	}

	// --- Hardware registers (sequential, volatile) ---

	/** +0: R=busy, W=go/write command */
	public volatile int command;
	/** +1: R=read data[15:0], W=write data[15:0] */
	public volatile int data;
	/** +2: W=regAddr[4:0] | (phyAddr[4:0] << 5) */
	public volatile int address;
	/** +3: W=PHY reset (bit0: 1=assert, 0=release) */
	public volatile int phyReset;
	/** +4: R=interrupt pending, W=interrupt enable mask */
	public volatile int intControl;

	// --- Convenience methods ---

	/** Return true if an MDIO operation is in progress. */
	public boolean isBusy() {
		return (command & Const.MDIO_STATUS_BUSY) != 0;
	}

	/** Wait for current MDIO operation to complete. */
	public void waitReady() {
		for (int i = 0; i < 100000; i++) {
			if (!isBusy()) return;
		}
	}

	/** Set PHY and register address for next operation. */
	public void setAddress(int phyAddr, int regAddr) {
		address = ((regAddr & Const.MDIO_ADDR_REG_MASK) << Const.MDIO_ADDR_REG_SHIFT)
			| ((phyAddr & Const.MDIO_ADDR_PHY_MASK) << Const.MDIO_ADDR_PHY_SHIFT);
	}

	/** Read a PHY register. Returns 16-bit value, or -1 on timeout. */
	public int read(int phyAddr, int regAddr) {
		setAddress(phyAddr, regAddr);
		command = CMD_GO;  // go=1, write=0
		for (int i = 0; i < 100000; i++) {
			if (!isBusy()) return (data >>> Const.MDIO_DATA_SHIFT) & Const.MDIO_DATA_MASK;
		}
		return -1;
	}

	/** Write a PHY register. Returns true on success. */
	public boolean write(int phyAddr, int regAddr, int value) {
		setAddress(phyAddr, regAddr);
		data = (value & Const.MDIO_DATA_MASK) << Const.MDIO_DATA_SHIFT;
		command = CMD_GO | CMD_WRITE;  // go=1, write=1
		for (int i = 0; i < 100000; i++) {
			if (!isBusy()) return true;
		}
		return false;
	}

	/** Assert PHY hardware reset. */
	public void assertReset() {
		phyReset = Const.MDIO_PHY_RESET_ASSERT;
	}

	/** Release PHY hardware reset. */
	public void releaseReset() {
		phyReset = 0;
	}
}
