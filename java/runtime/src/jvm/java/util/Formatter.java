// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.util;

import java.io.Closeable;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * String.format and printf (status item 224), as java.util.Formatter's documentation says
 * they are, for every conversion but the dates (%t): JOP has none. Every Locale is
 * written the same way, with a point and with commas.
 */
public final class Formatter implements Closeable, Flushable {

	public enum BigDecimalLayoutForm { SCIENTIFIC, DECIMAL_FLOAT }

	private Appendable a;
	private final Locale l;
	private IOException lastException;

	public Formatter() {
		this(new StringBuilder(), Locale.getDefault());
	}

	public Formatter(Appendable a) {
		this(a, Locale.getDefault());
	}

	public Formatter(Locale l) {
		this(new StringBuilder(), l);
	}

	public Formatter(Appendable a, Locale l) {
		this.a = a == null ? new StringBuilder() : a;
		this.l = l;
	}

	public Formatter(PrintStream ps) {
		this(Objects.requireNonNull(ps), Locale.getDefault());
	}

	public Formatter(OutputStream os) {
		this(new OutputStreamWriter(os), Locale.getDefault());
	}

	public Formatter(OutputStream os, String csn) throws UnsupportedEncodingException {
		this(new OutputStreamWriter(os, csn), Locale.getDefault());
	}

	public Formatter(OutputStream os, String csn, Locale l) throws UnsupportedEncodingException {
		this(new OutputStreamWriter(os, csn), l);
	}

	private void ensureOpen() {
		if (a == null) throw new FormatterClosedException();
	}

	public Locale locale() {
		ensureOpen();
		return l;
	}

	public Appendable out() {
		ensureOpen();
		return a;
	}

	public String toString() {
		ensureOpen();
		return a.toString();
	}

	public void flush() {
		ensureOpen();
		if (a instanceof Flushable) {
			try {
				((Flushable) a).flush();
			} catch (IOException e) {
				lastException = e;
			}
		}
	}

	public void close() {
		if (a == null) return;
		try {
			if (a instanceof Closeable) ((Closeable) a).close();
		} catch (IOException e) {
			lastException = e;
		} finally {
			a = null;
		}
	}

	public IOException ioException() {
		return lastException;
	}

	public Formatter format(String format, Object... args) {
		return format(l, format, args);
	}

	public Formatter format(Locale l, String format, Object... args) {
		ensureOpen();
		// The whole format is read before any of it is written, so a fault in it comes first.
		ArrayList<Spec> specs = new ArrayList<Spec>();
		int from = 0, n = format.length();
		while (from < n) {
			int at = format.indexOf('%', from);
			if (at < 0) at = n;
			specs.add(at > from ? new Spec(format, from, at) : new Spec(format, at + 1));
			from = specs.get(specs.size() - 1).end;
		}
		int last = -1, ordinary = -1;
		for (int i = 0; i < specs.size(); ++i) {
			Spec s = specs.get(i);
			try {
				if (s.conversion == 0) {
					a.append(format, s.from, s.end);
					continue;
				}
				Object arg = null;
				if (s.conversion != '%' && s.conversion != 'n') {
					if (s.has(PREVIOUS)) {
						if (last < 0) throw new MissingFormatArgumentException(s.toString());
					} else {
						last = s.index > 0 ? s.index - 1 : ++ordinary;
					}
					if (args != null) {
						if (last >= args.length) throw new MissingFormatArgumentException(s.toString());
						arg = args[last];
					}
				}
				s.print(this, l, arg);
			} catch (IOException e) {
				lastException = e;
			}
		}
		return this;
	}

	// The flags, each the position of its character here. The first three are FormattableFlags'
	// too, but for UPPERCASE, which is between them there.
	private static final String FLAGS = "-#+ 0,(<";
	private static final int LEFT = 1, ALTERNATE = 2, PLUS = 4, SPACE = 8, ZERO = 16, GROUP = 32, PARENTHESES = 64, PREVIOUS = 128;

