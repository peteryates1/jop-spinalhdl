// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

/** Ends by an exception that nothing catches: a debugger halts where it is thrown
 *  (status item 224, step 5.5). */
public class Uncaught {

	int value = 5;

	static int read(Uncaught from) {
		try {
			return from.value;
		} catch (IllegalStateException e) {
			return 0;
		}
	}

	public static void main(String[] args) {
		System.out.println("value " + read(new Uncaught()));
		System.out.println("value " + read(null));
	}
}
