// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/** Two cores that make garbage and want the same lock, for a debugger that halts them
 *  wherever they are (status item 224, step 5.6): Halts.java. */
public class Busy {

	static final Object LOCK = new Object();
	static int shared;
	static final int[] own = new int[2];
	static volatile boolean over;
	static volatile int ready;

	static int work(int me, int depth) {
		if (depth > 0) return work(me, depth - 1) + 1;
		int[] garbage = new int[200 + 50 * me];
		garbage[me] = me;
		synchronized (LOCK) {
			++shared;
			for (int i = 0; i < 20; ++i) garbage[i] += i;
		}
		++own[me];
		return garbage[me];
	}

	static void run(int me) {
		while (!over) work(me, 5);
		synchronized (LOCK) {
			++ready;
		}
	}

	public static void main(String[] args) {
		int me = Native.rdMem(Const.IO_CPU_ID);
		if (me == 0) Native.wr(1, Const.IO_SIGNAL);
		run(me);
		if (me != 0) return;
		while (ready < 2) { }
		System.out.println(shared == own[0] + own[1] ? "nothing was lost" : "lost: " + shared + " of " + own[0] + " and " + own[1]);
		System.out.println("both worked: " + (own[0] > 0 && own[1] > 0));
	}
}
