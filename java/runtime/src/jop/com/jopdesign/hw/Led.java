// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.hw;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * A light on the board. Each core has one of its own to switch, core 0 the board's first,
 * as far as there are enough: <code>Const.LEDS</code> says how many. Another of the board's
 * lights may blink by itself, once a second: that is the design, whatever the program does.
 */
public final class Led {

	private Led() {
	}

	/** Whether the core that this runs on has a light. */
	public static boolean has() {
		return Native.rd(Const.IO_CPU_ID) < Const.LEDS;
	}

	/** Switches the light of the core that this runs on. */
	public static void set(boolean on) {
		Native.wr(on ? 1 : 0, Const.IO_WD);
	}
}
