// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.io;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;

/**
 * Characters written as bytes, in one of the charsets of java.nio.charset.Charset (status
 * item 224). It keeps nothing back but the first half of a pair whose second is still to
 * come, so what was written is in the stream below without a flush.
 */
public class OutputStreamWriter extends Writer {

	private final OutputStream out;
	private final Charset charset;
	/** With a mark at the beginning of the stream and not of every piece. */
	private Charset next;
	private char half;
	private boolean closed;

	public OutputStreamWriter(OutputStream out) {
		this(out, Charset.defaultCharset());
	}

	public OutputStreamWriter(OutputStream out, String charsetName) throws UnsupportedEncodingException {
		this(out, named(charsetName));
	}

	public OutputStreamWriter(OutputStream out, Charset cs) {
		super(out);
		if (cs == null) throw new NullPointerException("charset");
		this.out = out;
		charset = next = cs;
	}

	static Charset named(String name) throws UnsupportedEncodingException {
		if (name == null) throw new NullPointerException("charsetName");
		try {
			return Charset.forName(name);
		} catch (IllegalCharsetNameException e) {
			throw new UnsupportedEncodingException(name);
		} catch (UnsupportedCharsetException e) {
			throw new UnsupportedEncodingException(name);
		}
	}

	/** A charset's name as this package has always had it. */
	static String encoding(Charset c) {
		String s = c.name();
		return s.equals("UTF-8") ? "UTF8" : s.equals("ISO-8859-1") ? "ISO8859_1" : s.equals("US-ASCII") ? "ASCII"
			: s.equals("UTF-16BE") ? "UnicodeBigUnmarked" : s.equals("UTF-16LE") ? "UnicodeLittleUnmarked" : s;
	}

	public String getEncoding() {
		return closed ? null : encoding(charset);
	}

	public void write(int c) throws IOException {
		write(new char[] { (char) c }, 0, 1);
	}

	public void write(char[] cbuf, int off, int len) throws IOException {
		if (off < 0 || len < 0 || off > cbuf.length - len) throw new IndexOutOfBoundsException();
		if (len > 0) write(new String(cbuf, off, len));
	}

	public void write(String str, int off, int len) throws IOException {
		if (len < 0) throw new IndexOutOfBoundsException();
		if (len > 0) write(str.substring(off, off + len));
	}

	public void write(String s) throws IOException {
		synchronized (lock) {
			if (closed) throw new IOException("Stream closed");
			if (s.isEmpty()) return;
			if (half != 0) s = String.valueOf(half).concat(s);
			half = s.charAt(s.length() - 1);
			if (Character.isHighSurrogate(half)) s = s.substring(0, s.length() - 1); else half = 0;
			if (!s.isEmpty()) put(s);
		}
	}

	private void put(String s) throws IOException {
		byte[] b = s.getBytes(next);
		out.write(b, 0, b.length);
		if (next.name().equals("UTF-16")) next = Charset.forName("UTF-16BE");
	}

	public void flush() throws IOException {
		synchronized (lock) {
			if (closed) throw new IOException("Stream closed");
			out.flush();
		}
	}

	public void close() throws IOException {
		synchronized (lock) {
			if (closed) return;
			try {
				if (half != 0) put(String.valueOf(half));
			} finally {
				closed = true;
				out.close();
			}
		}
	}
}
