// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.hw.Sensors;
import com.jopdesign.hw.Timer;
import com.jopdesign.hw.Xadc;
import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;

/**
 * The FPGA's own temperature and supply voltages, through the generated driver
 * (status item 238). JopSim and the RTL simulation have fixed readings, and a
 * board its own: each line up to the verdict is a decision, so all three print
 * the same. The readings follow it, for whoever is at the board.
 *
 *   make -C java JOP_PRESET=xc7k325tDdr3 tools runtime
 *   make -C java/apps/Small JOP_PRESET=xc7k325tDdr3 APP_NAME=XadcTest
 */
public class XadcTest {

	static int checks;
	static boolean allOk = true;

	static void judge(String what, boolean ok) {
		++checks;
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	static void wrInt(int n) {
		if (n < 0) { JVMHelp.wr('-'); n = -n; }
		if (n >= 10) wrInt(n / 10);
		JVMHelp.wr('0' + n % 10);
	}

	static void show(String what, int milli, String unit) {
		JVMHelp.wr(what);
		if (milli < 0) { JVMHelp.wr('-'); milli = -milli; }
		wrInt(milli / 1000);
		JVMHelp.wr('.');
		JVMHelp.wr('0' + milli / 100 % 10);
		JVMHelp.wr('0' + milli / 10 % 10);
		JVMHelp.wr(unit);
	}

	static boolean near(int code, int want) {
		int mv = Sensors.milliVolts(code);
		return mv > want - want / 20 && mv < want + want / 20;
	}

	/** Long enough for the reader to have been round all nine registers (9 us): a
	 *  highest or lowest read after it has seen the value read before it. */
	static void round() {
		int end = Timer.getTimeoutMs(1);
		while (!Timer.timeout(end)) ;
	}

	public static void main(String[] args) {

		JVMHelp.wr("XadcTest\n");

		// UG480's own points, and the ends of the range.
		judge("125 C is its code", Math.abs(Sensors.milliCelsius(0xCA3) - 125000) < 130);
		judge("the ends of the range", Sensors.milliCelsius(0) == -273150
			&& Sensors.milliCelsius(4095) == 230701 && Sensors.milliVolts(4095) == 2999);

		Xadc x = Xadc.getInstance();
		if (x == null) {
			JVMHelp.wr("XADC FAIL: this build has none\n");
			return;
		}

		for (int i = 0; i < 10000 && (x.status & Const.XADC_STATUS_READY) == 0; ++i) ;
		judge("every value is read", (x.status & Const.XADC_STATUS_READY) != 0);

		int now = x.temperature, vint = x.vccint, vaux = x.vccaux, vram = x.vccbram;
		round();
		int t = Sensors.milliCelsius(now);
		judge("the temperature is a chip's at work", t > 5000 && t < 85000);
		judge("the highest is no lower", x.temperatureMax >= now);
		judge("VCCINT is 1.0 V", near(vint, 1000) && x.vccintMin <= vint);
		judge("VCCAUX is 1.8 V", near(vaux, 1800) && x.vccauxMin <= vaux);
		judge("VCCBRAM is 1.0 V", near(vram, 1000) && x.vccbramMin <= vram);
		judge("no alarm", x.status == Const.XADC_STATUS_READY);

		// Read-only: a write leaves the reading a reading.
		x.temperature = 0;
		x.status = -1;
		judge("a write changes nothing", Sensors.milliCelsius(x.temperature) > 5000
			&& x.status == Const.XADC_STATUS_READY);

		JVMHelp.wr(allOk ? "XADC OK " : "XADC FAIL ");
		wrInt(checks);
		JVMHelp.wr(" checks\n");

		show("temperature ", Sensors.milliCelsius(x.temperature), " C, highest ");
		show("", Sensors.milliCelsius(x.temperatureMax), " C\n");
		show("VCCINT ", Sensors.milliVolts(x.vccint), " V, lowest ");
		show("", Sensors.milliVolts(x.vccintMin), " V\n");
		show("VCCAUX ", Sensors.milliVolts(x.vccaux), " V, lowest ");
		show("", Sensors.milliVolts(x.vccauxMin), " V\n");
		show("VCCBRAM ", Sensors.milliVolts(x.vccbram), " V, lowest ");
		show("", Sensors.milliVolts(x.vccbramMin), " V\n");
	}
}
