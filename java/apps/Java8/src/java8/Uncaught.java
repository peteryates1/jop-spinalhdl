// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

/** Ends with an exception, which JOP must name though nothing here asks for its name. */
public class Uncaught {

	public static void main(String[] args) {
		System.out.println("about to");
		throw new IllegalStateException("at last");
	}
}
