// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Formatter;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/**
 * As in Java 8 (status item 224): a character is a word, and the characters are never
 * shared with another array, as `substring` once did.
 */
public final class String implements java.io.Serializable, CharSequence, Comparable<String> {
	
	public static String valueOf(Object obj) {
		return (obj == null) ? "null" : obj.toString();
	}

	public static String valueOf(boolean b) {
		return b ? "true" : "false";
	}

	public static String valueOf(char c) {
		return new String(new char[] { c }, true);
	}

	public static String valueOf(int i) {
		return Integer.toString(i, 10);
	}
	
	/** The one field: StringInfo, in the linker, writes a literal with its place. */
	final char[] value;

	/** Of this array itself, which nobody else may have. */
	String(char[] own, boolean unused) {
		value = own;
	}
	
	public String() {
		value = "".value;
	}
	
	public String(String original) {
		value = original.value;
	}

	public String(StringBuilder sb) {
		this(sb.value, 0, sb.count);
	}

	public String(int[] codePoints, int offset, int count) {
		if (offset < 0 || count < 0 || offset > codePoints.length - count) throw new StringIndexOutOfBoundsException(offset);
		StringBuilder b = new StringBuilder(count);
		for (int i = offset; i < offset + count; ++i) b.appendCodePoint(codePoints[i]);
		char[] v = new char[b.count];
		b.getChars(0, b.count, v, 0);
		value = v;
	}

	public String(byte[] bytes) {
		this(bytes, 0, bytes.length, Charset.defaultCharset());
	}

	public String(byte[] bytes, int offset, int length) {
		this(bytes, offset, length, Charset.defaultCharset());
	}

	public String(byte[] bytes, Charset charset) {
		this(bytes, 0, bytes.length, charset);
	}

	public String(byte[] bytes, int offset, int length, Charset charset) {
		value = StringCoding.decode(charset, bytes, offset, length);
	}

	public String(byte[] bytes, String charsetName) throws UnsupportedEncodingException {
		this(bytes, 0, bytes.length, charset(charsetName));
	}

	public String(byte[] bytes, int offset, int length, String charsetName) throws UnsupportedEncodingException {
		this(bytes, offset, length, charset(charsetName));
	}

	/** Each character of one byte, and the same upper one. */
	@Deprecated
	public String(byte[] ascii, int hibyte, int offset, int count) {
		if (offset < 0 || count < 0 || offset > ascii.length - count) throw new StringIndexOutOfBoundsException(offset);
		char[] v = new char[count];
		for (int i = 0; i < count; ++i) v[i] = (char) (hibyte << 8 | ascii[offset + i] & 0xff);
		value = v;
	}

	@Deprecated
	public String(byte[] ascii, int hibyte) {
		this(ascii, hibyte, 0, ascii.length);
	}

	private static Charset charset(String name) throws UnsupportedEncodingException {
		if (name == null) throw new NullPointerException("charsetName");
		try {
			return Charset.forName(name);
		} catch (UnsupportedCharsetException e) {
			throw new UnsupportedEncodingException(name);
		} catch (IllegalCharsetNameException e) {
			throw new UnsupportedEncodingException(name);
		}
	}

	public String(char[] ca) {
		int count = ca.length;
		value = new char[count];
		for (int i = 0; i < count; ++i)
			value[i] = ca[i];
	}
	
	public String(StringBuffer sb) {
		int len = sb.length();
		value = new char[len];
		for (int i = 0; i < len; i++)
			value[i] = sb.charAt(i);
	}

	public String(char[] data, int offset, int count)
			throws IndexOutOfBoundsException {

		if (offset < 0)
			throw new StringIndexOutOfBoundsException();
		if (count < 0)
			throw new StringIndexOutOfBoundsException();
		// equivalent to: offset + count < 0 || offset + count > data.length
		if (data.length - offset < count)
			throw new StringIndexOutOfBoundsException();
		value = new char[count];
		// VMSystem.arraycopy(data, offset, value, 0, count);
		//System.out.println("dbg: String constructor");
		// TODO: System.arraycopy produces stack overflow
		for (int i = 0; i < count; i++) {
			value[i] = data[i + offset];
		}
		// System.arraycopy(data, offset, value, 0, count);

	}
	
	public char charAt(int index) {

		if (index < 0 || index >= value.length)
			throw new StringIndexOutOfBoundsException(index);

		return value[index];
	}
	
	public byte[] getBytes() {
		return StringCoding.encode(Charset.defaultCharset(), value);
	}

