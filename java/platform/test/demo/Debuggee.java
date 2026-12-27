// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * What the debugger is tried on (status item 224, step 5.5): .github/scripts/check-debug.py
 * runs one jdb session on it on a desktop JDK and on JOP, and compares what jdb says.
 * The session names lines by the comments "// @name" at their ends.
 */
public class Debuggee {

	interface Shape {
		int area();

		default String describe() {
			return "area " + area();					// @default
		}
	}

	static class Square implements Shape {
		protected final int side;
		String label = "square";

		Square(int side) {
			this.side = side;							// @constructor
		}

		public int area() {
			int a = side * side;						// @area
			return a;
		}
	}

	static final class Cube extends Square {
		private long volume;
		private final double half;

		Cube(int side) {
			super(side);
			volume = (long) side * side * side;
			half = side / 2.0;
		}

		public int area() {
			return 6 * super.area();					// @cube
		}
	}

	static int count = 3;
	static String text = "static text";
	static long big = 1L << 40;

	static int factorial(int n) {
		if (n <= 1) return 1;							// @factorial
		int rest = factorial(n - 1);
		return n * rest;								// @product
	}

	static int locals(int i, long l, boolean z, String s) {
		byte b = (byte) -5;
		char c = 'x';
		short h = 1234;
		float f = 1.5f;
		double d = -2.25;
		int[] numbers = { 1, 2, 3, 40000 };
		String[] words = { "one", null, "three" };
		long[] longs = { l, -1L };
		boolean[] flags = { true, false };
		Object nothing = null;
		Shape shape = new Cube(i);
		return numbers.length + words.length + shape.area();		// @locals
	}

	static void loop() {
		int sum = 0;
		for (int i = 0; i < 5; ++i) {
			sum += i;									// @loop
		}
		count += sum;									// @afterloop
	}

	static int index(int[] a, int i) {
		return a[i];									// @bounds
	}

	/** What it catches is not what comes, so that goes past it. */
	static void guarded() {
		try {
			index(new int[2], 2);
		} catch (IllegalStateException e) {
			count = 1;
		}
	}

	static void throwing() {
		try {
			guarded();
		} catch (ArrayIndexOutOfBoundsException e) {
			count = -1;									// @caught
		}
		try {
			throw new IllegalStateException("on purpose");			// @throw
		} catch (IllegalStateException e) {
			count = 0;
		}
	}

	static int twice(IntUnaryOperator f, int x) {
		return f.applyAsInt(f.applyAsInt(x));
	}

	void library() {
		List<String> list = new ArrayList<>();
		list.add("a");									// @library
		list.add("b");
		int doubled = twice(x -> x * 2, 5);				// @lambda
		System.out.println(list.size() + doubled);
	}

	public static void main(String[] args) {
		System.out.println("Debuggee");				// @main
		int f = factorial(4);
		System.out.println("factorial " + f);
		int n = locals(7, -3L, true, "hello");
		System.out.println("locals " + n);
		loop();
		Shape s = new Square(5);
		System.out.println(s.describe());				// @describe
		throwing();
		new Debuggee().library();
		System.out.println("end " + count);				// @end
	}
}
