// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

import com.jopdesign.sys.Const;

/**
 * The FPGA's temperature and voltage sensor (status item 238), as an RTL simulation
 * without one has it (jop.io.Xadc.nominal): 45 C, each supply as it should be, no alarm.
 */
class XadcSim implements SimDevice {
	private static final int C45 = code((45 + 273.15) / 503.975);
	private static final int V1_0 = code(1.0 / 3);
	private static final int V1_8 = code(1.8 / 3);

	private static int code(double part) {
		return (int) (part * 4096);
	}

	public int read(int reg) {
		switch (reg) {
		case Const.XADC_REG_TEMPERATURE:
		case Const.XADC_REG_TEMPERATURE_MAX:	return C45;
		case Const.XADC_REG_VCCINT:
		case Const.XADC_REG_VCCINT_MIN:
		case Const.XADC_REG_VCCBRAM:
		case Const.XADC_REG_VCCBRAM_MIN:		return V1_0;
		case Const.XADC_REG_VCCAUX:
		case Const.XADC_REG_VCCAUX_MIN:			return V1_8;
		case Const.XADC_REG_STATUS:				return Const.XADC_STATUS_READY;
		default:								return 0;
		}
	}

	/** Every register is read-only, and there is no interrupt. */
	public boolean write(int reg, int val) {
		return false;
	}
}
