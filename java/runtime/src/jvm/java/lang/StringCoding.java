// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

import java.nio.charset.Charset;

/**
 * Characters to bytes and back (status item 224), for the charsets that every Java has:
 * see java.nio.charset.Charset. What cannot be written becomes '?', and bytes that mean
 * nothing are read as U+FFFD, one for each stretch that Java takes for one.
 */
final class StringCoding {

	private static final char BAD = '�';

	private StringCoding() {
	}

	static byte[] encode(Charset charset, char[] v) {
		String name = charset.name();
		if (name == "UTF-8") return utf8(v);
		if (name == "UTF-16BE") return utf16(v, 0, false);
		if (name == "UTF-16LE") return utf16(v, 0, true);
		if (name == "UTF-16") return utf16(v, v.length == 0 ? 0 : 2, false);
		int top = name == "US-ASCII" ? 0x7f : 0xff, n = 0;
		byte[] b = new byte[v.length];
		for (int i = 0; i < v.length; ++i) {
			char c = v[i];
			if (c > top) {
				if (pair(v, i)) ++i;
				c = '?';
			}
			b[n++] = (byte) c;
		}
		return exactly(b, n);
	}

	private static boolean pair(char[] v, int i) {
		return v[i] >>> 10 == 0xd800 >>> 10 && i + 1 < v.length && v[i + 1] >>> 10 == 0xdc00 >>> 10;
	}

	private static byte[] exactly(byte[] b, int n) {
		if (n == b.length) return b;
		byte[] r = new byte[n];
		for (int i = 0; i < n; ++i) r[i] = b[i];
		return r;
	}

	private static byte[] utf8(char[] v) {
		int n = 0;
		for (int i = 0; i < v.length; ++i) n += v[i] < 0x80 ? 1 : v[i] < 0x800 ? 2 : 3;	// a pair: 4, of these 6
		byte[] b = new byte[n];
		n = 0;
		for (int i = 0; i < v.length; ++i) {
			int c = v[i];
			if (c < 0x80) {
				b[n++] = (byte) c;
			} else if (c < 0x800) {
				b[n++] = (byte) (0xc0 | c >> 6);
				b[n++] = (byte) (0x80 | c & 0x3f);
			} else if (c >>> 11 != 0xd800 >>> 11) {
				b[n++] = (byte) (0xe0 | c >> 12);
				b[n++] = (byte) (0x80 | c >> 6 & 0x3f);
				b[n++] = (byte) (0x80 | c & 0x3f);
			} else if (pair(v, i)) {
				c = Character.toCodePoint((char) c, v[++i]);
				b[n++] = (byte) (0xf0 | c >> 18);
				b[n++] = (byte) (0x80 | c >> 12 & 0x3f);
				b[n++] = (byte) (0x80 | c >> 6 & 0x3f);
				b[n++] = (byte) (0x80 | c & 0x3f);
			} else {
				b[n++] = '?';
			}
		}
		return exactly(b, n);
	}

	/** With this many bytes of a mark before them. */
	private static byte[] utf16(char[] v, int mark, boolean low) {
		byte[] b = new byte[mark + 2 * v.length];
		if (mark != 0) {
			b[0] = (byte) 0xfe;
			b[1] = (byte) 0xff;
		}
		for (int i = 0; i < v.length; ++i) {
			char c = v[i];
			int at = mark + 2 * i;
			if (c >>> 11 == 0xd800 >>> 11) {
				if (pair(v, i)) {
					put(b, at, c, low);
					c = v[++i];
					at += 2;
				} else {
					c = BAD;
				}
			}
			put(b, at, c, low);
		}
		return b;
	}

	private static void put(byte[] b, int at, char c, boolean low) {
		b[low ? at + 1 : at] = (byte) (c >> 8);
		b[low ? at : at + 1] = (byte) c;
	}

	static char[] decode(Charset charset, byte[] b, int from, int n) {
		if (from < 0 || n < 0 || from > b.length - n) throw new StringIndexOutOfBoundsException();
		String name = charset.name();
		char[] v = new char[n];
		if (name == "UTF-8") {
			n = fromUtf8(b, from, from + n, v);
		} else if (name == "ISO-8859-1") {
			for (int i = 0; i < n; ++i) v[i] = (char) (b[from + i] & 0xff);
		} else if (name == "US-ASCII") {
			for (int i = 0; i < n; ++i) v[i] = b[from + i] >= 0 ? (char) b[from + i] : BAD;
		} else {
			n = fromUtf16(b, from, n, v, name);
		}
		if (n == v.length) return v;
		char[] r = new char[n];
		for (int i = 0; i < n; ++i) r[i] = v[i];
		return r;
	}

	private static int fromUtf8(byte[] b, int i, int end, char[] v) {
		int n = 0;
		while (i < end) {
			int c = b[i++];
			if (c >= 0) {
				v[n++] = (char) c;
				continue;
			}
			c &= 0xff;
			// How many bytes follow, and what the first of those may be: no character
			// is written longer than it need be, nor one above 10ffff.
			int more = c < 0xc2 ? 0 : c < 0xe0 ? 1 : c < 0xf0 ? 2 : c < 0xf5 ? 3 : 0;
			int low = c == 0xe0 ? 0xa0 : c == 0xf0 ? 0x90 : 0x80, high = c == 0xf4 ? 0x8f : 0xbf;
			int code = c & 0x3f >> more;
			boolean good = more != 0;
			for (; good && more != 0; --more) {
				int x = i < end ? b[i] & 0xff : 0;
				if (x < low || x > high) {
					good = false;
				} else {
					code = code << 6 | x & 0x3f;
					low = 0x80;
					high = 0xbf;
					++i;
				}
			}
			if (!good || code >>> 11 == 0xd800 >>> 11) {	// or half of a pair, written by itself
				v[n++] = BAD;
			} else if (code < 0x10000) {
				v[n++] = (char) code;
			} else {
				v[n++] = Character.highSurrogate(code);
				v[n++] = Character.lowSurrogate(code);
			}
		}
		return n;
	}

	private static int fromUtf16(byte[] b, int from, int n, char[] v, String name) {
		boolean low = name == "UTF-16LE";
		int i = 0, count = 0;
		if (name == "UTF-16" && n >= 2) {
			int mark = (b[from] & 0xff) << 8 | b[from + 1] & 0xff;
			low = mark == 0xfffe;
			if (low || mark == 0xfeff) i = 2;
		}
		while (i + 1 < n) {
			char c = get(b, from + i, low);
			i += 2;
			if (c >>> 11 == 0xd800 >>> 11) {
				char d = c < 0xdc00 && i + 1 < n ? get(b, from + i, low) : 0;
				if (d >>> 10 == 0xdc00 >>> 10) {
					v[count++] = c;
					c = d;
					i += 2;
				} else {
					// One for both, if the second does not belong to a first, or for
					// what there is of it.
					if (c < 0xdc00) i = i + 1 < n ? i + 2 : n;
					c = BAD;
				}
			}
			v[count++] = c;
		}
		if (i < n) v[count++] = BAD;
		return count;
	}

	private static char get(byte[] b, int at, boolean low) {
		int x = b[at] & 0xff, y = b[at + 1] & 0xff;
		return (char) (low ? y << 8 | x : x << 8 | y);
	}
}
