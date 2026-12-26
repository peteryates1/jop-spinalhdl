// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

/**
 * What is printed, and what a number looks like as a string: the shortest decimal that
 * reads back as the same number. Until 2026-12-26 a double was printed as a float, in
 * seven digits, 1e10 as "2147483647.///////", and a null string ended the program
 * (status item 224).
 */
public class Printing {

	private static void d(double v) {
		System.out.println(v);
	}

	private static void f(float v) {
		System.out.println(v);
	}

	public static void main(String[] args) {
		String none = null;
		Object nothing = null;
		System.out.print(none);
		System.out.println();
		System.out.println(none);
		System.out.println(nothing);
		System.out.println("a" + none + nothing);
		System.out.println(true);
		System.out.println('c');
		System.out.println(new char[] { 'o', 'k' });
		System.out.println(Integer.MIN_VALUE);
		System.out.println(Long.MIN_VALUE);
		System.out.println("" + 1 + 2L + 'c' + true + 1.5f + 2.25);
		System.out.println(new StringBuilder().append(1.5).append(2.5f).append("x"));
		System.out.println(String.valueOf(0.1) + String.valueOf(0.1f));

		// By number: what the console makes of them is its own affair.
		String odd = "\u00e9\u20ac\u4e2d\u0000\uffff!";
		for (int i = 0; i < odd.length(); ++i) System.out.print((int) odd.charAt(i) + " ");
		System.out.println(odd.length() + " " + odd.indexOf('\u20ac') + " " + odd.equals("\u00e9" + odd.substring(1)));

		System.out.println("doubles");
		d(0.0); d(-0.0); d(1.0); d(-1.5); d(0.1); d(0.1 + 0.2); d(1.0 / 3); d(2.0 / 3);
		d(100.0); d(1234567.0); d(9999999.0); d(1.0E7); d(12345678.9); d(1.0E10); d(1.0E21);
		d(0.001); d(0.00123); d(0.0001); d(1.5E-5); d(123456789012345680.0);
		d(3.141592653589793); d(2.718281828459045); d(Math.PI * 1e100);
		d(Double.MAX_VALUE); d(-Double.MAX_VALUE); d(Double.MIN_NORMAL); d(Double.MIN_VALUE);
		d(9007199254740991.0); d(9007199254740992.0); d(9007199254740994.0); d(4.35); d(1.1); d(5e-5);
		d(1.0E22); d(4.5E15); d(8.41E21); d(5.0E-324); d(2.2250738585072011E-308);
		d(Double.NaN); d(Double.POSITIVE_INFINITY); d(Double.NEGATIVE_INFINITY);
		d(16.0); d(1024.0); d(1.0 / 1024); d(4294967296.0); d(1.8446744073709552E19);

		System.out.println("floats");
		f(0.0f); f(-0.0f); f(1.0f); f(0.1f); f(1.0f / 3); f(3.1415927f); f(1.0E7f); f(9999999.0f);
		f(1.0E10f); f(1.0E-5f); f(0.001f); f(16777216f); f(1.23456f); f(-7.25f); f(33554432f);
		f(Float.MAX_VALUE); f(Float.MIN_VALUE); f(Float.MIN_NORMAL);
		f(Float.NaN); f(Float.POSITIVE_INFINITY); f(Float.NEGATIVE_INFINITY);

		// Numbers all over the range, from a small generator.
		System.out.println("many");
		long bits = 0x123456789ABCDEFL;
		for (int i = 0; i < 40; ++i) {
			bits = bits * 6364136223846793005L + 1442695040888963407L;
			d(Double.longBitsToDouble(bits));
			f(Float.intBitsToFloat((int) (bits >>> 32)));
		}

		System.out.println(args == null ? "main got null" : "main got " + args.length);
		try {
			System.out.println(1 / args.length);
		} catch (ArithmeticException e) {
			System.out.println(e.getMessage());
		}
		try {
			System.out.println(1L % (args.length * 1L));
		} catch (ArithmeticException e) {
			System.out.println(e.getMessage());
		}
	}
}
