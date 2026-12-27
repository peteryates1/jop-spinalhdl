// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.io;

import java.nio.charset.Charset;

/**
 * Bytes read as characters, in one of the charsets of java.nio.charset.Charset (status
 * item 224). It takes no byte before it is asked for the character it belongs to, but for
 * the one after a malformed character, so that a console's reader does not wait for more.
 */
public class InputStreamReader extends Reader {

	private static final int NONE = -2, BAD = 0xfffd;

	private final InputStream in;
	private final Charset charset;
	/** 8 for UTF-8, 16 and 17 for the two orders of UTF-16, 15 when a mark may come; else the highest byte. */
	private int kind;
	/** A byte read too many, and the second half of a pair. */
	private int back = NONE, half = NONE;
	private boolean closed;

	public InputStreamReader(InputStream in) {
		this(in, Charset.defaultCharset());
	}

	public InputStreamReader(InputStream in, String charsetName) throws UnsupportedEncodingException {
		this(in, OutputStreamWriter.named(charsetName));
	}

	public InputStreamReader(InputStream in, Charset cs) {
		super(in);
		if (cs == null) throw new NullPointerException("charset");
		this.in = in;
		charset = cs;
		String name = cs.name();
		kind = name.equals("UTF-8") ? 8 : name.equals("UTF-16") ? 15 : name.equals("UTF-16BE") ? 16 : name.equals("UTF-16LE") ? 17
			: name.equals("US-ASCII") ? 0x7f : 0xff;
	}

	public String getEncoding() {
		return closed ? null : OutputStreamWriter.encoding(charset);
	}

	private void ensureOpen() throws IOException {
		if (closed) throw new IOException("Stream closed");
	}

	public int read() throws IOException {
		synchronized (lock) {
			ensureOpen();
			return next();
		}
	}

	/** At least one character, and then as many as there are without waiting. */
	public int read(char[] cbuf, int offset, int length) throws IOException {
		synchronized (lock) {
			ensureOpen();
			if (offset < 0 || length < 0 || offset > cbuf.length - length) throw new IndexOutOfBoundsException();
			int n = 0;
			while (n < length && (n == 0 || half != NONE || in.available() > 0)) {
				int c = next();
				if (c < 0) break;
				cbuf[offset + n++] = (char) c;
			}
			return n == 0 && length > 0 ? -1 : n;
		}
	}

	public boolean ready() throws IOException {
		synchronized (lock) {
			ensureOpen();
			return half != NONE || back != NONE || in.available() > 0;
		}
	}

	public void close() throws IOException {
		synchronized (lock) {
			if (closed) return;
			closed = true;
			in.close();
		}
	}

	private int take() throws IOException {
		int b = back;
		back = NONE;
		return b == NONE ? in.read() : b;
	}

	private int next() throws IOException {
		int c = half;
		half = NONE;
		if (c != NONE) return c;
		if (kind == 8) return utf8();
		if (kind < 20) return utf16();
		c = take();
		return c > kind ? BAD : c;
	}

	/** As StringCoding has it. */
	private int utf8() throws IOException {
		int c = take();
		if (c < 0x80) return c;
		int more = c < 0xc2 ? 0 : c < 0xe0 ? 1 : c < 0xf0 ? 2 : c < 0xf5 ? 3 : 0;
		int low = c == 0xe0 ? 0xa0 : c == 0xf0 ? 0x90 : 0x80, high = c == 0xf4 ? 0x8f : 0xbf;
		int code = c & 0x3f >> more;
		if (more == 0) return BAD;
		for (; more != 0; --more) {
			int x = take();
			if (x < low || x > high) {
				back = x < 0 ? NONE : x;
				return BAD;
			}
			code = code << 6 | x & 0x3f;
			low = 0x80;
			high = 0xbf;
		}
		if (code < 0x10000) return code >>> 11 == 0xd800 >>> 11 ? BAD : code;
		half = Character.lowSurrogate(code);
		return Character.highSurrogate(code);
	}

	/** Two bytes, -1 at the end, or -2 for half of them. */
	private int two() throws IOException {
		int a = take();
		if (a < 0) return -1;
		int b = take();
		if (b < 0) return -2;
		return kind == 17 ? b << 8 | a : a << 8 | b;
	}

	private int utf16() throws IOException {
		int c = two();
		if (kind == 15) {
			kind = c == 0xfffe ? 17 : 16;
			if (c == 0xfffe || c == 0xfeff) c = two();
		}
		if (c < 0) return c == -1 ? -1 : BAD;
		if (c >>> 11 != 0xd800 >>> 11) return c;
		int d = c < 0xdc00 ? two() : 0;
		if (d < 0 || d >>> 10 != 0xdc00 >>> 10) return BAD;
		half = d;
		return c;
	}
}
