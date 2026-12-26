// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

/**
 * A device's model in JopSim (status item 220, step 3.8). A device type names
 * its own (DeviceType.simModel), and the build writes SimDevices.java, which
 * makes one for each device the design has. So a component brings its model,
 * and JopSim knows no device by name.
 *
 * It has registers and no clock: what the hardware takes time over is done when
 * the write returns.
 */
public interface SimDevice {
	/** What a read of register reg gives, reg counting words from the device's address. */
	int read(int reg);

	/** Writes register reg. True if that raises the device's interrupt. */
	boolean write(int reg, int val);
}
