// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.hw.Gpio;
import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * The GPIO, through its generated driver (status item 220, step 3.3.4): JOP's
 * first device described with RegIf.
 *
 * NOTHING NEED BE CONNECTED. IN reads the pads, so each pin this drives comes
 * back through its own output and input buffers. Only driven pins are judged:
 * on a board an undriven one floats.
 *
 * Every line is a decision, never a time, so JopSim and the RTL must print the
 * same (.github/scripts/jopsim-differential.sh), and a board the same again.
 * The verdict carries the number of checks: one taken out fails the
 * comparison with the expected text.
 *
 *   make -C java JOP_PRESET=ep4cgx150Gpio tools runtime
 *   make -C java/apps/Small JOP_PRESET=ep4cgx150Gpio APP_NAME=GpioTest
 */
public class GpioTest {

	static final int PINS = Const.GPIO_OUT_PINS_MASK;
	static final int SPIN = 2000;

	static Gpio gpio;
	static int checks;
	static boolean allOk = true;

	static volatile int runs;
	static volatile int seen;

	/** Takes what changed and clears exactly that, so a change that lands
	 *  after the read is kept for the next interrupt. */
	static class Handler implements Runnable {
		public void run() {
			int c = gpio.changed;
			gpio.changed = c;
			seen |= c;
			runs++;
		}
	}

	static void judge(String what, boolean ok) {
		++checks;
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	static void judge(String what, int n, boolean ok) {
		JVMHelp.wr(what);
		wrInt(n);
		judge("", ok);
	}

	static void wrInt(int n) {
		if (n >= 10) wrInt(n / 10);
		JVMHelp.wr('0' + n % 10);
	}

	/** Did the handler run `times` more than `before`, and no more? */
	static boolean ranTo(int before, int times) {
		for (int i = 0; i < SPIN && runs - before < times; ++i) ;
		for (int i = 0; i < SPIN / 10; ++i) ;
		return runs - before == times;
	}

	public static void main(String[] args) {

		JVMHelp.wr("GpioTest\n");
		gpio = Gpio.getInstance();
		if (gpio == null) {
			JVMHelp.wr("GPIO FAIL: this build has none\n");
			return;
		}

		judge("nothing driven after reset", gpio.dir == 0 && gpio.intEnable == 0);

		// Registers read back as written, and have no bits past the pins.
		gpio.out = -1;
		gpio.intEnable = -1;
		judge("no bits past the pins", gpio.out == PINS && gpio.intEnable == PINS);
		gpio.intEnable = 0;
		gpio.out = 0;

		// Each pin on its own, high among low and low among high. A crossed,
		// stuck or shorted pin shows here.
		gpio.dir = PINS;
		for (int i = 0; (PINS >>> i) != 0; ++i) {
			int bit = 1 << i;
			gpio.out = bit;
			boolean high = gpio.in == bit;
			gpio.out = PINS & ~bit;
			boolean low = gpio.in == (PINS & ~bit);
			judge("pin ", i, high && low);
		}

		// Direction, pin by pin: a pin left as an input follows nothing the
		// GPIO drives. (What it reads is the board's, so it is not judged.)
		boolean ok = true;
		gpio.out = PINS;
		for (int i = 0; (PINS >>> i) != 0; ++i) {
			int bit = 1 << i;
			gpio.dir = PINS & ~bit;
			ok &= gpio.dir == (PINS & ~bit) && (gpio.in | bit) == PINS;
			gpio.dir = PINS;
			ok &= gpio.in == PINS;
		}
		judge("direction is per pin", ok);

		// Patterns.
		int bad = 0;
		int r = 0x12345678;
		for (int i = 0; i < 1000; ++i) {
			r ^= r << 13;
			r ^= r >>> 17;
			r ^= r << 5;
			gpio.out = r;
			if (gpio.in != (r & PINS) || gpio.out != (r & PINS)) ++bad;
		}
		judge("1000 patterns", bad == 0);

		// CHANGED: only what changed, either way, until a one is written to it.
		gpio.out = 0x001;
		spin();
		gpio.changed = PINS;
		judge("changed clears", gpio.changed == 0);
		gpio.out = 0x006;				// pin 0 falls, 1 and 2 rise
		spin();
		judge("changed holds a rise and a fall", gpio.changed == 0x007);
		gpio.out = 0x001;				// and back
		spin();
		gpio.changed = 0x002;
		judge("changed clears only the ones written", gpio.changed == 0x005);
		gpio.changed = PINS;

		// The interrupt, at the number Const.java gives it.
		JVMHelp.addInterruptHandler(Const.INT_GPIO, new Handler());
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1 << Const.INT_GPIO, Const.IO_INTMASK);	// and not the UART's
		Native.wr(1, Const.IO_INT_ENA);

		int before = runs;
		gpio.out = 0;
		judge("no interrupt from a pin not enabled", ranTo(before, 0) && gpio.changed == 0x001);
		gpio.changed = PINS;

		gpio.intEnable = 0x003;
		before = runs;
		gpio.out = 0x001;
		judge("an enabled pin's rise interrupts once", ranTo(before, 1) && seen == 0x001);
		seen = 0;
		before = runs;
		gpio.out = 0x000;
		judge("and its fall", ranTo(before, 1) && seen == 0x001);
		seen = 0;
		before = runs;
		gpio.out = 0x006;				// 1 enabled, 2 not
		judge("the handler sees every pin that changed", ranTo(before, 1) && seen == 0x006);

		ok = true;
		for (int i = 0; i < 100; ++i) {
			before = runs;
			gpio.out = 0x001;
			ok &= ranTo(before, 1);
			gpio.out = 0x000;
			ok &= ranTo(before, 2);
		}
		judge("200 changes, 200 interrupts", ok);

		// A change while it is off, then on: held in CHANGED, and it interrupts.
		gpio.intEnable = 0;
		gpio.out = 0;
		spin();
		gpio.changed = PINS;
		gpio.out = 0x001;
		spin();
		before = runs;
		gpio.intEnable = 0x001;
		judge("enabling a pin that has changed interrupts", ranTo(before, 1));

		Native.wr(0, Const.IO_INT_ENA);
		gpio.intEnable = 0;
		gpio.dir = 0;

		JVMHelp.wr(allOk ? "GPIO OK " : "GPIO FAIL ");
		wrInt(checks);
		JVMHelp.wr(" checks\n");
	}

	/** Long enough for a change to reach CHANGED (four cycles). */
	static void spin() {
		for (int i = 0; i < 4; ++i) ;
	}
}
