// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * What the interrupt and timer hardware DECIDES, printed so JopSim can be
 * compared with the RTL line for line (status item 189).
 *
 * Every line is a decision, never a latency: JopSim's cycle counts are an
 * estimate, so a time printed here would differ for that reason alone. The
 * lines are
 *
 *   rate      cycles per microsecond over 1000 us (100 at the default 100 MHz)
 *   prio      the order two software interrupts are taken in when raised
 *             together: the RTL takes the HIGHEST index first
 *   swint5/3  which handler a software-interrupt number past NUM_INTERRUPTS
 *             reaches: the RTL masks the number to log2Up(NUM_INT) bits, so 5
 *             aliases onto 1 and 3 reaches nothing (item 188 -- recorded here
 *             as the board's behaviour, not endorsed)
 *   past      a timer written 10 us in the PAST: the RTL fires on equality
 *             only, so it waits for the counter to wrap (item 188)
 *   future    a timer 300 us ahead fires once, not before its target
 *
 * Interrupt numbers assume NUM_INTERRUPTS = 3 (timer + two I/O sources).
 *
 * Build:  make -C java/apps/Small APP_NAME=TimerIntTest APP_PKG=test
 */
public class TimerIntTest {

	static final int[] seen = new int[16];
	static int seenCnt;
	static int timerHits;
	static int timerUs;

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char) ('0' + d)); lead = true; }
		}
	}

	static void record(int nr) {
		if (seenCnt < seen.length) seen[seenCnt++] = nr;
	}

	static void printSeen(String tag) {
		JVMHelp.wr(tag);
		if (seenCnt == 0) JVMHelp.wr(" none");
		for (int i = 0; i < seenCnt; i++) { JVMHelp.wr(' '); wrInt(seen[i]); }
		JVMHelp.wr("\n");
		seenCnt = 0;
	}

	static void waitUs(int us) {
		int t0 = Native.rd(Const.IO_US_CNT);
		while (Native.rd(Const.IO_US_CNT) - t0 < us) { }
	}

	public static void main(String[] args) {
		JVMHelp.wr("TimerIntTest start\n");
		JVMHelp.wr("ints "); wrInt(Const.NUM_INTERRUPTS); JVMHelp.wr("\n");

		JVMHelp.addInterruptHandler(0, new Runnable() {
			public void run() { timerHits++; timerUs = Native.rd(Const.IO_US_CNT); }
		});
		JVMHelp.addInterruptHandler(1, new Runnable() {
			public void run() { record(1); }
		});
		JVMHelp.addInterruptHandler(2, new Runnable() {
			public void run() { record(2); }
		});

		// rate: cycles per microsecond
		int c0 = Native.rd(Const.IO_CNT), u0 = Native.rd(Const.IO_US_CNT);
		while (Native.rd(Const.IO_US_CNT) - u0 < 1000) { }
		int c1 = Native.rd(Const.IO_CNT), u1 = Native.rd(Const.IO_US_CNT);
		int du = u1 - u0;
		JVMHelp.wr("rate "); wrInt(((c1 - c0) + du / 2) / du); JVMHelp.wr("\n");

		// prio: raise 1 and 2 with interrupts off, then enable
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(6, Const.IO_INTMASK);          // sources 1 and 2, not the timer
		Native.wr(0, Const.IO_INT_ENA);
		Native.wr(1, Const.IO_SWINT);
		Native.wr(2, Const.IO_SWINT);
		Native.wr(1, Const.IO_INT_ENA);
		waitUs(200);
		printSeen("prio");

		// swint5 / swint3: numbers past NUM_INTERRUPTS
		Native.wr(5, Const.IO_SWINT);
		waitUs(200);
		printSeen("swint5");
		Native.wr(3, Const.IO_SWINT);
		waitUs(200);
		printSeen("swint3");

		// past: a deadline already gone
		Native.wr(0, Const.IO_INT_ENA);
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INTMASK);          // the timer only
		timerHits = 0;
		Native.wr(Native.rd(Const.IO_US_CNT) - 10, Const.IO_TIMER);
		Native.wr(1, Const.IO_INT_ENA);
		waitUs(2000);
		JVMHelp.wr("past "); wrInt(timerHits); JVMHelp.wr("\n");

		// future: 300 us ahead
		timerHits = 0;
		int target = Native.rd(Const.IO_US_CNT) + 300;
		Native.wr(target, Const.IO_TIMER);
		waitUs(2000);
		JVMHelp.wr("future "); wrInt(timerHits);
		JVMHelp.wr(timerHits > 0 && timerUs - target >= 0 ? " not-early" : " early-or-none");
		JVMHelp.wr("\n");

		Native.wr(0, Const.IO_INT_ENA);
		JVMHelp.wr("TIMERINT DONE\n");
		for (;;) { }
	}
}
