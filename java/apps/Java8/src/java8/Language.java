// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;

/** The language's features up to Java 8, one line each (status item 224). */
public class Language {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	enum Plain { A, B, C }

	enum Valued {
		X(3), Y(4);
		final int v;

		Valued(int v) {
			this.v = v;
		}
	}

	/** A constant with a body is a subclass, made by the class's own initialiser. */
	enum Bodied {
		PLUS {
			int of(int a, int b) {
				return a + b;
			}
		},
		TIMES {
			int of(int a, int b) {
				return a * b;
			}
		};

		abstract int of(int a, int b);
	}

	/** The same without an enum. */
	static class Parent {
		static final Parent CHILD = new Child();
		static int made;
		final int n;

		Parent(int n) {
			this.n = n;
			for (int i = 0; i < n; ++i) made += i;		// too long to be inlined away
			for (int i = 0; i < n; ++i) made -= i;
		}
	}

	static class Child extends Parent {
		Child() {
			super(5);
		}
	}

	private static int counter;

	static synchronized int next() {
		return ++counter;
	}

	static synchronized int nested(int depth) {
		return depth == 0 ? next() : nested(depth - 1) + 1;
	}

	static synchronized void fails() {
		throw new IllegalStateException("in a static synchronized method");
	}

	synchronized int member() {
		return next() * 10;
	}

	/** Two methods that call each other, used by the class's own initialiser. */
	private static final boolean EVEN = even(6);

	private static boolean even(int n) {
		return n == 0 || odd(n - 1);
	}

	private static boolean odd(int n) {
		return n != 0 && even(n - 1);
	}

	interface Primes {
		int[] PRIMES = { 2, 3, 5 };
	}

	/** Names the array as its own, so only this class's use leads to the interface. */
	static class Prime implements Primes {
		int last() {
			return PRIMES[PRIMES.length - 1];
		}
	}

	/** Needs the interface's array while this class is being initialised. */
	private static final int EARLY = new Prime().last();

	static class Above {
		static int[] cells = { 7 };

		static int cell() {
			return cells[0];
		}
	}

	static class Under extends Above {
	}

	/** Under has no method of that name: Above must be initialised before this, which has
	 *  no other need, and a name that JOP's linker would otherwise put first. */
	static class A0 {
		static final int CELL = Under.cell();
	}

	private static int count(int... all) {
		return all.length;
	}

	private static String join(String first, Object... rest) {
		for (Object o : rest) first += "," + o;
		return first;
	}

	private static int finish(StringBuilder log) {
		try {
			log.append("try ");
			return 1;
		} finally {
			log.append("finally");
		}
	}

	private static int sum(Collection<? extends Number> all) {
		int s = 0;
		for (Number n : all) s += n.intValue();
		return s;
	}

	/** Its method needs Zones initialised, and is called by an initialiser through super. */
	static class Based {
		int zone() {
			return Zones.ALL[1];
		}
	}

	static class Asks extends Based {
		static final int ZONE = new Asks().zone();

		int zone() {
			return super.zone() + 1;
		}
	}

	static class Zones {
		static final int[] ALL = made(3);

		private static int[] made(int n) {
			int[] a = new int[n];
			for (int i = 0; i < n; ++i) a[i] = 10 * i;
			return a;
		}
	}

	static class Version implements Comparable<Version> {
		final int n;

		Version(int n) {
			this.n = n;
		}

		public int compareTo(Version o) {
			return n - o.n;
		}
	}

	private static <T extends Comparable<T>> T max(T a, T b) {
		return a.compareTo(b) >= 0 ? a : b;
	}

	interface Twice<T> {
		T get();

		default List<T> twice() {
			List<T> l = new ArrayList<T>();
			l.add(get());
			l.add(get());
			return l;
		}
	}

	private int field = 7;

	class Inner {
		int field = 1;

		int both() {
			return 10 * Language.this.field + field;
		}
	}

	static class Order {
		final StringBuilder log = new StringBuilder("field ");

		{
			log.append("block ");
		}

		Order() {
			log.append("constructor");
		}
	}