	/** The lower bytes of these. */
	@Deprecated
	public void getBytes(int srcBegin, int srcEnd, byte[] dst, int dstBegin) {
		if (srcBegin < 0 || srcBegin > srcEnd || srcEnd > value.length) throw new StringIndexOutOfBoundsException();
		while (srcBegin < srcEnd) dst[dstBegin++] = (byte) value[srcBegin++];
	}

	public byte[] getBytes(Charset charset) {
		return StringCoding.encode(charset, value);
	}

	public byte[] getBytes(String charsetName) throws UnsupportedEncodingException {
		return StringCoding.encode(charset(charsetName), value);
	}

	public boolean isEmpty() {
		return value.length == 0;
	}

	public int length() {
		return value.length;
	}
	
	public CharSequence subSequence(int begin, int end) {
		return substring(begin, end);
	}
	
	public String substring(int beginIndex, int endIndex) {
		if (beginIndex < 0 || endIndex > value.length || beginIndex > endIndex)
			throw new StringIndexOutOfBoundsException(beginIndex < 0 ? beginIndex : endIndex > value.length ? endIndex : endIndex - beginIndex);
		if (beginIndex == 0 && endIndex == value.length)
			return this;
		int len = endIndex - beginIndex;
		return new String(value, beginIndex, len);
	}
	
	public void getChars(int srcBegin, int srcEnd, char dst[], int dstBegin) {
		if (srcBegin < 0 || srcBegin > srcEnd || srcEnd > value.length)
			throw new StringIndexOutOfBoundsException();
		for (int i = 0; i < srcEnd - srcBegin; ++i)
			dst[dstBegin + i] = value[srcBegin + i];
	}
	
	public String toString() {
		return this;
	}
	
	public static String valueOf(long l) {
		return Long.toString(l);
	}

	public boolean equals(Object anObject) {
		if (this == anObject) return true;
		if (anObject instanceof String) {
			String s = (String) anObject;
			int n = value.length;
			if (n != s.value.length) return false;
			for (int i = 0; i < n; i++) {
				if (value[i] != s.value[i]) return false;
			}
			return true;
		}
		return false;
	}

	public boolean equalsIgnoreCase(String anotherString) {
		return this == anotherString || anotherString != null && anotherString.value.length == value.length
			&& regionMatches(true, 0, anotherString, 0, value.length);
	}

	public boolean regionMatches(int toffset, String other, int ooffset, int len) {
		return regionMatches(false, toffset, other, ooffset, len);
	}

	public boolean regionMatches(boolean ignoreCase, int toffset, String other, int ooffset, int len) {
		char[] v = value, w = other.value;
		if (ooffset < 0 || toffset < 0 || toffset > (long) v.length - len || ooffset > (long) w.length - len) return false;
		for (int i = 0; i < len; ++i) {
			char a = v[toffset + i], b = w[ooffset + i];
			if (a != b && (!ignoreCase || differ(a, b) != 0)) return false;
		}
		return true;
	}

	/** Their difference but for their case: by capitals and by small ones, as Java does. */
	private static int differ(char a, char b) {
		a = Character.toUpperCase(a);
		b = Character.toUpperCase(b);
		return a == b ? 0 : Character.toLowerCase(a) - Character.toLowerCase(b);
	}

	public static final Comparator<String> CASE_INSENSITIVE_ORDER = new CaseInsensitiveComparator();

	private static class CaseInsensitiveComparator implements Comparator<String>, java.io.Serializable {

		private static final long serialVersionUID = 8575799808933029326L;

		public int compare(String a, String b) {
			char[] v = a.value, w = b.value;
			int n = v.length < w.length ? v.length : w.length;
			for (int i = 0; i < n; ++i) {
				if (v[i] != w[i]) {
					int d = differ(v[i], w[i]);
					if (d != 0) return d;
				}
			}
			return v.length - w.length;
		}
	}

	public int compareToIgnoreCase(String str) {
		return CASE_INSENSITIVE_ORDER.compare(this, str);
	}

	public boolean contentEquals(CharSequence cs) {
		// A StringBuffer must not change meanwhile.
		if (cs instanceof StringBuffer) synchronized (cs) {
			return equals(cs.toString());
		}
		return equals(cs.toString());
	}

	public boolean contentEquals(StringBuffer sb) {
		return contentEquals((CharSequence) sb);
	}

	public char[] toCharArray() {
		char[] result = new char[value.length];
		for (int i = 0; i < value.length; i++) {
			result[i] = value[i];
		}
		return result;
	}

	public int indexOf(int ch) {
		return indexOf(ch, 0);
	}

