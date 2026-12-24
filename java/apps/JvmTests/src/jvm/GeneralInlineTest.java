// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

/**
 * What the GENERAL inliner must keep (status item 179, step 4).
 *
 * PreLinker's general inliner (INLINE=general) copies a whole callee into
 * its caller: arguments stored to fresh locals, the callee's locals
 * renumbered, each return a jump to the end, branches retargeted. Every
 * check here passes without it; built with it, each callee below is one it
 * inlines (SimpleInliner refuses all of them: they branch, store locals or
 * call more than once) or one it must refuse, and the answer must not
 * change:
 * <ul>
 * <li>branches and several returns, a loop, a tableswitch and a
 *     lookupswitch;</li>
 * <li>long and double arguments and locals, and a value already on the
 *     caller's stack under the arguments;</li>
 * <li>the caller's own locals, live across the inlined code, untouched; two
 *     callees inlined one after another in one caller, and one inside
 *     another's inlined body with the outer one's local live across it;</li>
 * <li>mutual recursion, inlined at most as far as it terminates;</li>
 * <li>an exception thrown inside the inlined code, after a branch, reaching
 *     the caller's handler -- also when the call was the last instruction its
 *     try range covered;</li>
 * <li>an instance method on a null receiver still throws
 *     NullPointerException: one that reads a field of this first (inlined),
 *     and one that does not (which must be refused, since on JOP `athrow` of
 *     null is not a NullPointerException) -- also one whose first
 *     dereference is of an argument, with this under it on the stack, and a
 *     side effect before this is touched: it must throw before the side
 *     effect.</li>
 * </ul>
 */
public class GeneralInlineTest extends TestCase {

	public String toString() {
		return "GeneralInlineTest";
	}

	static int sinkI;

	// ---- branches, returns, loops, switches ----

	static int sign(int v) {
		if (v > 0) return 1;
		if (v < 0) return -1;
		return 0;
	}

	static int sumTo(int n) {
		int s = 0;
		for (int i = 1; i <= n; i++) s += i;
		return s;
	}

	static int table(int v) {
		switch (v) {
		case 0: return 10;
		case 1: return 11;
		case 2: return 12;
		default: return -1;
		}
	}

	static int lookup(int v) {
		switch (v) {
		case -100: return 1;
		case 7: return 2;
		case 100000: return 3;
		default: return 0;
		}
	}

	// ---- wide values ----

	static long mulAdd(long a, int b, long c) {
		long t = a * b;
		if (t < 0) t = -t;
		return t + c;
	}

	static double mix(double x, int n) {
		double r = x;
		for (int i = 0; i < n; i++) r = r * 0.5 + 1.0;
		return r;
	}

	// ---- nesting and recursion ----

	static int clamp(int v, int lo, int hi) {
		if (v < lo) return lo;
		if (v > hi) return hi;
		return v;
	}

	static int clampSign(int v) {
		int s = sign(v);
		return clamp(v * s, 0, 5) * s;
	}

	static boolean isEven(int n) {
		if (n == 0) return true;
		return isOdd(n - 1);
	}

	static boolean isOdd(int n) {
		if (n == 0) return false;
		return isEven(n - 1);
	}

	// Both sort after test(), so test() is optimised while both are still
	// whole: wrapInner is inlined INSIDE wrapOuter's inlined body, and its
	// locals must not overlap wrapOuter's t, which is live across the call.
	static int wrapOuter(int a) {
		int t = a * 3;
		int u = wrapInner(a);
		return u + t;
	}

	static int wrapInner(int b) {
		int v = b + 1;
		if (v > 100) v = 100;
		return v * v;
	}

	// ---- exceptions ----

	static int divOrMinus(int a, int b) {
		if (a < 0) return -1;
		return a / b;
	}

	static void storeIf(int[] a, int i) {
		if (i >= 0) a[i] = 1;
	}

	// ---- instance methods ----

	static int calls;

	static int bumpCalls(int v) {
		calls++;
		return v;
	}

	static class Box { int x = 3; }

	static class Counter {
		int x;
		// The first object it dereferences is b, with this UNDER it on the
		// stack; then a call with a side effect, then the store to this. A
		// null Counter must throw before the call runs.
		void setVia(Box b) { x = bumpCalls(b.x); }
		// Reads this.x first: a null receiver throws where the call would have.
		void bump() {
			if (x >= 3) x = 0;
			else x++;
		}
		// Never touches this: must be refused (a null check would be needed).
		int twice(int v) {
			if (v > 0) return v * 2;
			return 0;
		}
	}

	public boolean test() {
		boolean ok = true;

		ok = ok && sign(5) == 1 && sign(-5) == -1 && sign(0) == 0;
		ok = ok && sumTo(10) == 55 && sumTo(0) == 0;
		ok = ok && table(0) == 10 && table(2) == 12 && table(3) == -1 && table(-1) == -1;
		ok = ok && lookup(-100) == 1 && lookup(7) == 2 && lookup(100000) == 3 && lookup(8) == 0;

		ok = ok && mulAdd(3L, -4, 5L) == 17L && mulAdd(0x100000000L, 2, 1L) == 0x200000001L;
		double m = mix(8.0, 2);   // 8 -> 5 -> 3.5
		ok = ok && m == 3.5;

		// A value on the stack under the arguments, and the caller's locals
		// live across two inlined bodies.
		int keep = 1234;
		long keepL = 0x55AA55AA55AAL;
		int r = 100 + sumTo(4) + sign(-3);
		ok = ok && r == 109 && keep == 1234 && keepL == 0x55AA55AA55AAL;

		ok = ok && clampSign(9) == 5 && clampSign(-9) == -5 && clampSign(2) == 2 && clampSign(0) == 0;
		ok = ok && isEven(10) && !isEven(7) && isOdd(3) && !isOdd(8);
		ok = ok && wrapOuter(4) == 37 && wrapOuter(200) == 10600;

		ok = ok && divByZeroCaught() && npeCaughtAtRangeEnd();

		Counter c = new Counter();
		c.bump(); c.bump(); c.bump(); c.bump();
		ok = ok && c.x == 0 && c.twice(4) == 8 && c.twice(-1) == 0;
		ok = ok && bumpNullThrows(null) && twiceNullThrows(null);
		ok = ok && setViaNullThrowsFirst(null);

		return ok;
	}

	static boolean divByZeroCaught() {
		try {
			sinkI = divOrMinus(1, 0);
			return false;
		} catch (ArithmeticException e) {
			return true;
		}
	}

	/** The void call is the last instruction its try range covers. */
	static boolean npeCaughtAtRangeEnd() {
		int r = 0;
		try {
			storeIf(null, 0);
		} catch (NullPointerException e) {
			r = 1;
		}
		return r == 1;
	}

	static boolean bumpNullThrows(Counter c) {
		try {
			c.bump();
			return false;
		} catch (NullPointerException e) {
			return true;
		}
	}

	static boolean setViaNullThrowsFirst(Counter c) {
		calls = 0;
		try {
			c.setVia(new Box());
			return false;
		} catch (NullPointerException e) {
			return calls == 0;
		}
	}

	static boolean twiceNullThrows(Counter c) {
		try {
			sinkI = c.twice(1);
			return false;
		} catch (NullPointerException e) {
			return true;
		}
	}
}
