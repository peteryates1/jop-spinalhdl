// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.hw.Gpio;
import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * Two GPIOs in one design (status item 220, step 3.8): the preset
 * ep4cgx150TwoGpio, on the DB_FPGA V4's display and its LEDs. One driver class,
 * two devices, and nothing done to one is seen on the other.
 *
 * As in GpioTest, nothing need be connected, every line is a decision, and the
 * verdict carries the number of checks. It needs that preset: another build has
 * no Const.IO_LEDS.
 */
public class TwoGpioTest {

	static final int SPIN = 2000;

	static Gpio display;
	static Gpio leds;
	static int checks;
	static boolean allOk = true;

	static volatile int displayRuns;
	static volatile int ledRuns;

	static class DisplayHandler implements Runnable {
		public void run() {
			display.changed = display.changed;
			displayRuns++;
		}
	}

	static class LedHandler implements Runnable {
		public void run() {
			leds.changed = leds.changed;
			ledRuns++;
		}
	}

	static void judge(String what, boolean ok) {
		++checks;
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	static void wrInt(int n) {
		if (n >= 10) wrInt(n / 10);
		JVMHelp.wr('0' + n % 10);
	}

	static void settle() {
		for (int i = 0; i < SPIN; ++i) ;
	}

	/** Each device holds a pattern of its own, on its registers and its pins. */
	static boolean apart(int d, int l) {
		display.out = d;
		leds.out = l;
		d &= Const.GPIO_OUT_PINS_MASK;
		l &= Const.LEDS_OUT_PINS_MASK;
		return display.out == d && leds.out == l && display.in == d && leds.in == l;
	}

	public static void main(String[] args) {

		JVMHelp.wr("TwoGpioTest\n");
		display = Gpio.getInstance(Const.IO_GPIO);
		leds = Gpio.getInstance(Const.IO_LEDS);
		if (display == null || leds == null) {
			JVMHelp.wr("TWOGPIO FAIL: a device is missing\n");
			return;
		}
		judge("two objects, the first the type's own",
			display != leds && display == Gpio.getInstance() && leds == Gpio.getInstance(Const.IO_LEDS));
		judge("no object at an address with no GPIO", Gpio.getInstance(Const.IO_LEDS + 1) == null);

		display.out = -1;
		leds.out = -1;
		judge("each as wide as its pins",
			display.out == Const.GPIO_OUT_PINS_MASK && leds.out == Const.LEDS_OUT_PINS_MASK);

		display.dir = Const.GPIO_OUT_PINS_MASK;
		judge("one's direction is not the other's", leds.dir == 0);
		leds.dir = Const.LEDS_OUT_PINS_MASK;

		boolean ok = true;
		int r = 0x12345678;
		for (int i = 0; i < 1000; ++i) {
			r ^= r << 13;
			r ^= r >>> 17;
			r ^= r << 5;
			ok &= apart(r, ~(r >>> 11));
		}
		judge("1000 patterns, apart", ok);

		// A hardware object's handle is in its driver's statics, one for each.
		GC.gc();
		judge("and after a collection", apart(0x2a5, 0x15) && apart(0x55a, 0x0a));

		display.out = 0;
		leds.out = 0;
		settle();
		display.changed = -1;
		leds.changed = -1;

		JVMHelp.addInterruptHandler(Const.INT_GPIO, new DisplayHandler());
		JVMHelp.addInterruptHandler(Const.INT_LEDS, new LedHandler());
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1 << Const.INT_GPIO | 1 << Const.INT_LEDS, Const.IO_INTMASK);
		Native.wr(1, Const.IO_INT_ENA);
		display.intEnable = 1;
		leds.intEnable = 1;

		display.out = 1;
		settle();
		judge("the display's interrupt is its own", displayRuns == 1 && ledRuns == 0);
		leds.out = 1;
		settle();
		judge("the LEDs' is theirs", displayRuns == 1 && ledRuns == 1);
		display.out = 0;
		leds.out = 0;
		settle();
		judge("and together, both", displayRuns == 2 && ledRuns == 2);

		Native.wr(0, Const.IO_INT_ENA);
		display.intEnable = 0;
		leds.intEnable = 0;
		display.dir = 0;
		leds.dir = 0;

		JVMHelp.wr(allOk ? "TWOGPIO OK " : "TWOGPIO FAIL ");
		wrInt(checks);
		JVMHelp.wr(" checks\n");
	}
}
