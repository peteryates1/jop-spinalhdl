// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * IO_US_CNT against the host's clock (status item 187).
 *
 * Prints "U <us> C <cycles>" each time the microsecond counter passes another
 * whole second, ROUNDS times. The host timestamps each line as it arrives; the
 * counter's error is (us elapsed - host us elapsed) / host us elapsed, which
 * the old floor(MHz) divider made +0.74 % at 91,675,834 Hz. The cycle count
 * gives the clock the board actually runs at, as a cross-check.
 *
 * Only core 0 prints; the others park in Startup.
 *
 * Build:  make -C java/apps/Small APP_NAME=UsClockTest APP_PKG=test
 */
public class UsClockTest {

	static final int ROUNDS = 30;

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char) ('0' + d)); lead = true; }
		}
	}

	public static void main(String[] args) {
		if (Native.rdMem(Const.IO_CPU_ID) != 0) {
			for (;;) { }
		}
		JVMHelp.wr("UsClockTest start\n");
		int next = Native.rd(Const.IO_US_CNT) + 1000000;
		for (int i = 0; i <= ROUNDS; i++) {
			int us;
			do { us = Native.rd(Const.IO_US_CNT); } while (us - next < 0);
			int cyc = Native.rd(Const.IO_CNT);
			JVMHelp.wr("U "); wrInt(us); JVMHelp.wr(" C "); wrInt(cyc); JVMHelp.wr("\n");
			next += 1000000;
		}
		JVMHelp.wr("USCLOCK DONE\n");
		for (;;) { }
	}
}
