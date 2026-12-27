// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

/** As in Java 8 (status item 224), without the AbstractStringBuilder behind it. */
public final class StringBuilder implements java.io.Serializable, Appendable, CharSequence {
	int count;
	char[] value;
	private static final int DEFAULT_CAPACITY = 16;

	public StringBuilder() {
		this(DEFAULT_CAPACITY);
	}

	public StringBuilder(int capacity) {
		value = new char[capacity];
	}

	public StringBuilder(String str) {
		count = str.length();
		value = new char[count + DEFAULT_CAPACITY];
		str.getChars(0, count, value, 0);
	}

	public StringBuilder(CharSequence seq) {
		this(seq.toString());
	}

	public int capacity() {
		return value.length;
	}

	public void trimToSize() {
		if (count == value.length) return;
		char[] v = new char[count];
		getChars(0, count, v, 0);
		value = v;
	}

	public void ensureCapacity(int minimumCapacity) {
		if (minimumCapacity > value.length) {
			int max = value.length * 2 + 2;
			minimumCapacity = (minimumCapacity < max ? max : minimumCapacity);
			char[] nb = new char[minimumCapacity];
			System.arraycopy(value, 0, nb, 0, count);
			value = nb;
		}
	}

	public StringBuilder append(Object obj) {
		return append(String.valueOf(obj));
	}

	public StringBuilder append(boolean b) {
		return append(b ? "true" : "false");
	}

	public StringBuilder append(long lng) {
		return (int) lng == lng ? append((int) lng) : append(String.valueOf(lng));
	}

	public StringBuilder append(float f) {
		return append(Float.toString(f));
	}

	public StringBuilder append(double d) {
		return append(Double.toString(d));
	}

	public StringBuilder append(String str) {
		if (str == null)
			str = "null";
		int len = str.length();
		ensureCapacity(count + len);
		str.getChars(0, len, value, count);
		count += len;
		return this;
	}

	/** Straight into its place, for a String would be two objects more. */
	public StringBuilder append(int inum) {
		if (inum == Integer.MIN_VALUE) return append("-2147483648");
		ensureCapacity(count + 11);
		if (inum < 0) {
			value[count++] = '-';
			inum = -inum;
		}
		count = Integer.digits(inum, Integer.first(inum), value, count);
		return this;
	}

	public StringBuilder append(char c) {
		ensureCapacity(count + 1);
		value[count++] = c;
		return this;
	}

	public StringBuilder append(char[] str) {
		return append(str, 0, str.length);
	}

	public StringBuilder append(char[] str, int offset, int len) {
		ensureCapacity(count + len);
		for (int i = 0; i < len; i++) {
			value[count + i] = str[offset + i];
		}
		count += len;
		return this;
	}

	public StringBuilder append(CharSequence s) {
		return append(String.valueOf(s));
	}

	public StringBuilder append(CharSequence s, int start, int end) {
		if (s == null) s = "null";
		if (start < 0 || start > end || end > s.length()) {
			throw new IndexOutOfBoundsException("start " + start + ", end " + end + ", s.length() " + s.length());
		}
		ensureCapacity(count + end - start);
		while (start < end) value[count++] = s.charAt(start++);
		return this;
	}

	public StringBuilder append(StringBuffer sb) {
		return append(String.valueOf(sb));
	}

	public StringBuilder appendCodePoint(int codePoint) {
		if (codePoint >>> 16 == 0) return append((char) codePoint);
		return append(Character.toChars(codePoint));
	}

	public int length() {
		return count;
	}

	public char charAt(int index) {
		if (index < 0 || index >= count)
			throw new StringIndexOutOfBoundsException(index);
		return value[index];
	}

	public void setCharAt(int index, char ch) {
		if (index < 0 || index >= count)
			throw new StringIndexOutOfBoundsException(index);
		value[index] = ch;
	}

	public String toString() {
		return new String(value, 0, count);
	}

	public void setLength(int newLength) {
		if (newLength < 0) throw new StringIndexOutOfBoundsException();
		ensureCapacity(newLength);
		if (newLength > count) {
			for (int i = count; i < newLength; i++) {
				value[i] = '\0';
			}
		}
		count = newLength;
	}

	public StringBuilder insert(int offset, char c) {
		if (offset < 0 || offset > count)
			throw new StringIndexOutOfBoundsException(offset);
		ensureCapacity(count + 1);
		for (int i = count; i > offset; i--)
			value[i] = value[i - 1];
		value[offset] = c;
		count++;
		return this;
	}

	public StringBuilder insert(int offset, String str) {
		if (offset < 0 || offset > count)
			throw new StringIndexOutOfBoundsException(offset);
		if (str == null) str = "null";
		int len = str.length();
		ensureCapacity(count + len);
		for (int i = count - 1; i >= offset; i--)
			value[i + len] = value[i];
		str.getChars(0, len, value, offset);
		count += len;
		return this;
	}

