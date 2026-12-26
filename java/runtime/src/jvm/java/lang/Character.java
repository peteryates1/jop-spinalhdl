// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class Character implements Comparable<Character> {

	public static final int MAX_RADIX = 36;

	public static final char MAX_VALUE = '\uFFFF';

	public static final int MIN_RADIX = 2;

	public static final char MIN_VALUE = '\u0000';

	private final char value;
	
	public Character(char value) {
		this.value = value;
	}

	public char charValue() {
		return value;
	}

	// One object for each small one, as Integer has.
	private static Character[] small;

	public static Character valueOf(char v) {
		if (v > 127) return new Character(v);
		Character o = small == null ? null : small[v];
		return o != null ? o : make(v);
	}

	private static synchronized Character make(char v) {
		if (small == null) small = new Character[128];
		if (small[v] == null) small[v] = new Character(v);
		return small[v];
	}

	public String toString() {
		return String.valueOf(value);
	}

	public static String toString(char ch) {
		return String.valueOf(ch);
	}

	public boolean equals(Object obj) {
		return obj instanceof Character && ((Character) obj).value == value;
	}

	public int hashCode() {
		return value;
	}

	public int compareTo(Character other) {
		return value - other.value;
	}

	public static char toUpperCase(char ch) {
		if (ch >= 'a' && ch <= 'z') return (char)(ch - 32);
		return ch;
	}

	public static char toLowerCase(char ch) {
		if (ch >= 'A' && ch <= 'Z') return (char)(ch + 32);
		return ch;
	}

	public static boolean isLetter(char ch) {
		return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z');
	}

	public static boolean isDigit(char ch) {
		return ch >= '0' && ch <= '9';
	}

	public static int digit(char ch, int radix) {
		if (radix < MIN_RADIX || radix > MAX_RADIX) return -1;
		int value;
		if (ch >= '0' && ch <= '9') {
			value = ch - '0';
		} else if (ch >= 'a' && ch <= 'z') {
			value = ch - 'a' + 10;
		} else if (ch >= 'A' && ch <= 'Z') {
			value = ch - 'A' + 10;
		} else {
			return -1;
		}
		return (value < radix) ? value : -1;
	}

	public static char forDigit(int digit, int radix) {
		if (radix < MIN_RADIX || radix > MAX_RADIX || digit < 0 || digit >= radix) {
			return '\0';
		}
		if (digit < 10) return (char)('0' + digit);
		return (char)('a' + digit - 10);
	}
}
