// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

/**
 * A number as Java writes it, read as the float or double nearest to it (status item
 * 224): Double.parseDouble, exactly, for any number of digits. Two that are equally near
 * go to the even one.
 *
 * The number is a fraction of two whole numbers and a power of two. That is scaled to lie
 * between 1 and 2, and then each step of a long division gives one bit. As in Decimal no
 * float is used, and a whole number is an array of 27-bit parts, the lowest first.
 */
final class DecimalInput {

	private static final int PART = 27;
	private static final int MASK = (1 << PART) - 1;
	/** More digits than a double can need to be told from its neighbours; if any of the
	 *  rest is not 0, one more says so. */
	private static final int DIGITS = 780;

	private final String s;
	/** Where the number stands in s, without what is around it. */
	private int at, end;
	private boolean negative;

	private DecimalInput(String s) {
		this.s = s;
	}

	/** The bits of the double, or of the float: this many of fraction, and the bias. */
	static long read(String s, int width, int bias) {
		return new DecimalInput(s).read(width, bias);
	}

	private NumberFormatException bad() {
		String t = s.trim();
		return new NumberFormatException(t.isEmpty() ? "empty String" : "For input string: \"" + t + "\"");
	}

	private char next() {
		return at < end ? s.charAt(at) : 0;
	}

	private boolean skip(String word) {
		if (!s.startsWith(word, at)) return false;
		at += word.length();
		return true;
	}

	private long read(int width, int bias) {
		end = s.length();
		while (at < end && s.charAt(at) <= ' ') ++at;
		while (end > at && s.charAt(end - 1) <= ' ') --end;
		negative = next() == '-';
		if (negative || next() == '+') ++at;
		long top = 2L * bias + 1 << width, bits;
		if (skip("NaN")) {
			bits = top | 1L << width - 1;
			negative = false;
		} else if (skip("Infinity")) {
			bits = top;
		} else {
			boolean hex = next() == '0' && at + 1 < end && (s.charAt(at + 1) | 0x20) == 'x';
			bits = hex ? hexadecimal(width, bias) : decimal(width, bias);
			if (next() != 0 && "fFdD".indexOf(next()) >= 0) ++at;
		}
		if (at != end) throw bad();
		return negative ? bits | 1L << (width == 52 ? 63 : 31) : bits;
	}

	/** After the letter for it; far out of range is as good as any further. */
	private int exponent() {
		boolean minus = next() == '-';
		if (minus || next() == '+') ++at;
		int e = 0, from = at;
		for (; next() >= '0' && next() <= '9'; ++at) if (e < 100000000) e = e * 10 + next() - '0';
		if (at == from) throw bad();
		return minus ? -e : e;
	}

	private long decimal(int width, int bias) {
		int n = 0, e = 0;
		boolean point = false, any = false, more = false;
		int from = at;
		// First how many there are, for the size of the array, then the digits.
		for (;; ++at) {
			char c = next();
			if (c == '.' && !point) {
				point = true;
			} else if (c >= '0' && c <= '9') {
				any = true;
				if (n > 0 || c != '0') ++n;
			} else {
				break;
			}
		}
		if (!any) throw bad();
		int to = at;
		if ((next() | 0x20) == 'e') {
			++at;
			e = exponent();
		}
		if (n == 0) return 0;
		int kept = n < DIGITS ? n : DIGITS, taken = 0, after = 0;
		point = false;
		// Its magnitude decides the far ones: 10^(n-1) or more, below 10^n, before the shift.
		for (int i = from; i < to; ++i) if (s.charAt(i) == '.') after = to - i - 1;
		int magnitude = n - after + e;
		if (magnitude > 310) return 2L * bias + 1 << width;
		if (magnitude < -330) return 0;
		e = e - after + n - kept;
		// 780 digits are 96 parts, and 5 to the power of 1110 another 96.
		int down = e < 0 ? -e : 0, up = e > 0 ? e : 0;
		int[] num = new int[(kept * 4 + up * 3) / PART + 3];
		int used = 1;
		for (int i = from; i < to; ++i) {
			char c = s.charAt(i);
			if (c == '.' || taken == 0 && c == '0') continue;
			if (taken < kept) {
				used = times(num, used, 10, c - '0');
				++taken;
			} else if (c != '0') {
				more = true;
			}
		}
		if (more) {
			used = times(num, used, 10, 1);
			++down;
			--e;
		}
		int[] den = new int[down * 3 / PART + 2];
		den[0] = 1;
		for (int i = 0; i < up; ++i) used = times(num, used, 5, 0);
		used = 1;
		for (int i = 0; i < down; ++i) used = times(den, used, 5, 0);
		return round(num, den, e, width, bias);
	}