	private static String flags(int f) {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < FLAGS.length(); ++i) if ((f >> i & 1) != 0) s.append(FLAGS.charAt(i));
		return s.toString();
	}

	/** One conversion, or the text up to the next one: then conversion is 0. */
	private static final class Spec {

		int from, end;
		int index = -1, width = -1, precision = -1;
		private int flags;
		private boolean upper;
		char conversion;

		private StringBuilder sb;

		Spec(String format, int from, int end) {
			this.from = from;
			this.end = end;
		}

		/** %[index$][flags][width][.precision]conversion, from after the %. */
		Spec(String format, int from) {
			end = from;
			int n = number(format);
			if (n >= 0 && at(format) == '$') {
				++end;
				index = n;
			} else {
				end = from;
			}
			int twice = 0;
			for (int f; (f = FLAGS.indexOf(at(format))) >= 0 && end < format.length(); ++end) {
				if ((flags >> f & 1) != 0) twice |= 1 << f;
				flags |= 1 << f;
			}
			if (has(PREVIOUS)) index = -1;
			width = number(format);
			if (at(format) == '.') {
				++end;
				precision = number(format);
				if (precision < 0 && precision != Integer.MIN_VALUE) unknown(format, from);
			}
			char c = at(format);
			if (c != '%' && !(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z')) unknown(format, from);
			++end;
			if (twice != 0) throw new DuplicateFormatFlagsException(flags(twice & -twice));
			if (width == Integer.MIN_VALUE) throw new IllegalFormatWidthException(width);
			if (precision == Integer.MIN_VALUE) throw new IllegalFormatPrecisionException(precision);
			char next = at(format);
			if ((c | 0x20) == 't' && (next == '%' || next >= 'a' && next <= 'z' || next >= 'A' && next <= 'Z')) {
				noPrecision();
				throw new UnknownFormatConversionException("t" + next);		// a date
			}
			if ("bBhHsScCdoxXeEgGfaA%n".indexOf(c) < 0) throw new UnknownFormatConversionException(String.valueOf(c));
			upper = c >= 'A' && c <= 'Z';
			conversion = upper ? (char) (c + 32) : c;
			if (c == '%' || c == 'n') index = -1;
			check();
		}

		private char at(String format) {
			return end < format.length() ? format.charAt(end) : 0;
		}

		/** -1 if there is none, the lowest int if it is too large. */
		private int number(String format) {
			int from = end, n = 0;
			for (; at(format) >= '0' && at(format) <= '9'; ++end) {
				int d = at(format) - '0';
				n = n < 0 || n > (Integer.MAX_VALUE - d) / 10 ? Integer.MIN_VALUE : n * 10 + d;
			}
			return end == from ? -1 : n;
		}

		private static void unknown(String format, int from) {
			throw new UnknownFormatConversionException(from < format.length() ? String.valueOf(format.charAt(from)) : "%");
		}

		boolean has(int flag) {
			return (flags & flag) != 0;
		}

		private void none(int bad) {
			bad &= flags;
			if (bad != 0) throw new FormatFlagsConversionMismatchException(flags(bad & -bad), conversion);
		}

		private void noPrecision() {
			if (precision != -1) throw new IllegalFormatPrecisionException(precision);
		}

		private void widthFor(int flag) {
			if (width == -1 && has(flag)) throw new MissingFormatWidthException(toString());
		}

		/** Java shows the capital of the conversion as a flag. */
		private IllegalFormatFlagsException illegal() {
			return new IllegalFormatFlagsException((has(LEFT) ? "-" : "") + (upper ? "^" : "") + flags(flags & ~LEFT));
		}

		private void check() {
			switch (conversion) {
				case 'b':
				case 'h':
				case 's':
					if (conversion != 's') none(ALTERNATE);
					widthFor(LEFT);
					none(PLUS | SPACE | ZERO | GROUP | PARENTHESES);
					return;
				case 'c':
					noPrecision();
					none(ALTERNATE | PLUS | SPACE | ZERO | GROUP | PARENTHESES);
					widthFor(LEFT);
					return;
				case '%':
					noPrecision();
					if ((flags & ~LEFT) != 0) throw illegal();
					widthFor(LEFT);
					return;
				case 'n':
					noPrecision();
					if (width != -1) throw new IllegalFormatWidthException(width);
					if (flags != 0) throw illegal();
					return;
			}
			widthFor(LEFT | ZERO);
			if (has(PLUS) && has(SPACE) || has(LEFT) && has(ZERO)) throw illegal();
			switch (conversion) {
				case 'd':
					noPrecision();
					none(ALTERNATE);
					return;
				case 'o':
				case 'x':
					noPrecision();
					none(GROUP);
					return;
				case 'a':
					none(PARENTHESES);
					none(GROUP);
					return;
				case 'e':
					none(GROUP);
					return;
				case 'g':
					none(ALTERNATE);
			}
		}

		public String toString() {
			StringBuilder s = new StringBuilder("%").append(flags(flags));
			if (index > 0) s.append(index).append('$');
			if (width != -1) s.append(width);
			if (precision != -1) s.append('.').append(precision);
			return s.append(upper ? (char) (conversion - 32) : conversion).toString();
		}

		void print(Formatter to, Locale l, Object arg) throws IOException {
			switch (conversion) {
				case 'n':
					to.a.append(System.lineSeparator());
					return;
				case '%':
					justify(to, "%");
					return;
				case 'b':
					text(to, arg instanceof Boolean ? arg.toString() : arg == null ? "false" : "true");
					return;
				case 's':
					if (arg instanceof Formattable) {
						int f = (has(LEFT) ? FormattableFlags.LEFT_JUSTIFY : 0) | (has(ALTERNATE) ? FormattableFlags.ALTERNATE : 0)
							| (upper ? FormattableFlags.UPPERCASE : 0);
						((Formattable) arg).formatTo(to.l == l ? to : new Formatter(to.a, l), f, width, precision);
						return;
					}
					none(ALTERNATE);
					text(to, String.valueOf(arg));
					return;
				case 'h':
					text(to, arg == null ? "null" : Integer.toHexString(arg.hashCode()));
					return;
			}
			if (arg == null) {
				text(to, "null");
				return;
			}
			if (conversion == 'c') {
				text(to, character(arg));
				return;
			}
			sb = new StringBuilder();
			if (conversion == 'd' || conversion == 'o' || conversion == 'x') {
				if (arg instanceof Integer) whole((Integer) arg, 0xffffffffL);
				else if (arg instanceof Long) whole((Long) arg, -1L);
				else if (arg instanceof Short) whole((Short) arg, 0xffff);
				else if (arg instanceof Byte) whole((Byte) arg, 0xff);
				else if (arg instanceof BigInteger) whole((BigInteger) arg);
				else throw mismatch(arg);
			} else if (arg instanceof Double) {
				number((Double) arg);
			} else if (arg instanceof Float) {
				number((Float) arg);
			} else if (arg instanceof BigDecimal && conversion != 'a') {
				BigDecimal v = (BigDecimal) arg;
				sign(v.signum() < 0);
				number(new Digits(v), v.signum() < 0);
			} else {
				throw mismatch(arg);
			}
			justify(to, sb);
		}

		private IllegalFormatConversionException mismatch(Object arg) {
			return new IllegalFormatConversionException(conversion, arg.getClass());
		}

		private String character(Object arg) {
			if (arg instanceof Character) return arg.toString();
			int c;
			if (arg instanceof Integer) c = (Integer) arg;
			else if (arg instanceof Short) c = (Short) arg;
			else if (arg instanceof Byte) c = (Byte) arg;
			else throw mismatch(arg);
			if (!Character.isValidCodePoint(c)) throw new IllegalFormatCodePointException(c);
			return new String(Character.toChars(c));
		}

		private void text(Formatter to, String s) throws IOException {
			if (precision >= 0 && precision < s.length()) s = s.substring(0, precision);
			justify(to, upper ? s.toUpperCase() : s);
		}

		private void justify(Formatter to, CharSequence s) throws IOException {
			int spaces = width - s.length();
			if (has(LEFT)) to.a.append(s);
			if (spaces > 0) {
				StringBuilder b = new StringBuilder(spaces);
				while (spaces-- > 0) b.append(' ');
				to.a.append(b);
			}
			if (!has(LEFT)) to.a.append(s);
		}

		private void sign(boolean negative) {
			if (negative) sb.append(has(PARENTHESES) ? '(' : '-');
			else if (has(PLUS)) sb.append('+');
			else if (has(SPACE)) sb.append(' ');
		}

		private void end(boolean negative) {
			if (negative && has(PARENTHESES)) sb.append(')');
		}

		private void zeros(int n) {
			while (n-- > 0) sb.append('0');
		}

		/** Appends it with commas if asked for, and with zeros before it to fill the width. */
		private void magnitude(String s, int room, boolean negative) {
			if (negative && has(PARENTHESES)) --room;
			int begin = sb.length(), dot = s.indexOf('.');
			if (dot < 0) dot = s.length();
			if (has(GROUP)) {
				for (int i = 0; i < dot; ++i) {
					if (i > 0 && (dot - i) % 3 == 0) sb.append(',');
					sb.append(s.charAt(i));
				}
				sb.append(s, dot, s.length());
			} else {
				sb.append(s);
			}
			if (has(ZERO) && sb.length() < room) {
				char[] zeros = new char[room - sb.length()];
				Arrays.fill(zeros, '0');
				sb.insert(begin, zeros);
			}
		}

		private void whole(long v, long mask) {
			if (conversion == 'd') {
				boolean negative = v < 0;
				sign(negative);
				String s = Long.toString(v);
				magnitude(negative ? s.substring(1) : s, width, negative);
				end(negative);
				return;
			}
			none(PARENTHESES);
			none(SPACE);
			none(PLUS);
			based(conversion == 'x' ? Long.toHexString(v & mask) : Long.toOctalString(v & mask), 0);
		}

		private void based(String s, int more) {
			if (has(ALTERNATE)) sb.append(conversion == 'o' ? "0" : upper ? "0X" : "0x");
			if (has(ZERO)) zeros(width - more - s.length() - sb.length());
			sb.append(upper ? s.toUpperCase() : s);
		}

		private void whole(BigInteger v) {
			boolean negative = v.signum() < 0;
			sign(negative);
			if (conversion == 'd') magnitude(v.abs().toString(), width, negative);
			else based(v.abs().toString(conversion == 'x' ? 16 : 8), negative && has(PARENTHESES) ? 1 : 0);
			end(negative);
		}

		private void number(double v) {
			if (v != v) {
				sb.append(upper ? "NAN" : "NaN");
				return;
			}
			boolean negative = Double.compare(v, 0) < 0;
			sign(negative);
			v = Math.abs(v);
			if (v == Double.POSITIVE_INFINITY) {
				sb.append(upper ? "INFINITY" : "Infinity");
				end(negative);
			} else if (conversion == 'a') {
				hexadecimal(v, negative);
				end(negative);
			} else {
				number(new Digits(v), negative);
			}
		}

		private void number(Digits d, boolean negative) {
			int places = precision < 0 ? 6 : precision;
			boolean plain = conversion == 'f';
			if (conversion == 'g') {
				if (places == 0) places = 1;
				d.keep(places);
				plain = d.isZero() ? d.point == 1 : d.point > -4 && d.point <= places;
				places -= plain ? d.point : 1;
			}
			if (plain) {
				String s = d.plain(places);
				magnitude(places == 0 && has(ALTERNATE) ? s + "." : s, width, negative);
			} else {
				String s = d.scientific(places);
				int e = d.point - 1;
				String exponent = (e < 0 ? "-" : "+") + (e > -10 && e < 10 ? "0" : "") + (e < 0 ? -(long) e : e);
				magnitude(places == 0 && has(ALTERNATE) ? s + "." : s, width == -1 ? -1 : width - exponent.length() - 1, negative);
				sb.append(upper ? 'E' : 'e').append(exponent);
			}
			end(negative);
		}

		private void hexadecimal(double v, boolean negative) {
			int places = precision < 0 ? 0 : precision == 0 ? 1 : precision;
			String s = hex(v, places);
			sb.append(upper ? "0X" : "0x");
			if (has(ZERO)) zeros(width - s.length() - (has(SPACE | PLUS) || negative ? 3 : 2));
			int p = s.indexOf('p');
			sb.append(upper ? s.substring(0, p).toUpperCase() : s.substring(0, p));
			zeros(places - (p - s.indexOf('.') - 1));
			sb.append(upper ? 'P' : 'p').append(s, p + 1, s.length());
		}

		/** With this many hexadecimal places, but without zeros at the end. */
		private static String hex(double v, int places) {
			if (v == 0 || places == 0 || places >= 13) return Double.toHexString(v).substring(2);
			long bits = Double.doubleToLongBits(v), fraction = bits & (1L << 52) - 1;
			int e = (int) (bits >>> 52);
			if (e != 0) {
				fraction |= 1L << 52;
			} else {
				for (e = 1; fraction >>> 52 == 0; --e) fraction <<= 1;
			}
			int cut = 52 - 4 * places;
			long kept = fraction >>> cut, rest = fraction & (1L << cut) - 1, half = 1L << cut - 1;
			if (rest > half || rest == half && (kept & 1) != 0) ++kept;
			if (kept >>> 4 * places == 2) {
				kept >>>= 1;
				++e;
			}
			StringBuilder s = new StringBuilder("1.");
			for (int i = places - 1; i >= 0; --i) {
				s.append(Character.forDigit((int) (kept >>> 4 * i) & 15, 16));
				if ((kept & (1L << 4 * i) - 1) == 0) break;
			}
			return s.append('p').append(e - 1023).toString();
		}
	}

	/** A number that is not negative, as the decimal digits after the point and a power of ten. */
	private static final class Digits {

		private String digits;
		int point;

		/** Those that Double.toString shows. */
		Digits(double v) {
			String s = Double.toString(v);
			int e = s.indexOf('E'), dot = s.indexOf('.'), end = e < 0 ? s.length() : e;
			digits = s.substring(0, dot).concat(s.substring(dot + 1, end));
			point = dot + (e < 0 ? 0 : Integer.parseInt(s.substring(e + 1)));
			int zeros = 0;
			while (zeros < digits.length() && digits.charAt(zeros) == '0') ++zeros;
			if (zeros == digits.length()) {
				digits = "0";
				point = 1;
			} else {
				digits = digits.substring(zeros);
				point -= zeros;
			}
		}

		Digits(BigDecimal v) {
			digits = v.unscaledValue().abs().toString();
			point = digits.length() - v.scale();
		}

		boolean isZero() {
			return digits.equals("0");
		}

		/** Rounds to its first n digits, a half up. */
		void keep(int n) {
			if (n >= digits.length()) return;
			boolean up = n >= 0 && digits.charAt(n) >= '5';
			char[] c = n > 0 ? digits.substring(0, n).toCharArray() : new char[0];
			if (up) {
				int i = n - 1;
				while (i >= 0 && c[i] == '9') c[i--] = '0';
				if (i < 0) {
					digits = "1".concat(new String(c));
					++point;
					return;
				}
				++c[i];
			}
			digits = new String(c);
		}

		private char at(int i) {
			return i >= 0 && i < digits.length() ? digits.charAt(i) : '0';
		}

		String plain(int places) {
			if (isZero()) point = 1;			// 0E+5 is no longer than 0
			keep(point + places);
			StringBuilder s = new StringBuilder();
			if (point <= 0) s.append('0');
			for (int i = 0; i < point; ++i) s.append(at(i));
			if (places > 0) s.append('.');
			for (int i = 0; i < places; ++i) s.append(at(point + i));
			return s.toString();
		}

		String scientific(int places) {
			keep(places + 1);
			StringBuilder s = new StringBuilder().append(at(0));
			if (places > 0) s.append('.');
			for (int i = 1; i <= places; ++i) s.append(at(i));
			return s.toString();
		}
	}
}
