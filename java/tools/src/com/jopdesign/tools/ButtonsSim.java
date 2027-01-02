// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

import com.jopdesign.sys.Const;

/** The board's buttons (jop.io.Buttons), which nobody presses here. */
class ButtonsSim implements SimDevice {
	private final int count;
	private int intEnable;

	ButtonsSim(int count) {
		this.count = count;
	}

	public int read(int reg) {
		switch (reg) {
		case Const.BUTTONS_REG_INT_ENABLE:	return intEnable;
		case Const.BUTTONS_REG_COUNT:		return count;
		default:							return 0;
		}
	}

	public boolean write(int reg, int val) {
		if (reg == Const.BUTTONS_REG_INT_ENABLE) intEnable = val & -1 >>> 32 - count;
		return false;
	}
}