	public StringBuilder delete(int start, int end) {
		if (start < 0 || start > count || start > end)
			throw new StringIndexOutOfBoundsException();
		if (end > count) end = count;
		int len = end - start;
		if (len > 0) {
			for (int i = start; i < count - len; i++) {
				value[i] = value[i + len];
			}
			count -= len;
		}
		return this;
	}

	public StringBuilder deleteCharAt(int index) {
		if (index < 0 || index >= count) throw new StringIndexOutOfBoundsException(index);
		return delete(index, index + 1);
	}

	public StringBuilder replace(int start, int end, String str) {
		if (start < 0 || start > count || start > end) throw new StringIndexOutOfBoundsException(start);
		if (end > count) end = count;
		int len = str.length(), more = len - (end - start);
		ensureCapacity(count + more);
		if (more > 0) for (int i = count - 1; i >= end; --i) value[i + more] = value[i];
		if (more < 0) for (int i = end; i < count; ++i) value[i + more] = value[i];
		str.getChars(0, len, value, start);
		count += more;
		return this;
	}

	public StringBuilder insert(int offset, Object obj) {
		return insert(offset, String.valueOf(obj));
	}

	public StringBuilder insert(int offset, char[] str) {
		return insert(offset, String.valueOf(str));
	}

	public StringBuilder insert(int index, char[] str, int offset, int len) {
		return insert(index, String.valueOf(str, offset, len));
	}

	public StringBuilder insert(int dstOffset, CharSequence s) {
		return insert(dstOffset, String.valueOf(s));
	}

	public StringBuilder insert(int dstOffset, CharSequence s, int start, int end) {
		return insert(dstOffset, String.valueOf(s).substring(start, end));
	}

	public StringBuilder insert(int offset, boolean b) {
		return insert(offset, String.valueOf(b));
	}

	public StringBuilder insert(int offset, int i) {
		return insert(offset, String.valueOf(i));
	}

	public StringBuilder insert(int offset, long l) {
		return insert(offset, String.valueOf(l));
	}

	public StringBuilder insert(int offset, float f) {
		return insert(offset, String.valueOf(f));
	}

	public StringBuilder insert(int offset, double d) {
		return insert(offset, String.valueOf(d));
	}

	public int indexOf(String str) {
		return String.indexOf(value, count, str.value, 0);
	}

	public int indexOf(String str, int fromIndex) {
		return String.indexOf(value, count, str.value, fromIndex);
	}

	public int lastIndexOf(String str) {
		return String.lastIndexOf(value, count, str.value, count);
	}

	public int lastIndexOf(String str, int fromIndex) {
		return String.lastIndexOf(value, count, str.value, fromIndex);
	}

	/** Two that are one character together keep their order. */
	public StringBuilder reverse() {
		boolean pairs = false;
		for (int i = 0, j = count - 1; i <= j; ++i, --j) {
			char a = value[i], b = value[j];
			value[i] = b;
			value[j] = a;
			if (Character.isSurrogate(a) || Character.isSurrogate(b)) pairs = true;
		}
		if (pairs) for (int i = 0; i < count - 1; ++i) {
			char low = value[i], high = value[i + 1];
			if (Character.isSurrogatePair(high, low)) {
				value[i++] = high;
				value[i] = low;
			}
		}
		return this;
	}

	public String substring(int start) {
		return substring(start, count);
	}

	public String substring(int start, int end) {
		if (start < 0 || end > count || start > end) {
			throw new StringIndexOutOfBoundsException(start < 0 ? start : end > count ? end : end - start);
		}
		return new String(value, start, end - start);
	}

	public CharSequence subSequence(int start, int end) {
		return substring(start, end);
	}

	public void getChars(int srcBegin, int srcEnd, char[] dst, int dstBegin) {
		if (srcBegin < 0) throw new StringIndexOutOfBoundsException(srcBegin);
		if (srcEnd < 0 || srcEnd > count) throw new StringIndexOutOfBoundsException(srcEnd);
		if (srcBegin > srcEnd) throw new StringIndexOutOfBoundsException("srcBegin > srcEnd");
		while (srcBegin < srcEnd) dst[dstBegin++] = value[srcBegin++];
	}

	public int codePointAt(int index) {
		if (index < 0 || index >= count) throw new StringIndexOutOfBoundsException(index);
		return Character.codePointAt(value, index, count);
	}

	public int codePointBefore(int index) {
		if (index < 1 || index > count) throw new StringIndexOutOfBoundsException(index);
		return Character.codePointBefore(value, index);
	}

	public int codePointCount(int beginIndex, int endIndex) {
		return Character.codePointCount(this, beginIndex, endIndex);
	}

	public int offsetByCodePoints(int index, int codePointOffset) {
		return Character.offsetByCodePoints(this, index, codePointOffset);
	}
}
