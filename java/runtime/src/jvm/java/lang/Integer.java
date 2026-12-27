// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class Integer extends Number implements Comparable<Integer> {

	private final int value;

	public Integer(int value) {
		this.value = value;
	}

	public Integer(String s) {
		this.value = parseInt(s, 10);
	}

	public int intValue() {
		return value;
	}

	public long longValue() {
		return (long) value;
	}

	public float floatValue() {
		return (float) value;
	}

	public double doubleValue() {
		return (double) value;
	}

	// Small numbers are one object each, for `==` on boxed ones is true of those in
	// Java (JLS 5.1.7; status item 224). Made when first asked for, not at start:
	// most programs use few or none.
	private static Integer[] small;

	public static Integer valueOf(int v) {
		if (v < -128 || v > 127) return new Integer(v);
		Integer o = small == null ? null : small[v + 128];
		return o != null ? o : make(v);
	}

	private static synchronized Integer make(int v) {
		if (small == null) small = new Integer[256];
		if (small[v + 128] == null) small[v + 128] = new Integer(v);
		return small[v + 128];
	}

	public static Integer valueOf(String s) {
		return valueOf(parseInt(s, 10));
	}

	public static Integer valueOf(String s, int radix) {
		return valueOf(parseInt(s, radix));
	}

	public static int compare(int a, int b) {
		return a < b ? -1 : a == b ? 0 : 1;
	}

	public static int sum(int a, int b) {
		return a + b;
	}

	public static int max(int a, int b) {
		return Math.max(a, b);
	}

	public static int min(int a, int b) {
		return Math.min(a, b);
	}

	public static int hashCode(int value) {
		return value;
	}

	public int compareTo(Integer anotherInteger) {
		int thisVal = this.value;
		int anotherVal = anotherInteger.value;
		return (thisVal < anotherVal ? -1 : (thisVal == anotherVal ? 0 : 1));
	}

	public boolean equals(Object obj) {
		if (obj instanceof Integer) {
			return value == ((Integer) obj).intValue();
		}
		return false;
	}

	public int hashCode() {
		return value;
	}

	public String toString() {
		return toString(value, 10);
	}

	public static String toString(int i) {
		return toString(i, 10);
	}

	public static String toHexString(int i) {
		return toUnsignedString(i, 4);
	}

	public static String toOctalString(int i) {
		return toUnsignedString(i, 3);
	}

	public static String toBinaryString(int i) {
		return toUnsignedString(i, 1);
	}

	private static String toUnsignedString(int num, int shift) {
		char[] buf = new char[32];
		int pos = 32;
		int mask = (1 << shift) - 1;
		do {
			buf[--pos] = digits[num & mask];
			num >>>= shift;
		} while (num != 0);
		return new String(buf, pos, 32 - pos);
	}

	public static int parseInt(String s) {
		return parseInt(s, 10);
	}

	public static int parseInt(String s, int radix) {
		if (s == null) {
			throw new NumberFormatException("null");
		}
		if (radix < Character.MIN_RADIX || radix > Character.MAX_RADIX) {
			throw new NumberFormatException("radix " + radix);
		}
		int result = 0;
		boolean negative = false;
		int i = 0;
		int len = s.length();
		int limit = -MAX_VALUE;

		if (len == 0) {
			throw new NumberFormatException(s);
		}
		char firstChar = s.charAt(0);
		if (firstChar < '0') {
			if (firstChar == '-') {
				negative = true;
				limit = MIN_VALUE;
			} else if (firstChar != '+') {
				throw new NumberFormatException(s);
			}
			if (len == 1) {
				throw new NumberFormatException(s);
			}
			i++;
		}
		int multmin = limit / radix;
		while (i < len) {
			int digit = Character.digit(s.charAt(i++), radix);
			if (digit < 0) {
				throw new NumberFormatException(s);
			}
			if (result < multmin) {
				throw new NumberFormatException(s);
			}
			result *= radix;
			if (result < limit + digit) {
				throw new NumberFormatException(s);
			}
			result -= digit;
		}
		return negative ? result : -result;
	}

	static final char[] digits = {
		'0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
		'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j',
		'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's', 't',
		'u', 'v', 'w', 'x', 'y', 'z',
	};
	
	/**
	 * The minimum value an <code>int</code> can represent is -2147483648 (or
	 * -2<sup>31</sup>).
	 */
	public static final int MIN_VALUE = 0x80000000;

	/**
	 * The maximum value an <code>int</code> can represent is 2147483647 (or
	 * 2<sup>31</sup> - 1).
	 */
	public static final int MAX_VALUE = 0x7fffffff;
	  
	public static String toString(int num, int radix) {

		if (radix < Character.MIN_RADIX || radix > Character.MAX_RADIX)
			radix = 10;

		// For negative numbers, print out the absolute value w/ a leading '-'.
		// Use an array large enough for a binary number.
		char[] buffer = new char[33];
		int i = 33;
		boolean isNeg = false;
		if (num < 0) {
			isNeg = true;
			num = -num;

			// When the value is MIN_VALUE, it overflows when made positive
			if (num < 0) {
				buffer[--i] = digits[(int) (-(num + radix) % radix)];
				num = -(num / radix);
			}
		}

		do {
			buffer[--i] = digits[num % radix];
			num /= radix;
		} while (num > 0 && i > 0);

		if (isNeg)
			buffer[--i] = '-';

		// Package constructor avoids an array copy.
		return new String(buffer, i, 33 - i);
	}

	public static int numberOfLeadingZeros(int i) {
		if (i == 0) return 32;
		int n = 1;
		if (i >>> 16 == 0) { n += 16; i <<= 16; }
		if (i >>> 24 == 0) { n +=  8; i <<=  8; }
		if (i >>> 28 == 0) { n +=  4; i <<=  4; }
		if (i >>> 30 == 0) { n +=  2; i <<=  2; }
		n -= i >>> 31;
		return n;
	}

	public static int numberOfTrailingZeros(int i) {
		if (i == 0) return 32;
		int n = 31;
		int y;
		y = i << 16; if (y != 0) { n -= 16; i = y; }
		y = i <<  8; if (y != 0) { n -=  8; i = y; }
		y = i <<  4; if (y != 0) { n -=  4; i = y; }
		y = i <<  2; if (y != 0) { n -=  2; i = y; }
		return n - ((i << 1) >>> 31);
	}

	public static int bitCount(int i) {
		i = i - ((i >>> 1) & 0x55555555);
		i = (i & 0x33333333) + ((i >>> 2) & 0x33333333);
		i = (i + (i >>> 4)) & 0x0f0f0f0f;
		i = i + (i >>> 8);
		i = i + (i >>> 16);
		return i & 0x3f;
	}

	public static int highestOneBit(int i) {
		i |= (i >>  1);
		i |= (i >>  2);
		i |= (i >>  4);
		i |= (i >>  8);
		i |= (i >> 16);
		return i - (i >>> 1);
	}

	public static int lowestOneBit(int i) {
		return i & -i;
	}

	public static int reverse(int i) {
		i = (i & 0x55555555) << 1 | (i >>> 1) & 0x55555555;
		i = (i & 0x33333333) << 2 | (i >>> 2) & 0x33333333;
		i = (i & 0x0f0f0f0f) << 4 | (i >>> 4) & 0x0f0f0f0f;
		i = (i << 24) | ((i & 0xff00) << 8) |
		    ((i >>> 8) & 0xff00) | (i >>> 24);
		return i;
	}

	public static int reverseBytes(int i) {
		return ((i >>> 24)           ) |
		       ((i >>   8) & 0xFF00  ) |
		       ((i <<   8) & 0xFF0000) |
		       ((i << 24));
	}

	public static int signum(int i) {
		return (i >> 31) | (-i >>> 31);
	}
}