	public int indexOf(int ch, int fromIndex) {
		if (ch >>> 16 != 0) {
			return Character.isValidCodePoint(ch) ? indexOf(new String(Character.toChars(ch), true), fromIndex) : -1;
		}
		if (fromIndex < 0) fromIndex = 0;
		for (int i = fromIndex; i < value.length; i++) {
			if (value[i] == ch) return i;
		}
		return -1;
	}

	public boolean startsWith(String prefix) {
		return startsWith(prefix, 0);
	}

	public boolean startsWith(String prefix, int toffset) {
		if (toffset < 0 || toffset + prefix.value.length > value.length) return false;
		for (int i = 0; i < prefix.value.length; i++) {
			if (value[toffset + i] != prefix.value[i]) return false;
		}
		return true;
	}

	public boolean endsWith(String suffix) {
		int off = value.length - suffix.value.length;
		if (off < 0) return false;
		for (int i = 0; i < suffix.value.length; i++) {
			if (value[off + i] != suffix.value[i]) return false;
		}
		return true;
	}

	public String replace(char from, char to) {
		char[] c = toCharArray();
		for (int i = 0; i < c.length; ++i) if (c[i] == from) c[i] = to;
		return new String(c, true);
	}

	public String toUpperCase() {
		char[] buf = new char[value.length];
		boolean same = true;
		int longer = 0;
		for (int i = 0; i < value.length; i++) {
			char c = value[i], u = c < 'a' ? c : (char) CharacterData.toUpperCase(c);
			if (u != c) same = false;
			if (c == '\u00df') ++longer;
			buf[i] = u;
		}
		if (longer == 0) return same ? this : new String(buf, true);
		// A sharp s becomes two characters.
		char[] all = new char[buf.length + longer];
		for (int i = 0, n = 0; i < buf.length; ++i) {
			if (buf[i] == '\u00df') all[n++] = buf[i] = 'S';
			all[n++] = buf[i];
		}
		return new String(all, true);
	}

	public String toLowerCase() {
		char[] buf = new char[value.length];
		boolean same = true;
		for (int i = 0; i < value.length; i++) {
			char c = value[i], l = c < 'A' ? c : (char) CharacterData.toLowerCase(c);
			if (l != c) same = false;
			buf[i] = l;
		}
		return same ? this : new String(buf, true);
	}

	public String toUpperCase(Locale locale) {
		Objects.requireNonNull(locale);
		return toUpperCase();
	}

	public String toLowerCase(Locale locale) {
		Objects.requireNonNull(locale);
		return toLowerCase();
	}

	public String trim() {
		int start = 0;
		int end = value.length;
		while (start < end && value[start] <= ' ') start++;
		while (end > start && value[end - 1] <= ' ') end--;
		if (start == 0 && end == value.length) return this;
		return substring(start, end);
	}

	public int compareTo(String other) {
		int n = Math.min(length(), other.length());
		for (int i = 0; i < n; ++i) {
			int d = charAt(i) - other.charAt(i);
			if (d != 0) return d;
		}
		return length() - other.length();
	}

	public int hashCode() {
		int h = 0;
		for (int i = 0; i < value.length; i++) {
			h = 31 * h + value[i];
		}
		return h;
	}

	public String substring(int beginIndex) {
		return substring(beginIndex, value.length);
	}

	public int lastIndexOf(int ch) {
		return lastIndexOf(ch, value.length - 1);
	}

	public int lastIndexOf(int ch, int fromIndex) {
		if (ch >>> 16 != 0) {
			return Character.isValidCodePoint(ch) ? lastIndexOf(new String(Character.toChars(ch), true), fromIndex) : -1;
		}
		for (int i = fromIndex < value.length ? fromIndex : value.length - 1; i >= 0; i--) {
			if (value[i] == ch) return i;
		}
		return -1;
	}

	public int indexOf(String str) {
		return indexOf(value, value.length, str.value, 0);
	}

	public int indexOf(String str, int fromIndex) {
		return indexOf(value, value.length, str.value, fromIndex);
	}

	/** Where in v's first n characters w begins, from there on; for the builders too. */
	static int indexOf(char[] v, int n, char[] w, int from) {
		if (from < 0) from = 0;
		if (w.length == 0) return from < n ? from : n;
		char first = w[0];
		for (int last = n - w.length; from <= last; ++from) {
			if (v[from] == first) {
				int i = 1;
				while (i < w.length && v[from + i] == w[i]) ++i;
				if (i == w.length) return from;
			}
		}
		return -1;
	}

	public int lastIndexOf(String str) {
		return lastIndexOf(value, value.length, str.value, value.length);
	}

	public int lastIndexOf(String str, int fromIndex) {
		return lastIndexOf(value, value.length, str.value, fromIndex);
	}

