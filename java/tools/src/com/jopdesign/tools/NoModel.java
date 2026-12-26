// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

/** A device whose type names no model: it reads 0, and says so once, so that a
 *  program's wrong answer is not taken for the hardware's. */
class NoModel implements SimDevice {
	private final String device;
	private boolean said;

	NoModel(String device) {
		this.device = device;
	}

	public int read(int reg) {
		say();
		return 0;
	}

	public boolean write(int reg, int val) {
		say();
		return false;
	}

	private void say() {
		if (!said) System.out.println("JopSim has no model of " + device + ": it reads 0");
		said = true;
	}
}
