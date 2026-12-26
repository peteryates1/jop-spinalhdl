// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

/**
 * A float or double as Java writes it: the shortest decimal that reads back as the same
 * number, and of those the nearest one (status item 224). As Double.toString specifies
 * it since JDK 19; earlier JDKs now and then print a digit more.
 *
 * The method is Steele and White's, exact, in whole numbers. The number is r/s, and m is
 * half the distance to its neighbours in the same measure. Each step takes one digit from
 * r/s, and it ends when what is left is within m of a digit's end. Nothing here is a
 * float: many builds do those in software. The numbers are arrays of 27-bit parts, for
 * then ten times a part and a carry still fits an int.
 */
final class Decimal {

	private static final int PART = 27;
	private static final int MASK = (1 << PART) - 1;

	private Decimal() {
	}

	static String of(double d) {
		long bits = Double.doubleToRawLongBits(d);
		return of(bits < 0, (int) (bits >>> 52) & 0x7ff, bits & 0xfffffffffffffL, 0x7ff, 52, 1075);
	}

	static String of(float f) {
		int bits = Float.floatToRawIntBits(f);
		return of(bits < 0, bits >>> 23 & 0xff, bits & 0x7fffff, 0xff, 23, 150);
	}

	private static String of(boolean negative, int exponent, long fraction, int top, int width, int bias) {
		if (exponent == top) return fraction != 0 ? "NaN" : negative ? "-Infinity" : "Infinity";
		if (exponent == 0 && fraction == 0) return negative ? "-0.0" : "0.0";
		StringBuilder out = new StringBuilder(26);
		if (negative) out.append('-');
		// A power of two's lower neighbour is only half as far away as its upper one.
		boolean uneven = fraction == 0 && exponent > 1;
		if (exponent == 0) exponent = 1; else fraction |= 1L << width;
		digits(out, fraction, exponent - bias, uneven);
		return out.toString();
	}

	/** Appends f * 2^e. */
	private static void digits(StringBuilder out, long f, int e, boolean uneven) {
		int n = ((e < 0 ? -e : e) + 72) / PART + 2;
		int[] r = new int[n], s = new int[n], m = new int[n], t = new int[n];
		// Twice everything, so that half a distance is whole; four times if it is uneven.
		int twice = uneven ? 2 : 1;
		put(r, f, twice + (e > 0 ? e : 0));
		put(s, 1, twice - (e < 0 ? e : 0));
		put(m, 1, e > 0 ? e : 0);
		boolean even = (f & 1) == 0;

		// The number is below 10^k and not below 10^(k-1), or k is one too small.
		int log2 = e - 1;
		for (long x = f; x != 0; x >>>= 1) ++log2;
		int k = (log2 * 78913 >> 18) + 1;				// 78913 / 2^18 is log10(2)
		for (int i = 0; i < k; ++i) times10(s);
		for (int i = k; i < 0; ++i) {
			times10(r);
			times10(m);
		}
		if (compare(r, s) >= 0) {
			++k;
			times10(s);
		}

		char[] digit = new char[20];
		int count = 0;
		boolean low, high;
		do {
			times10(r);
			times10(m);
			int d = 0;
			while (compare(r, s) >= 0) {
				subtract(r, s);
				++d;
			}
			digit[count++] = (char) ('0' + d);
			int c = compare(r, m);
			low = c < 0 || c == 0 && even;
			add(t, r, m);
			if (uneven) add(t, t, m);
			c = compare(t, s);
			high = c > 0 || c == 0 && even;
			// Two digits at least, as Java has it: 4.9E-324 and not 5.0E-324.
		} while (count < 2 || !low && !high);
		if (high && low) {
			add(t, r, r);
			int c = compare(t, s);
			high = c > 0 || c == 0 && (digit[count - 1] & 1) != 0;
		}
		if (high) {
			int i = count - 1;
			while (i >= 0 && digit[i] == '9') digit[i--] = '0';
			if (i >= 0) {
				++digit[i];
			} else {
				digit[0] = '1';							// 99 and one more: 10, ten times as much
				++k;
			}
		}
		while (count > 1 && digit[count - 1] == '0') --count;

		if (k > -3 && k <= 7) {
			for (int i = k < 1 ? k - 1 : 0; i < count || i <= k; ++i) {
				if (i == k) out.append('.');
				out.append(i >= 0 && i < count ? digit[i] : '0');
			}
		} else {
			out.append(digit[0]).append('.');
			if (count == 1) out.append('0'); else out.append(digit, 1, count - 1);
			out.append('E').append(k - 1);
		}
	}

	/** a = v * 2^shift. */
	private static void put(int[] a, long v, int shift) {
		int i = shift / PART;
		shift -= i * PART;
		a[i++] = (int) (v << shift) & MASK;
		for (v >>>= PART - shift; v != 0; v >>>= PART) a[i++] = (int) v & MASK;
	}

	private static void times10(int[] a) {
		int carry = 0;
		for (int i = 0; i < a.length; ++i) {
			carry += a[i] * 10;
			a[i] = carry & MASK;
			carry >>>= PART;
		}
	}

	private static int compare(int[] a, int[] b) {
		int i = a.length - 1;
		while (i > 0 && a[i] == b[i]) --i;
		return a[i] - b[i];
	}

	/** t = a + b, where t may be a. */
	private static void add(int[] t, int[] a, int[] b) {
		int carry = 0;
		for (int i = 0; i < a.length; ++i) {
			carry += a[i] + b[i];
			t[i] = carry & MASK;
			carry >>>= PART;
		}
	}

	/** a = a - b, which is not below 0. */
	private static void subtract(int[] a, int[] b) {
		int borrow = 0;
		for (int i = 0; i < a.length; ++i) {
			borrow += a[i] - b[i];
			a[i] = borrow & MASK;
			borrow >>= PART;
		}
	}
}
