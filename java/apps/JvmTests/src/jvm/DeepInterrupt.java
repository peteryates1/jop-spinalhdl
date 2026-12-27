// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * Timer interrupts that arrive while the stack cache moves a bank (status item 230).
 *
 * The move freezes the core. If it froze on the fetch of a bytecode, an interrupt that
 * arrived then was acknowledged and not taken, with interrupts left off: no more of them,
 * ever. So the timer is set again and again while this goes down its stack, and after
 * each descent it has to be still going.
 */
public class DeepInterrupt extends TestCase {

	private static final int EVERY = 10;		// microseconds
	private static final int DESCENTS = 12;

	static volatile int ticks;

	public String toString() {
		return "DeepInterrupt";
	}

	/** Its four arguments are loaded by bytecodes of one cycle, which is a fetch in every
	 *  cycle; a bank's end is crossed among them at one depth or another. It calls itself,
	 *  so the linker does not copy it into its caller, where they would be longer ones. */
	static int down(int n, int a, int b, int c) {
		if (n == 0) return 0;
		int deep = (a - (b + (c + (n + (a - (b + (c + (n + (a - (b + (c + n)))))))))));
		return deep - (a - (b + (c + (n + (a - (b + (c + (n + (a - (b + (c + n))))))))))) + down(n - 1, a, b, c);
	}

	public boolean test() {
		JVMHelp.addInterruptHandler(0, new Runnable() {
			public void run() {
				++ticks;
				Native.wr(Native.rd(Const.IO_US_CNT) + EVERY, Const.IO_TIMER);
			}
		});
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INTMASK);
		Native.wr(Native.rd(Const.IO_US_CNT) + EVERY, Const.IO_TIMER);
		Native.wr(1, Const.IO_INT_ENA);
		boolean ok = true;
		for (int i = 0; i < DESCENTS && ok; ++i) {
			ok = down(50 + i, 1, 2, 3) == 0;
			int before = ticks, from = Native.rd(Const.IO_US_CNT);
			while (ticks == before && Native.rd(Const.IO_US_CNT) - from < 100 * EVERY) { }
			ok = ok && ticks != before;
		}
		Native.wr(0, Const.IO_INT_ENA);
		Native.wr(0, Const.IO_INTMASK);
		Native.wr(1, Const.IO_INTCLEARALL);
		return ok;
	}
}
