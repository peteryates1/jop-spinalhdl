// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

/**
 * What Character knows of each character (status item 224). JOP has this for Latin-1
 * only, the first 256: the whole of Unicode is a table bigger than most programs. Any
 * other character is of no type, so not a letter nor a digit, and has no other case.
 */
final class CharacterData {

	/** Character.getType, from '@' on. */
	private static final String TYPES = "OOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOLXXXZXXXUVXYXTXXIIIIIIIIIIXXYYYX"
		+ "XAAAAAAAAAAAAAAAAAAAAAAAAAAUXV[W[BBBBBBBBBBBBBBBBBBBBBBBBBBUYVYO"
		+ "OOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOLXZZZZ\\X[\\E]YP\\[\\YKK[BXX[KE^KKKX"
		+ "AAAAAAAAAAAAAAAAAAAAAAAYAAAAAAABBBBBBBBBBBBBBBBBBBBBBBBYBBBBBBBB";

	/** Character.getDirectionality, the same way. */
	private static final String DIRECTIONS = "IIIIIIIIIKJKLJIIIIIIIIIIIIIIJJJKLMMEEEMMMMMDGDGGCCCCCCCCCCGMMMMM"
		+ "M@@@@@@@@@@@@@@@@@@@@@@@@@@MMMMMM@@@@@@@@@@@@@@@@@@@@@@@@@@MMMMI"
		+ "IIIIIJIIIIIIIIIIIIIIIIIIIIIIIIIIGMEEEEMMMM@MMIMMEECCM@MMMC@MMMMM"
		+ "@@@@@@@@@@@@@@@@@@@@@@@M@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@M@@@@@@@@";

	private CharacterData() {
	}

	static int getType(int c) {
		return c >>> 8 != 0 ? Character.UNASSIGNED : TYPES.charAt(c) - '@';
	}

	static byte getDirectionality(int c) {
		return c >>> 8 != 0 ? Character.DIRECTIONALITY_UNDEFINED : (byte) (DIRECTIONS.charAt(c) - '@');
	}

	static int toLowerCase(int c) {
		if (c < 'A') return c;
		if (c <= 'Z' || c >= 0xc0 && c <= 0xde && c != 0xd7) return c + 32;
		return c == 0x178 ? 0xff : c;
	}

	static int toUpperCase(int c) {
		if (c < 'a') return c;
		if (c <= 'z' || c >= 0xe0 && c <= 0xfe && c != 0xf7) return c - 32;
		return c == 0xff ? 0x178 : c == 0xb5 ? 0x39c : c;
	}

	static int toTitleCase(int c) {
		return toUpperCase(c);
	}

	/** As toUpperCase, but ERROR for the one that becomes two characters. */
	static int toUpperCaseEx(int c) {
		return c == 0xdf ? Character.ERROR : toUpperCase(c);
	}

	static char[] toUpperCaseCharArray(int c) {
		return c == 0xdf ? new char[] { 'S', 'S' } : Character.toChars(toUpperCase(c));
	}

	static int digit(int c, int radix) {
		if (radix < Character.MIN_RADIX || radix > Character.MAX_RADIX) return -1;
		int v = c < '0' ? -1 : c <= '9' ? c - '0' : c < 'A' ? -1 : c <= 'Z' ? c - 'A' + 10 : c >= 'a' && c <= 'z' ? c - 'a' + 10 : -1;
		return v < radix ? v : -1;
	}

	static int getNumericValue(int c) {
		if (c < 0xb2) return digit(c, 36);
		return c <= 0xb3 ? c - 0xb0 : c == 0xb9 ? 1 : c >= 0xbc && c <= 0xbe ? -2 : -1;
	}

	static boolean isWhitespace(int c) {
		return c <= ' ' && (c == ' ' || c >= 9 && c <= 13 || c >= 28);
	}

	static boolean isIdentifierIgnorable(int c) {
		return c <= 8 || c >= 14 && c <= 27 || c >= 127 && c <= 159 || c == 0xad;
	}

	static boolean isJavaIdentifierStart(int c) {
		int t = getType(c);
		return t == Character.CURRENCY_SYMBOL || t == Character.CONNECTOR_PUNCTUATION || Character.isLetter(c);
	}

	static boolean isJavaIdentifierPart(int c) {
		return isJavaIdentifierStart(c) || Character.isDigit(c) || isIdentifierIgnorable(c);
	}

	static boolean isUnicodeIdentifierStart(int c) {
		return Character.isLetter(c);
	}

	static boolean isUnicodeIdentifierPart(int c) {
		return Character.isLetterOrDigit(c) || c == '_' || isIdentifierIgnorable(c);
	}

	static boolean isMirrored(int c) {
		return c < 256 && "()<>[]{}\u00ab\u00bb".indexOf(c) >= 0;
	}

	static boolean isOtherLowercase(int c) {
		return c == 0xaa || c == 0xba;
	}

	static boolean isOtherUppercase(int c) {
		return false;
	}

	static boolean isOtherAlphabetic(int c) {
		return false;
	}

	static boolean isIdeographic(int c) {
		return false;
	}
}
