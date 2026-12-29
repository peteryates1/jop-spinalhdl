// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.hw;

/** What the codes of the FPGA's sensor (Xadc; status item 238) mean, in whole numbers. */
public final class Sensors {

	private Sensors() {}

	/** Thousandths of a degree Celsius. The largest code, 4095, is within an int. */
	public static int milliCelsius(int code) {
		return (code * 503975 >> 12) - 273150;
	}

	/** Millivolts of a supply. */
	public static int milliVolts(int code) {
		return code * 3000 >> 12;
	}
}
