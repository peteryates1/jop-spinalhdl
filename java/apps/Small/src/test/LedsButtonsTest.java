// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.hw.Buttons;
import com.jopdesign.hw.Leds;
import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * The board's lights and buttons through their generated drivers. It says what to press and
 * waits for it: a finger on a board, jop.system.JopTopLedsButtonsSim in a simulation. A press that
 * bounces is one press, so the numbers are as many as were asked for.
 */
public class LedsButtonsTest {

	static final int PRESSES = 3;

	static Buttons buttons;
	static int checks;
	static boolean allOk = true;
	static volatile int interrupts;

	static class Handler implements Runnable {
		public void run() {
			buttons.clicked = buttons.clicked;
			interrupts++;
		}
	}

	static void judge(String what, boolean ok) {
		++checks;
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	static void say(String what, int n) {
		JVMHelp.wr(what);
		if (n >= 10) JVMHelp.wr('0' + n / 10);
		JVMHelp.wr('0' + n % 10);
		JVMHelp.wr('\n');
	}

	static int ones(int n) {
		return n >= 32 ? -1 : (1 << n) - 1;
	}

	public static void main(String[] args) {
		JVMHelp.wr("LedsButtonsTest\n");
		Leds leds = Leds.getInstance();
		buttons = Buttons.getInstance();

		if (leds != null) {
			int n = leds.count;
			say("lights ", n);
			judge("dark after reset", leds.on == 0);
			leds.on = -1;
			judge("no bits past the lights", leds.on == ones(n) && n == count(Const.LEDS_ON_LIGHTS_MASK));
			boolean ok = true;
			for (int i = 0; i < n; ++i) {
				leds.on = 1 << i;
				ok &= leds.on == 1 << i;
			}
			leds.on = 0;
			judge("one after the other", ok);
		}

		if (buttons != null) {
			int n = buttons.count;
			say("buttons ", n);
			judge("no bits past the buttons", n == count(Const.BUTTONS_PRESSED_BUTTONS_MASK));
			buttons.clicked = -1;
			judge("none is pressed", buttons.pressed == 0 && buttons.clicked == 0);
			for (int i = 0; i < n; ++i) {
				say("press button ", i);
				int c;
				while ((c = buttons.clicked) == 0) ;
				boolean own = c == 1 << i;
				while (buttons.pressed != 0) ;
				buttons.clicked = -1;
				judge("that one, and let go", own);
			}

			JVMHelp.addInterruptHandler(Const.INT_BUTTONS, new Handler());
			buttons.intEnable = -1;
			Native.wr(1, Const.IO_INTCLEARALL);
			Native.wr(1 << Const.INT_BUTTONS, Const.IO_INTMASK);
			Native.wr(1, Const.IO_INT_ENA);
			for (int i = 1; i <= PRESSES; ++i) {
				say("press any button ", i);
				while (interrupts < i) ;
				while (buttons.pressed != 0) ;
			}
			Native.wr(0, Const.IO_INT_ENA);
			buttons.intEnable = 0;
			judge("an interrupt for each press", interrupts == PRESSES && buttons.clicked == 0);
		}

		JVMHelp.wr(allOk && checks != 0 ? "LEDSBUTTONS OK " : "LEDSBUTTONS FAIL ");
		say("", checks);
	}

	static int count(int mask) {
		int n = 0;
		for (; mask != 0; mask &= mask - 1) ++n;
		return n;
	}
}
