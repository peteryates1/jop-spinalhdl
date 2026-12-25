// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

/**
 * `throw null` throws a NullPointerException (status item 219): athrow of a
 * null reference throws NullPointerException instead (JVMS 6.5, athrow).
 *
 * On JOP, f_athrow matched handlers with f_instanceof, which is 0 for null, so
 * only a catch-all handler (a `finally`) caught it, and what it caught was
 * null. Each probe runs inside a catch-all `finally` that returns, so a
 * missed exception ends the probe, not the suite.
 */
public class ThrowNullTest extends TestCase {

	static RuntimeException none;   // null, read through a field

	public String toString() {
		return "ThrowNullTest";
	}

	public boolean test() {
		boolean ok = true;
		ok &= check(" A", caughtAsNpe());
		ok &= check(" B", caughtAsThrowable());
		ok &= check(" C", caughtInCaller());
		ok &= check(" D", throwNullLiteral());
		return ok;
	}

	private static boolean check(String probe, boolean pass) {
		if (!pass) {
			System.out.print(probe);
			System.out.println(" failed");
		}
		return pass;
	}

	static boolean caughtAsNpe() {
		boolean caught = false;
		try {
			try {
				throw none;
			} catch (NullPointerException e) {
				caught = e != null;
			}
		} finally {
			return caught;
		}
	}

	static boolean caughtAsThrowable() {
		boolean caught = false;
		try {
			try {
				throw none;
			} catch (Throwable t) {
				caught = t instanceof NullPointerException;
			}
		} finally {
			return caught;
		}
	}

	static void thrower() {
		throw none;
	}

	/** Thrown in a callee, caught in its caller. */
	static boolean caughtInCaller() {
		boolean caught = false;
		try {
			try {
				thrower();
			} catch (NullPointerException e) {
				caught = e != null;
			}
		} finally {
			return caught;
		}
	}

	/** The literal: javac compiles `throw null` to aconst_null, athrow. */
	static boolean throwNullLiteral() {
		boolean caught = false;
		try {
			try {
				if (none == null) throw null;
			} catch (NullPointerException e) {
				caught = e != null;
			}
		} finally {
			return caught;
		}
	}
}
