// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

/**
 * Runtime exceptions are Exceptions (status item 218): `catch (Exception e)`
 * catches a NullPointerException, an ArithmeticException and any other
 * RuntimeException, as the Java language has it (JLS 11.1.1).
 *
 * In JOP's class library RuntimeException extended Throwable directly, so such
 * a handler missed every one of them. Each probe runs inside a catch-all
 * `finally` that returns, so an exception the handler misses ends the probe,
 * not the suite.
 */
public class ExceptionHierarchyTest extends TestCase {

	static Object nothing;   // null, read through a field so javac cannot fold it

	public String toString() {
		return "ExceptionHierarchyTest";
	}

	public boolean test() {
		boolean ok = true;
		ok &= check(" A", isException(new NullPointerException()));
		ok &= check(" B", isException(new RuntimeException()));
		ok &= check(" C", isException(new IllegalArgumentException()));
		ok &= check(" D", catchesNullField());
		ok &= check(" E", catchesDivideByZero(0));
		ok &= check(" F", catchesThrown());
		ok &= check(" G", errorIsNotException());
		return ok;
	}

	private static boolean check(String probe, boolean pass) {
		if (!pass) {
			System.out.print(probe);
			System.out.println(" failed");
		}
		return pass;
	}

	/** An instance test the compiler cannot decide: the static type is Throwable. */
	static boolean isException(Throwable t) {
		return t instanceof Exception;
	}

	static int field(Holder h) {
		return h.v;
	}

	static class Holder {
		int v;
	}

	/** A null field access: the hardware's NullPointerException. */
	static boolean catchesNullField() {
		boolean caught = false;
		try {
			try {
				field((Holder) nothing);
			} catch (Exception e) {
				Throwable t = e;   // through Throwable: on the old library Exception and NPE are unrelated
				caught = t instanceof NullPointerException;
			}
		} finally {
			return caught;
		}
	}

	/** An integer division by zero: JOP's ArithmeticException. */
	static boolean catchesDivideByZero(int zero) {
		boolean caught = false;
		try {
			try {
				int x = 7 / zero;
				caught = x == 12345;   // not reached
			} catch (Exception e) {
				Throwable t = e;
				caught = t instanceof ArithmeticException;
			}
		} finally {
			return caught;
		}
	}

	/** A RuntimeException the program throws itself. */
	static boolean catchesThrown() {
		boolean caught = false;
		try {
			try {
				throw new IllegalStateException("thrown");
			} catch (Exception e) {
				Throwable t = e;
				caught = t instanceof IllegalStateException;
			}
		} finally {
			return caught;
		}
	}

	/** An Error is still no Exception: catch (Exception) lets it pass. */
	static boolean errorIsNotException() {
		boolean passedBy = false;
		try {
			try {
				throw new StackOverflowError();
			} catch (Exception e) {
				passedBy = false;
			}
		} catch (Error e) {
			passedBy = true;
		}
		return passedBy;
	}
}