	private long hexadecimal(int width, int bias) {
		at += 2;
		int from = at, n = 0, after = 0;
		boolean point = false, any = false;
		for (;; ++at) {
			char c = next();
			if (c == '.' && !point) {
				point = true;
			} else if (c != 0 && Character.digit(c, 16) >= 0) {
				any = true;
				++n;
				if (point) ++after;
			} else {
				break;
			}
		}
		int to = at;
		if (!any || (next() | 0x20) != 'p') throw bad();
		++at;
		int e = exponent();
		int[] num = new int[n * 4 / PART + 2];
		int used = 1;
		for (int i = from; i < to; ++i) if (s.charAt(i) != '.') used = times(num, used, 16, Character.digit(s.charAt(i), 16));
		if (length(num) == 0) return 0;
		return round(num, new int[] { 1 }, e - 4 * after, width, bias);
	}

	/** a * by + plus, where a has this many parts in use; how many it has then. */
	private static int times(int[] a, int used, int by, int plus) {
		for (int i = 0; i < used; ++i) {
			int x = a[i] * by + plus;			// below 2^31 for 5 and 10; 16 needs no sign
			a[i] = x & MASK;
			plus = x >>> PART;
		}
		if (plus != 0) a[used++] = plus;
		return used;
	}

	/** In bits. */
	private static int length(int[] a) {
		int i = a.length - 1;
		while (i >= 0 && a[i] == 0) --i;
		return i < 0 ? 0 : i * PART + 32 - Integer.numberOfLeadingZeros(a[i]);
	}

	private static int[] shifted(int[] a, int by, int parts) {
		int[] r = new int[parts];
		int whole = by / PART, bits = by % PART;
		for (int i = 0; i < a.length; ++i) {
			if (a[i] == 0) continue;
			long x = (long) a[i] << bits;
			r[i + whole] |= (int) x & MASK;
			if (x >>> PART != 0) r[i + whole + 1] |= (int) (x >>> PART);
		}
		return r;
	}

	/** num / den * 2^e */
	private static long round(int[] num, int[] den, int e, int width, int bias) {
		int n = length(num), d = length(den), parts = (n > d ? n : d) / PART + 2;
		num = shifted(num, n < d ? d - n : 0, parts);
		den = shifted(den, d < n ? n - d : 0, parts);
		e += n - d;
		// Now both have the same length. The number is num / den * 2^e.
		if (compare(num, den) < 0) {
			twice(num);
			--e;
		}
		long top = 2L * bias + 1 << width;
		if (e > bias) return top;
		int bits = width + 1;
		boolean small = e < 1 - bias;			// one with fewer bits, for its exponent can go no lower
		if (small) bits -= 1 - bias - e;
		if (bits < 0) return 0;
		long q = 0;
		for (int i = 0; i < bits; ++i) {
			q <<= 1;
			if (compare(num, den) >= 0) {
				minus(num, den);
				++q;
			}
			twice(num);
		}
		// What is left, twice: more than one whole is more than half.
		int c = compare(num, den);
		if (c > 0 || c == 0 && (q & 1) != 0) ++q;
		// One that rounds up to the next power of two becomes it by the carry.
		return small ? q : ((long) (e + bias - 1) << width) + q;
	}

	private static int compare(int[] a, int[] b) {
		for (int i = a.length - 1; i >= 0; --i) if (a[i] != b[i]) return a[i] - b[i];
		return 0;
	}

	private static void minus(int[] a, int[] b) {
		int borrow = 0;
		for (int i = 0; i < a.length; ++i) {
			int x = a[i] - b[i] - borrow;
			a[i] = x & MASK;
			borrow = x >>> 31;
		}
	}

	private static void twice(int[] a) {
		int carry = 0;
		for (int i = 0; i < a.length; ++i) {
			int x = a[i] << 1 | carry;
			a[i] = x & MASK;
			carry = x >>> PART;
		}
	}
}
