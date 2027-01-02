// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

import com.jopdesign.sys.Const;

/** The board's lights that a program has (jop.io.Leds): which are on is kept, and shown nowhere. */
class LedsSim implements SimDevice {
	private final int count;
	private int on;

	LedsSim(int count) {
		this.count = count;
	}

	public int read(int reg) {
		switch (reg) {
		case Const.LEDS_REG_ON:		return on;
		case Const.LEDS_REG_COUNT:	return count;
		default:					return 0;
		}
	}

	public boolean write(int reg, int val) {
		if (reg == Const.LEDS_REG_ON) on = val & -1 >>> 32 - count;
		return false;
	}
}
