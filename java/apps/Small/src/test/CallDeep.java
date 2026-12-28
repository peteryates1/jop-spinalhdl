// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * What a call and its return cost on the stack cache's banks, and beyond them
 * (status item 228). Three banks of 192 words hold the top of the stack; a
 * recursion deeper than that stores a page every 192 words on the way down and
 * loads one on the way up, so its cost over a shallow one's is the transfers'.
 *
 * Prints cycles a call, and the sum each recursion returned: a word that came
 * back wrong shows there.
 */
public class CallDeep {

	/** The smallest frame: one parameter. */
	static int small(int n) {
		if (n == 0) return 0;
		return small(n - 1) + 1;
	}

	/** Sixteen locals more, each needed after the call. */
	static int large(int n) {
		if (n == 0) return 0;
		int a = n, b = n + 1, c = n + 2, d = n + 3, e = n + 4, f = n + 5, g = n + 6, h = n + 7;
		int i = n + 8, j = n + 9, k = n + 10, l = n + 11, m = n + 12, o = n + 13, p = n + 14, q = n + 15;
		int r = large(n - 1);
		return r + (a ^ b ^ c ^ d ^ e ^ f ^ g ^ h ^ i ^ j ^ k ^ l ^ m ^ o ^ p ^ q ^ n) + 1;
	}

	static int run(boolean big, int depth) {
		return big ? large(depth) : small(depth);
	}

	static void measure(String name, boolean big, int depth, int times) {
		run(big, depth);              // the method cache warm
		int sum = 0;
		int t = Native.rd(Const.IO_CNT);
		for (int i = 0; i < times; ++i) sum += run(big, depth);
		t = Native.rd(Const.IO_CNT) - t;
		System.out.println(name + " depth " + depth + ": " + t / (depth * times) + " cycles a call, sum " + sum);
	}

	public static void main(String[] args) {
		System.out.println("CallDeep: stack cache " + Const.STACK_CACHE + ", " + Const.STACK_SPILL_WORDS + " words");
		measure("small", false, 10, 200);
		measure("large", true, 10, 200);
		if (Const.STACK_SPILL_WORDS >= 65536) {
			measure("small", false, 5000, 3);
			measure("large", true, 2000, 3);
		} else {
			measure("small", false, 800, 10);
			measure("large", true, 250, 10);
		}
		System.out.println("CallDeep done");
		JVMHelp.wr("\n");
	}
}
