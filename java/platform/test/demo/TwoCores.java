// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/** A debugger's view of two cores, each a thread to it (status item 224, step 5.5). */
public class TwoCores {

	static volatile int turns, seen;
	static volatile boolean over;

	static void second() {
		int mine = 1000;
		while (!over) {
			++mine;
			turns = mine;								// @second
		}
		seen = mine;
	}

	static int wait(int from) {
		int n = 0;
		while (turns < from + 3) ++n;
		return n;										// @waited
	}

	/** Every core comes here, core 0 first: the others when it lets them. */
	public static void main(String[] args) {
		if (Native.rdMem(Const.IO_CPU_ID) != 0) {
			second();
			return;
		}
		System.out.println("one core");					// @one
		Native.wr(1, Const.IO_SIGNAL);
		wait(1000);
		System.out.println("two cores");				// @two
		int before = turns;
		wait(before);
		over = true;									// @over
		while (seen == 0) { }
		System.out.println(seen >= before + 3 ? "both went on" : "core 1 stood still");
	}
}
