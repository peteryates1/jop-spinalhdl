// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An array is an object, so Object's methods can be called on it. On JOP it has no
 * method table: its handle has the length where an object's has the table's address,
 * and until 2026-12-26 such a call jumped to wherever that led (status item 224).
 */
public class ArrayObjects {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	private static int hash(Object o) {
		return o.hashCode();
	}

	private static boolean same(Object a, Object b) {
		return a.equals(b);
	}

	interface Named {
		String name();
	}

	public static void main(String[] args) {
		int[] a = { 1, 2, 3 };
		int[] b = a.clone();
		b[0] = 9;
		p("clone of int[]", a[0] + " " + b[0] + " " + b[1] + " " + b[2] + " " + b.length);
		long[] l = { 1L << 40, -5 };
		long[] m = l.clone();
		m[1] = 7;
		p("clone of long[]", (m[0] >>> 40) + " " + m[1] + " " + l[1]);
		byte[] y = { 1, -2 };
		p("clone of byte[]", y.clone()[1] + y.clone().length);
		boolean[] z = { true, false };
		p("clone of boolean[]", z.clone()[0]);
		char[] c = { 'x', 'y' };
		p("clone of char[]", new String(c.clone()));
		double[] d = { 0.5, 2 };
		p("clone of double[]", d.clone()[1] == 2.0);
		String[] s = { "p", null };
		String[] t = s.clone();
		t[0] = "z";
		p("clone of String[]", s[0] + t[0] + t[1]);
		int[][] n = { { 1 }, { 2, 3 } };
		int[][] k = n.clone();
		p("clone of int[][] is shallow", k != n && k[1] == n[1]);
		k[0] = new int[4];
		p("and separate", n[0].length);
		p("clone of an empty array", new int[0].clone().length);
		Object kept = s.clone();
		p("a clone's type", (kept instanceof String[]) + " " + (kept instanceof Object[]) + " " + (kept instanceof int[]));
		try {
			((Object[]) kept)[0] = Integer.valueOf(1);
			p("a clone's element type", "not checked");
		} catch (ArrayStoreException e) {
			p("a clone's element type", "checked");
		}

		String[] longer = Arrays.copyOf(new String[] { "a", "b" }, 3), part = Arrays.copyOfRange(new String[] { "a", "b", "c" }, 1, 3);
		p("a longer copy", longer.length + longer[1] + longer[2]);
		p("part of one", part.length + part[0] + part[1]);
		Object[] ints = Arrays.copyOf(new Integer[] { 1 }, 1);
		p("a copy's type", (ints instanceof Integer[]) + " " + (Arrays.copyOf(new Object[1], 1) instanceof Object[]));
		p("copies of numbers", Arrays.toString(Arrays.copyOf(new int[] { 1, 2 }, 3)) + Arrays.toString(Arrays.copyOfRange(new long[] { 1, 2, 3 }, 1, 2)));

		p("hashCode", hash(a) == hash(a));
		p("hashCode of a clone", hash(a) == hash(b));
		p("equals itself", same(a, a));
		p("equals a clone", same(a, a.clone()));
		p("equals something else", same(a, "a") + " " + same("a", a));
		p("equals null", a.equals(null));
		p("toString is something", a.toString().length() > 0);
		p("in a string", ("" + a).equals(a.toString()));

		List<Object> list = new ArrayList<Object>();
		list.add("x");
		list.add(a);
		p("found in a list", list.indexOf(a) + " " + list.contains(b));
		Map<Object, String> map = new HashMap<Object, String>();
		map.put(a, "a");
		map.put(b, "b");
		p("as a key", map.get(a) + map.get(b) + map.get(l) + map.size());

		int[] none = null;
		Object nothing = null;
		String caught = "";
		try { none.clone(); } catch (NullPointerException e) { caught += "clone "; }
		try { nothing.hashCode(); } catch (NullPointerException e) { caught += "hashCode "; }
		try { nothing.equals(a); } catch (NullPointerException e) { caught += "equals "; }
		try { nothing.toString(); } catch (NullPointerException e) { caught += "toString"; }
		p("of null", caught);

		// The ways that are not an array's, which must still go to the object's own.
		final Object self = new Object() {
			public int hashCode() { return 5; }
			public boolean equals(Object o) { return o == null; }
			public String toString() { return "me"; }
		};
		p("an object's own", hash(self) + " " + same(self, null) + " " + same(self, self) + " " + self);
		Named named = new Named() {
			public String name() { return "n"; }
			public int hashCode() { return 6; }
		};
		p("through an interface", named.hashCode() + " " + named.equals(named));
		p("super", new ArrayObjects().hashCode() == 11 * 2);
	}

	public int hashCode() {
		return super.hashCode() == 0 ? 0 : 22;
	}
}
