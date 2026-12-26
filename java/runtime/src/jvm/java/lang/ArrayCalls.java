// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * Object's methods where the receiver may be an array (status item 224). A virtual call
 * reads the method table's address from the handle, and an array has its LENGTH there:
 * until 2026-12-26 clone on an array, or hashCode, equals or toString on an Object that
 * is one, jumped to wherever that led. The linker sends the calls that can meet an array
 * here (com.jopdesign.build.ArrayReceiver): those that name Object itself, and clone on
 * an array type. The virtual calls in here are the only ones it leaves alone.
 *
 * Not in JVMHelp, for the inliner takes nothing from com.jopdesign.sys: as a call,
 * hashCode made HashMap.get 28 % slower.
 */
final class ArrayCalls {

	private ArrayCalls() {
	}

	// Public, for the inliner puts no method where its access would not reach. And the
	// test for an array is written out in each: the inliner takes up to 48 bytes, and as
	// a method of its own it made equals 49.

	public static int hashCode(Object o) {
		if (o != null && Native.rdMem(Native.toInt(o) + GC.OFF_TYPE) != GC.IS_OBJ) return Native.toInt(o);
		return o.hashCode();
	}

	public static boolean equals(Object o, Object that) {
		if (o != null && Native.rdMem(Native.toInt(o) + GC.OFF_TYPE) != GC.IS_OBJ) return o == that;
		return o.equals(that);
	}

	public static String toString(Object o) {
		if (o != null && Native.rdMem(Native.toInt(o) + GC.OFF_TYPE) != GC.IS_OBJ) return text(o);
		return o.toString();
	}

	public static Class<?> getClass(Object o) {
		if (o == null) throw new NullPointerException();
		int ref = Native.toInt(o);
		if (Native.rdMem(ref + GC.OFF_TYPE) != GC.IS_OBJ) return Class.ofArray(Native.rdMem(ref + GC.OFF_ELEM));
		return (Class<?>) JVMHelp.classOf(o);
	}

	/** What Object.toString says, of an array too. */
	static String text(Object o) {
		return "Object " + hashCode(o);
	}

	public static Object clone(Object o) {
		if (o == null) throw new NullPointerException();
		int n = Native.rdMem(Native.toInt(o) + GC.OFF_MTAB_ALEN);
		Object copy = JVMHelp.newArrayLike(o, n);
		System.arraycopy(o, 0, copy, 0, n);
		return copy;
	}
}
