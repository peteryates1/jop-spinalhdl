// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

import com.jopdesign.sys.Const;

/**
 * The GPIO, modelled from the RTL (jop.io.Gpio; status item 220, step 3.3.4),
 * with nothing outside the pins: an undriven pin reads 0, as in
 * JopCoreTestHarness. GpioTest prints the same lines on both.
 *
 * What is NOT modelled: time. A pin's change is in IN and CHANGED at once,
 * where the RTL's reach them two and three cycles later.
 */
class GpioSim implements SimDevice {
	private final int mask;

	private int out, dir, changed, intEnable;
	private int pins;

	/** A GPIO of `width` pins. */
	GpioSim(int width) {
		mask = -1 >>> 32 - width;
	}

	public int read(int reg) {
		switch (reg) {
		case Const.GPIO_REG_OUT:		return out;
		case Const.GPIO_REG_DIR:		return dir;
		case Const.GPIO_REG_IN:			return pins;
		case Const.GPIO_REG_CHANGED:	return changed;
		case Const.GPIO_REG_INT_ENABLE:	return intEnable;
		default:						return 0;
		}
	}

	/** True if the write raises the GPIO's interrupt: a pulse per change on an
	 *  enabled pin, or on enabling a pin that has already changed. */
	public boolean write(int reg, int val) {
		val &= mask;
		int newlyEnabled = 0;
		switch (reg) {
		case Const.GPIO_REG_OUT:
			out = val;
			break;
		case Const.GPIO_REG_DIR:
			dir = val;
			break;
		case Const.GPIO_REG_CHANGED:
			changed &= ~val;
			break;
		case Const.GPIO_REG_INT_ENABLE:
			newlyEnabled = val & ~intEnable;
			intEnable = val;
			break;
		}
		int now = out & dir;
		int change = now ^ pins;
		pins = now;
		boolean raise = ((change & intEnable) | (changed & newlyEnabled)) != 0;
		changed |= change;
		return raise;
	}
}
