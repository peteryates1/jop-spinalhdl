// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * What link-time inlining must keep (status item 179).
 *
 * PreLinker's inliner (jcopter's SimpleInliner, -Djop.inline=simple) replaces
 * a call to a getter, wrapper or stub by the callee's instructions. Every
 * check here passes without it; built with it, each callee below is one it
 * inlines or one it must refuse, and the answer must not change:
 * <ul>
 * <li>static getters and setters, a constant argument, arguments in and out
 *     of order, a long, a wrapper whose own call is inlined in turn;</li>
 * <li>a private field read from another class (the inliner may widen its
 *     access);</li>
 * <li>a null receiver still throws NullPointerException, both when the
 *     inlined code would throw it itself (a getfield on this) and when it
 *     would not (a method that never touches this, which it must refuse;
 *     the general inliner takes such a method with JOP's null check,
 *     NullCheckInlineTest) -- also when the method's one call is on an
 *     argument, not on this, and when it calls something with a side effect
 *     before it touches this;</li>
 * <li>code that reads the constant pool register (or the stack registers) is
 *     never moved into another class's method;</li>
 * <li>a virtual call with two implementations is not devirtualised;</li>
 * <li>an exception thrown by inlined code reaches the caller's handler, also
 *     when the call was the last instruction its try range covered and the
 *     throwing instruction is not the first one inlined.</li>
 * </ul>
 */
public class InlineTest extends TestCase {

	public String toString() {
		return "InlineTest";
	}

	static int k = 7;
	static long big = 0x123456789L;

	static int getK() { return k; }
	static void setK(int v) { k = v; }
	static int add3(int x) { return x + 3; }
	static int sub(int a, int b) { return a - b; }
	static int rsub(int a, int b) { return b - a; }
	static int chain() { return getK(); }
	static long getBig() { return big; }
	static int div(int a, int b) { return a / b; }

	static class Holder {
		private int x;
		Holder(int x) { this.x = x; }
		int get() { return x; }
		int five() { return 5; }
	}

	static class Box { int x; }

	// Inlined as `iconst_1; putfield`: the putfield, which throws, is the
	// SECOND instruction in place of the call.
	static void touch(Box b) { b.x = 1; }

	// Never touches this; its one call is on its ARGUMENT. Inlined, a null
	// Relay must still throw -- the call on h does not, as h is not null.
	static class Relay {
		int viaArg(Holder h) { return h.five(); }
	}

	static int sinkI;

	static int calls;

	static int bumpCalls(int v) {
		calls++;
		return v;
	}

	// The first object it dereferences is b, with this UNDER it on the stack;
	// then a call with a side effect, then the store to this. A null Setter
	// must throw before the call runs.
	static class Setter {
		int x;
		void setVia(Box b) { x = bumpCalls(b.x); }
	}

	// Reads the constant pool register: the CP of the class whose code is
	// running. Hardware-object factories locate their own statics this way
	// (SysDevice.getInstance). Inlined into another class, it would read
	// that class's -- so it must never be inlined.
	static class Probe {
		static int cp() { return Native.rdIntMem(Const.RAM_CP); }
	}

	static class Base { int v() { return 1; } }
	static class Derived extends Base { int v() { return 2; } }

	public boolean test() {
		boolean ok = true;
		k = 7;
		ok = ok && getK() == 7;
		setK(9);
		ok = ok && k == 9 && getK() == 9;
		ok = ok && add3(4) == 7;
		ok = ok && sub(10, 3) == 7;
		ok = ok && rsub(10, 3) == -7;
		ok = ok && chain() == 9;
		ok = ok && getBig() == 0x123456789L;
		Holder h = new Holder(42);
		ok = ok && h.get() == 42 && h.five() == 5;
		ok = ok && throwsNpeOnGet(null) && throwsNpeOnFive(null);
		Base b = new Derived();
		ok = ok && b.v() == 2 && new Base().v() == 1;
		ok = ok && divByZeroCaught();
		ok = ok && npeCaughtAtRangeEnd();
		ok = ok && relayNullThrows(null, new Holder(1));
		ok = ok && setterNullThrowsFirst(null);
		ok = ok && Probe.cp() != Native.rdIntMem(Const.RAM_CP);
		k = 7;
		return ok;
	}

	static boolean throwsNpeOnGet(Holder h) {
		try {
			h.get();
			return false;
		} catch (NullPointerException e) {
			return true;
		}
	}

	static boolean throwsNpeOnFive(Holder h) {
		try {
			h.five();
			return false;
		} catch (NullPointerException e) {
			return true;
		}
	}

	static boolean divByZeroCaught() {
		try {
			div(1, 0);
			return false;
		} catch (ArithmeticException e) {
			return true;
		}
	}

	static boolean setterNullThrowsFirst(Setter s) {
		calls = 0;
		try {
			s.setVia(new Box());
			return false;
		} catch (NullPointerException e) {
			return calls == 0;
		}
	}

	static boolean relayNullThrows(Relay r, Holder h) {
		try {
			sinkI = r.viaArg(h);
			return false;
		} catch (NullPointerException e) {
			return true;
		}
	}

	/**
	 * A void call as the try block's last statement is the LAST instruction
	 * its range covers (the jump past the handler is outside it). Inlined,
	 * the range must reach the end of what replaced the call, not stop at its
	 * first instruction.
	 */
	static boolean npeCaughtAtRangeEnd() {
		int r = 0;
		try {
			touch(null);
		} catch (NullPointerException e) {
			r = 1;
		}
		return r == 1;
	}
}
