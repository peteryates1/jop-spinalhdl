// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

/**
 * What the machine does with this package's classes that a program has no use for (status
 * item 224). Public, as ArrayCalls is, for com.jopdesign.sys to call; and static, for it
 * is called where there is hardly any stack left.
 */
public final class Internal {

	private Internal() {
	}

	/**
	 * Forgets a cause and what was suppressed. The exceptions that the machine throws, a
	 * null pointer's and the like, are one object each, made at boot, since there may be
	 * no memory or no free lock when one is needed. So what one was given would still be
	 * there the next time. In a statement of its own, before the throw: a method that
	 * returned the exception would need a cast, which is a call and more stack.
	 *
	 * IT MUST NOT STORE A REFERENCE. That takes the collector's lock (JVM.f_putfield_ref),
	 * and one of these is thrown because every lock slot is taken: it was thrown again from
	 * here, without end, until the stack ran out (LockTableFull, 2026-12-27).
	 */
	public static void renew(Throwable t) {
		// The one object for all of its kind: it is another exception now.
		com.jopdesign.sys.Trace.last = 0;
		t.caused = false;
		t.others = 0;
	}

	/** The address of a class's structure, or an array type's descriptor. */
	public static int descriptor(Class<?> c) {
		return c.struct;
	}
}
