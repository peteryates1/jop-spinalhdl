// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.sys;

/**
 * Where the last exception was thrown, for a run of tests (status item 244). JVM.f_athrow
 * writes it, before it takes the frames away; only if somebody has given it room, since
 * every throw would pay for it. For one core.
 */
public final class Trace {
	/** Room for the callers, from the one that threw on: addresses of bytecodes, in bytes. */
	public static int[] frames;
	/** How many there are. */
	public static int depth;
	/** What was thrown, its handle: thrown again, as by a finally, it is still from there. */
	public static int last;

	private Trace() {
	}
}
