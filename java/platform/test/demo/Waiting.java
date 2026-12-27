// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

/** Goes round until a debugger tells it to stop, so that one can leave and another come
 *  (status item 224, step 5.5). */
public class Waiting {

	static volatile boolean over;
	static int rounds;

	static void round() {
		++rounds;										// @round
	}

	public static void main(String[] args) {
		while (!over) round();
		System.out.println("told to stop");
		// The simulator ends at the last of what JOP says at its end. So this program is
		// over as soon as it is let go here.
		System.out.print("JVM exit");
		System.out.print("!");							// @last
	}
}
