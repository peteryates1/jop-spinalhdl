// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package example;

import com.jopdesign.sys.Const;
import com.jopdesign.tools.SimDevice;

/** Popcount in JopSim. */
public class PopcountSim implements SimDevice {
	private int value;

	public int read(int reg) {
		return reg == Const.POPCOUNT_REG_VALUE ? value : Integer.bitCount(value);
	}

	public boolean write(int reg, int val) {
		if (reg == Const.POPCOUNT_REG_VALUE) value = val;
		return false;
	}
}
