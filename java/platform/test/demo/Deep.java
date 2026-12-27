// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

/** Goes down its stack by some 1,500 words, which is past what a stack cache holds, for the
 *  debugger to look at frames that are not on the chip any more (status item 224, step 5.6). */
public class Deep {

	static long down(int n) {
		int a = n * 3;
		long b = 1000000000000L + n;
		String c = "frame " + n;
		if (n == 0) {
			return c.length();							// @bottom
		}
		long under = down(n - 1);
		return under + a + b % 1000 + c.length();
	}

	public static void main(String[] args) {
		System.out.println("sum " + down(90));			// @call
		System.out.println("again " + down(90));		// @again
	}
}
