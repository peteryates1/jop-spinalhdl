// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm.math;

import jvm.TestCase;

public class DivZero extends TestCase {

	public String toString() {
		return "DivZero";
	}

	public boolean test() {
		boolean ok = true;
		ok = ok && testIdivZero();
		ok = ok && testIremZero();
		ok = ok && testNormalAfterException();
		// ldiv and lrem by zero were untested (status item 192): they reach
		// JVM.f_ldiv/f_lrem, not the int path above.
		ok = ok && testLdivZero();
		ok = ok && testLremZero();
		return ok;
	}

	private boolean testIdivZero() {
		boolean caught = false;
		try {
			int a = 42;
			int b = 0;
			int c = a / b;
		} catch (ArithmeticException e) {
			caught = true;
		}
		return caught;
	}

	private boolean testIremZero() {
		boolean caught = false;
		try {
			int a = 42;
			int b = 0;
			int c = a % b;
		} catch (ArithmeticException e) {
			caught = true;
		}
		return caught;
	}

	private boolean testNormalAfterException() {
		boolean caught = false;
		try {
			int a = 1;
			int b = 0;
			int c = a / b;
		} catch (ArithmeticException e) {
			caught = true;
		}
		// verify normal division still works after exception recovery
		int x = 100 / 5;
		return caught && (x == 20);
	}

	private boolean testLdivZero() {
		boolean caught = false;
		try {
			long a = 42L;
			long b = 0L;
			long c = a / b;
		} catch (ArithmeticException e) {
			caught = true;
		}
		return caught;
	}

	private boolean testLremZero() {
		boolean caught = false;
		try {
			long a = 42L;
			long b = 0L;
			long c = a % b;
		} catch (ArithmeticException e) {
			caught = true;
		}
		return caught;
	}
}