	public static void main(String[] args) throws Exception {
		p("main's arguments", args.length);

		StringBuilder s = new StringBuilder();
		for (Plain e : Plain.values()) {
			switch (e) {
				case A: s.append("a"); break;
				case C: s.append("c"); break;
				default: s.append("?");
			}
		}
		p("switch on an enum", s);
		p("an enum", Plain.B + " " + Plain.B.ordinal() + " " + Plain.C.name() + " " + (Plain.A.compareTo(Plain.C) < 0));
		p("an enum with fields", Valued.X.v * Valued.Y.v);
		p("an enum with bodies", Bodied.PLUS.of(3, 4) + " " + Bodied.TIMES.of(3, 4) + " " + Bodied.values().length);
		p("a class that makes its own subclass", Parent.CHILD.n);

		String key = "b" + "c".toLowerCase();
		switch (key) {
			case "a": p("switch on a string", 1); break;
			case "bc": p("switch on a string", 2); break;
			default: p("switch on a string", 3);
		}

		p("an initialiser that recurses", EVEN);
		p("an initialiser that calls super", Asks.ZONE);
		p("static synchronized", next() + " " + next() + " " + nested(3));
		try {
			fails();
		} catch (IllegalStateException e) {
			p("thrown", e.getMessage());
		}
		p("and not left locked", next());
		p("synchronized, both kinds", new Language().member());
		Object lock = new Object();
		synchronized (lock) {
			synchronized (lock) {
				p("synchronized, twice", next());
			}
		}

		p("varargs", count() + " " + count(1) + " " + count(1, 2, 3) + " " + count(new int[5]));
		p("varargs of objects", join("a") + " " + join("a", 1, "b", null));
		Integer q = 127, r = 127;
		Long l = 5L;
		p("boxing", (q == r) + " " + (l + q) + " " + (q.equals(127)) + " " + l.equals(5));
		p("boxed, each kind", (char) 65 + "" + Character.valueOf('b') + (byte) 3 + (short) -4 + 1L + true + 1.5f + 2.5);
		p("boxed characters", Character.valueOf('b').equals('b') + " " + Character.valueOf('b').hashCode()
			+ " " + Character.valueOf('b').compareTo('d') + " " + (int) Character.MAX_VALUE);
		Byte b1 = 100, b2 = 100;
		Short s1 = -128, s2 = -128;
		Character c1 = 127, c2 = 127;
		Long l1 = 127L, l2 = 127L;
		p("small ones are one object", (b1 == b2) + " " + (s1 == s2) + " " + (c1 == c2) + " " + (l1 == l2));
		Integer large = 1000, another = 1000;
		p("larger ones are equal", large.equals(another) + " " + new Long(5).compareTo(6L) + " " + "ab".compareTo("abc"));
		StringBuilder log = new StringBuilder();
		p("finally", finish(log) + " " + log);
		try {
			Object o = "s";
			p("multi-catch", (Integer) o);
		} catch (ClassCastException | NullPointerException e) {
			p("multi-catch", "caught");
		}

		List<Integer> numbers = new LinkedList<>();
		numbers.add(3);
		numbers.add(4);
		p("generics", sum(numbers) + " " + max(new Version(5), new Version(9)).n + " " + max("x", "y"));
		p("a default method", new Twice<Integer>() {
			public Integer get() {
				return 4;
			}
		}.twice().size());
		p("an inner class", new Language().new Inner().both());
		final int captured = numbers.size() + 6;
		class Local {
			int twice() {
				return 2 * captured;
			}
		}
		p("a local class", new Local().twice());
		p("initialisers", new Order().log);
		p("an inherited static method", A0.CELL);
		p("an interface's array", new Prime().last() + " " + EARLY);

		int seen = 0;
		out:
		for (int i = 0; i < 5; i++) {
			for (int j = 0; j < 5; j++) {
				if (j == 3) continue out;
				if (i == 3) break out;
				seen++;
			}
		}
		p("labels", seen);
		int[][] grid = new int[2][3];
		grid[1][2] = 6;
		long[][][] deep = new long[2][2][];
		p("arrays of arrays", grid[1][2] + grid.length + grid[0].length + " " + (deep[1][1] == null));
		p("literals", 0b1010_1010 + " " + 1_000_000_000_000L + " " + 0x7fff_ffff + " " + 017);
		long x = 0x123456789abcdefL;
		p("long arithmetic", x * 31 / 7 % 1000 + (x >>> 5) + (x << 3));
		int i = 5;
		i += 3.7;
		byte b = (byte) 200;
		char c = 'a';
		c += 1;
		p("conversions", i + " " + b + " " + c + " " + (int) c + " " + (int) 1e20 + " " + (long) -1.9 + " " + (char) 66);
		p("shifts", (-17 >> 2) + " " + (-17 >>> 28) + " " + (1 << 33) + " " + (1L << 33));
		p("remainders", (-7 % 3) + " " + (-7 / 3) + " " + (Integer.MIN_VALUE / -1) + " " + (-7.5 % 2));
		// This program never calls getClass(), so only the classes named here, and those
		// above them, are objects in JOP's image. ClassObjects has the rest.
		p("class literals", Child.class.getSuperclass() + " " + Child.class.getSuperclass().getSuperclass().getSimpleName()
			+ " " + Inner[].class.getComponentType());
		assert args.length > 5 : "not reached: assertions are off";
		p("ternary, boxed", args.length == 0 ? 1 : "none");
	}
}