	static int lastIndexOf(char[] v, int n, char[] w, int from) {
		if (from > n - w.length) from = n - w.length;
		for (; from >= 0; --from) {
			int i = 0;
			while (i < w.length && v[from + i] == w[i]) ++i;
			if (i == w.length) return from;
		}
		return -1;
	}

	public boolean contains(CharSequence s) {
		return indexOf(s.toString()) >= 0;
	}

	public String concat(String str) {
		int n = value.length, m = str.value.length;
		if (m == 0) return this;
		char[] v = new char[n + m];
		getChars(0, n, v, 0);
		str.getChars(0, m, v, n);
		return new String(v, true);
	}

	public String replace(CharSequence target, CharSequence replacement) {
		String from = target.toString(), to = replacement.toString();
		int at = indexOf(from);
		if (at < 0) return this;
		StringBuilder b = new StringBuilder(value.length + 16);
		int done = 0;
		while (at >= 0) {
			b.append(value, done, at - done).append(to);
			done = at + from.value.length;
			if (from.value.length == 0) {
				// Nothing is found between any two characters, and at both ends.
				if (at == value.length) break;
				b.append(value[at++]);
				done = at;
			} else {
				at = indexOf(from, done);
			}
		}
		return b.append(value, done, value.length - done).toString();
	}

	public static String join(CharSequence delimiter, CharSequence... elements) {
		Objects.requireNonNull(elements);
		StringJoiner joiner = new StringJoiner(delimiter);
		for (CharSequence cs : elements) joiner.add(cs);
		return joiner.toString();
	}

	public static String join(CharSequence delimiter, Iterable<? extends CharSequence> elements) {
		Objects.requireNonNull(elements);
		StringJoiner joiner = new StringJoiner(delimiter);
		for (CharSequence cs : elements) joiner.add(cs);
		return joiner.toString();
	}

	public String intern() {
		return Interned.of(this);
	}

	public int codePointAt(int index) {
		if (index < 0 || index >= value.length) throw new StringIndexOutOfBoundsException(index);
		return Character.codePointAt(value, index);
	}

	public int codePointBefore(int index) {
		if (index < 1 || index > value.length) throw new StringIndexOutOfBoundsException(index);
		return Character.codePointBefore(value, index);
	}

	public int codePointCount(int beginIndex, int endIndex) {
		return Character.codePointCount(this, beginIndex, endIndex);
	}

	public int offsetByCodePoints(int index, int codePointOffset) {
		return Character.offsetByCodePoints(this, index, codePointOffset);
	}

	public static String valueOf(char[] data) {
		return new String(data);
	}

	public static String valueOf(char[] data, int offset, int count) {
		return new String(data, offset, count);
	}

	public static String copyValueOf(char[] data) {
		return new String(data);
	}

	public static String copyValueOf(char[] data, int offset, int count) {
		return new String(data, offset, count);
	}

	public static String valueOf(float f) {
		return Float.toString(f);
	}

	public static String valueOf(double d) {
		return Double.toString(d);
	}

	public static String format(String format, Object... args) {
		return new Formatter().format(format, args).toString();
	}

	public static String format(Locale l, String format, Object... args) {
		return new Formatter(l).format(format, args).toString();
	}

	public String[] split(String regex) {
		return split(regex, 0);
	}

	public String[] split(String regex, int limit) {
		// One plain character, or one after a backslash, needs no regular expression.
		char[] x = regex.value;
		char c = x.length == 0 ? 0 : x[x.length - 1];
		boolean plain = x.length == 1 && ".$|()[{^?*+\\".indexOf(c) < 0
			|| x.length == 2 && x[0] == '\\' && !(c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z');
		if (!plain || Character.isSurrogate(c)) return Pattern.compile(regex).split(this, limit);
		ArrayList<String> list = new ArrayList<String>();
		int off = 0, next;
		while ((next = indexOf(c, off)) >= 0 && (limit <= 0 || list.size() < limit - 1)) {
			list.add(substring(off, next));
			off = next + 1;
		}
		if (off == 0) return new String[] { this };
		list.add(substring(off));
		int n = list.size();
		if (limit == 0) while (n > 0 && list.get(n - 1).isEmpty()) --n;
		String[] result = new String[n];
		for (int i = 0; i < n; ++i) result[i] = list.get(i);
		return result;
	}

	public boolean matches(String regex) {
		return Pattern.matches(regex, this);
	}

	public String replaceFirst(String regex, String replacement) {
		return Pattern.compile(regex).matcher(this).replaceFirst(replacement);
	}

	public String replaceAll(String regex, String replacement) {
		return Pattern.compile(regex).matcher(this).replaceAll(replacement);
	}
}
