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
 * Nothing in the wide I/O window but its devices (status item 220, step 3.4).
 *
 * A build with a device at -32768..-257 decodes 16 address bits. With 8, as
 * every other build has, an address there is an ALIAS of one in the core's own
 * page: -272 would be -16, Sys's. So this reads and writes every address of
 * the window that is not the GPIO's, and the machine must not notice. The
 * writes would raise an exception, enable interrupts, start the zero-fill or
 * print on the console, in a core or a memory controller that still looked at
 * the low byte alone.
 *
 * Each line is a decision, so JopSim, the RTL and a board print the same.
 *
 *   make -C java JOP_PRESET=ep4cgx150Gpio tools runtime
 *   make -C java/apps/Small JOP_PRESET=ep4cgx150Gpio APP_NAME=IoWindowTest
 */
public class IoWindowTest {

	static final int BOTTOM = -32768;
	static final int CORE_PAGE = -256;
	static final int FILL = 64;

	static Gpio gpio;
	static int checks;
	static boolean allOk = true;

	static volatile int runs;

	static class Handler implements Runnable {
		public void run() {
			runs++;
		}
	}

	static void judge(String what, boolean ok) {
		++checks;
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	static int[] noArray;			// null
	static IoWindowTest nothing;	// null
	int field;

	/** An exception the memory controller raises, by writing Sys's register
	 *  itself: null at arraylength and at a field, an index below 0 and past
	 *  the end. True if it arrived. */
	static boolean raises(int kind, int[] arr) {
		int sink = 0;
		try {
			if (kind == 0) sink = noArray.length;
			else if (kind == 1) sink = nothing.field;
			else if (kind == 2) sink = arr[-1 - sink];
			else sink = arr[arr.length + sink];
		} catch (NullPointerException e) {
			return kind < 2;
		} catch (ArrayIndexOutOfBoundsException e) {
			return kind >= 2;
		}
		return false;
	}

	static boolean isGpio(int a) {
		return a >= Const.IO_GPIO && a < Const.IO_GPIO + 8;
	}

	public static void main(String[] args) {

		JVMHelp.wr("IoWindowTest\n");
		gpio = Gpio.getInstance();
		if (gpio == null || Const.IO_ADDR_BITS != 16) {
			JVMHelp.wr("IOWINDOW FAIL: this build has no wide window\n");
			return;
		}
		judge("the GPIO is in the window", Const.IO_GPIO >= BOTTOM && Const.IO_GPIO + 7 < CORE_PAGE);

		int[] kept = new int[FILL];
		for (int i = 0; i < FILL; ++i) kept[i] = 0x5a5a0000 + i;
		gpio.dir = 0;
		gpio.out = 0x2a5;
		gpio.changed = -1;

		// Off, and a handler that counts on every source: an aliased IO_INT_ENA,
		// IO_INTMASK or IO_SWINT runs it.
		for (int i = 0; i < Const.NUM_INTERRUPTS; ++i) JVMHelp.addInterruptHandler(i, new Handler());
		Native.wr(0, Const.IO_INT_ENA);
		Native.wr(0, Const.IO_INTMASK);
		Native.wr(1, Const.IO_INTCLEARALL);

		int read = 0;
		for (int a = BOTTOM; a < CORE_PAGE; ++a) {
			if (!isGpio(a)) read |= Native.rd(a);
		}
		judge("every other address reads 0", read == 0);

		for (int a = BOTTOM; a < CORE_PAGE; ++a) {
			if (!isGpio(a)) Native.wr(1, a);
		}
		judge("writing them raises nothing", runs == 0);

		// The zero-fill registers, which the memory controller itself takes:
		// IO_ZERO_START and IO_ZERO_END, a page at a time.
		int p = Native.rdMem(Native.toInt(kept) + Const.HANDLE_PTR);
		for (int page = BOTTOM; page < CORE_PAGE; page += 256) {
			Native.wr(p, page + 256 + Const.IO_ZERO_START);
			Native.wr(p + FILL, page + 256 + Const.IO_ZERO_END);
		}
		boolean ok = true;
		for (int i = 0; i < FILL; ++i) ok &= kept[i] == 0x5a5a0000 + i;
		judge("nor starts the zero-fill", ok);

		judge("the GPIO is as it was", gpio.out == 0x2a5 && gpio.dir == 0 && gpio.intEnable == 0);

		// Where a wide device a build lacks would be: the core's page, below
		// the addresses it uses.
		read = 0;
		for (int a = Const.IO_ABSENT_WIDE; a < Const.IO_BASE; ++a) {
			Native.wr(1, a);
			read |= Native.rd(a);
		}
		judge("nothing answers for an absent one", read == 0 && runs == 0);

		// And the core's own page still works: the zero-fill, on purpose.
		Native.wr(p, Const.IO_ZERO_START);
		Native.wr(p + FILL, Const.IO_ZERO_END);
		ok = true;
		for (int i = 0; i < FILL; ++i) ok &= kept[i] == 0;
		judge("the core's own page still answers", ok && Native.rd(Const.IO_CPUCNT) >= 1);

		ok = true;
		for (int i = 0; i < 4; ++i) ok &= raises(i, kept);
		judge("the memory controller's exceptions arrive", ok);

		JVMHelp.wr(allOk ? "IOWINDOW OK " : "IOWINDOW FAIL ");
		JVMHelp.wr('0' + checks);
		JVMHelp.wr(" checks\n");
	}
}
