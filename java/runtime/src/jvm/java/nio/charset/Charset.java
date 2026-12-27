// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.nio.charset;

/**
 * The six charsets that every Java has, and no other (status item 224). String and the
 * readers and writers turn characters into bytes with them; CharsetEncoder and
 * CharsetDecoder are not here. The default is UTF-8, as it is in Java since 18.
 */
public final class Charset implements Comparable<Charset> {

	private static final Charset[] ALL = {
		new Charset("UTF-8", "UTF8"), new Charset("ISO-8859-1", "ISO8859_1", "LATIN1", "L1", "ISO_8859-1", "ISO8859-1"),
		new Charset("US-ASCII", "ASCII", "ISO646-US", "ASCII7"), new Charset("UTF-16", "UTF_16", "UTF16"),
		new Charset("UTF-16BE", "UTF_16BE"), new Charset("UTF-16LE", "UTF_16LE") };

	private final String name;
	private final String[] others;

	private Charset(String name, String... others) {
		this.name = name;
		this.others = others;
	}

	private static Charset find(String name) {
		if (name == null) throw new IllegalArgumentException("Null charset name");
		if (name.isEmpty()) throw new IllegalCharsetNameException(name);
		for (int i = 0; i < name.length(); ++i) {
			char c = name.charAt(i);
			boolean plain = c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
			if (!plain && (i == 0 || "-+:_.".indexOf(c) < 0)) throw new IllegalCharsetNameException(name);
		}
		for (Charset c : ALL) {
			if (c.name.equalsIgnoreCase(name)) return c;
			for (String o : c.others) if (o.equalsIgnoreCase(name)) return c;
		}
		return null;
	}

	public static boolean isSupported(String charsetName) {
		return find(charsetName) != null;
	}

	public static Charset forName(String charsetName) {
		Charset c = find(charsetName);
		if (c == null) throw new UnsupportedCharsetException(charsetName);
		return c;
	}

	public static Charset defaultCharset() {
		return ALL[0];
	}

	public String name() {
		return name;
	}

	public String displayName() {
		return name;
	}

	public boolean canEncode() {
		return true;
	}

	public int compareTo(Charset that) {
		return name.compareToIgnoreCase(that.name);
	}

	public int hashCode() {
		return name.hashCode();
	}

	public boolean equals(Object o) {
		return this == o;
	}

	public String toString() {
		return name;
	}
}
