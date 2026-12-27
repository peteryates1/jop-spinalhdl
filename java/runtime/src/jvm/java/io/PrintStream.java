// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.io;

import com.jopdesign.io.JOPOutputStream;

import java.nio.charset.Charset;
import java.util.Formatter;
import java.util.Locale;

/**
 * As in Java 8 (status item 224), without files. Characters are written in the charset it
 * is given, and System.out's is UTF-8. To the console a line ends with \r\n, for that is
 * a terminal; to any other stream with \n, as in Java.
 *
 * Only a single print is under the lock, not a whole println: on JOP a lock also keeps
 * interrupts away, and a console is slow. Two cores that print may mix their lines.
 */
public class PrintStream extends FilterOutputStream implements Appendable, Closeable {

	private final boolean autoFlush;
	private final Charset charset;
	/** Whether a character below 128 is the byte of the same value. */
	private final boolean plain;
	private final String end;
	private boolean trouble;

	public PrintStream(OutputStream out) {
		this(out, false);
	}

	public PrintStream(OutputStream out, boolean autoFlush) {
		this(autoFlush, out, Charset.defaultCharset());
	}

	public PrintStream(OutputStream out, boolean autoFlush, String encoding) throws UnsupportedEncodingException {
		this(autoFlush, out, OutputStreamWriter.named(encoding));
	}

	private PrintStream(boolean autoFlush, OutputStream out, Charset charset) {
		super(out);
		if (out == null) throw new NullPointerException("Null output stream");
		this.autoFlush = autoFlush;
		this.charset = charset;
		plain = !charset.name().startsWith("UTF-16");
		end = out instanceof JOPOutputStream ? "\r\n" : "\n";
	}

	public void flush() {
		if (out == null) return;
		try {
			out.flush();
		} catch (IOException e) {
			trouble = true;
		}
	}

	public void close() {
		if (out == null) return;
		try {
			out.close();
		} catch (IOException e) {
			trouble = true;
		}
		out = null;
	}

	public boolean checkError() {
		flush();
		return trouble || out instanceof PrintStream && ((PrintStream) out).checkError();
	}

	protected void setError() {
		trouble = true;
	}

	protected void clearError() {
		trouble = false;
	}

	public void write(int b) {
		try {
			if (out == null) throw new IOException("Stream closed");
			out.write(b);
			if (autoFlush && b == '\n') out.flush();
		} catch (IOException e) {
			trouble = true;
		}
	}

	public void write(byte[] buf, int off, int len) {
		try {
			if (out == null) throw new IOException("Stream closed");
			out.write(buf, off, len);
			if (autoFlush) out.flush();
		} catch (IOException e) {
			trouble = true;
		}
	}

	private synchronized void put(String s) {
		try {
			if (out == null) throw new IOException("Stream closed");
			int n = s.length(), i = 0;
			if (plain) for (char c; i < n && (c = s.charAt(i)) < 0x80; ++i) out.write(c);
			if (i < n) {
				byte[] b = s.substring(i).getBytes(charset);
				out.write(b, 0, b.length);
			}
			if (autoFlush && s.indexOf('\n') >= 0) out.flush();
		} catch (IOException e) {
			trouble = true;
		}
	}

	public void print(boolean b) {
		put(b ? "true" : "false");
	}

	public void print(char c) {
		put(String.valueOf(c));
	}

	public void print(int i) {
		put(String.valueOf(i));
	}

	public void print(long l) {
		put(String.valueOf(l));
	}

	public void print(float f) {
		put(String.valueOf(f));
	}

	public void print(double d) {
		put(String.valueOf(d));
	}

	public void print(char[] s) {
		put(String.valueOf(s));
	}

	public void print(String s) {
		put(s == null ? "null" : s);
	}

	public void print(Object obj) {
		print(String.valueOf(obj));
	}

	public void println() {
		put(end);
	}

	public void println(boolean x) {
		print(x);
		println();
	}

	public void println(char x) {
		print(x);
		println();
	}

	public void println(int x) {
		print(x);
		println();
	}

	public void println(long x) {
		print(x);
		println();
	}

	public void println(float x) {
		print(x);
		println();
	}

	public void println(double x) {
		print(x);
		println();
	}

	public void println(char[] x) {
		print(x);
		println();
	}

	public void println(String x) {
		print(x);
		println();
	}

	public void println(Object x) {
		print(x);
		println();
	}

	public PrintStream printf(String format, Object... args) {
		return format(format, args);
	}

	public PrintStream printf(Locale l, String format, Object... args) {
		return format(l, format, args);
	}

	public PrintStream format(String format, Object... args) {
		return format(Locale.getDefault(), format, args);
	}

	public PrintStream format(Locale l, String format, Object... args) {
		print(new Formatter(l).format(format, args).toString());
		return this;
	}

	public PrintStream append(CharSequence csq) {
		print(String.valueOf(csq));
		return this;
	}

	public PrintStream append(CharSequence csq, int start, int end) {
		return append(String.valueOf(csq).subSequence(start, end));
	}

	public PrintStream append(char c) {
		print(c);
		return this;
	}
}
