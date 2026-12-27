// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.StringJoiner;
import java.util.StringTokenizer;

/** String, its builders and Character (status item 224, step 5.4). */
public class Strings {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	private static String caught(Runnable r) {
		try {
			r.run();
			return "nothing";
		} catch (RuntimeException e) {
			return e.getClass().getSimpleName();
		}
	}

	private static String bytes(byte[] b) {
		StringBuilder s = new StringBuilder();
		for (byte x : b) s.append(Integer.toHexString(x & 0xff)).append(' ');
		return s.toString().trim();
	}

	private static void strings() {
		String s = "Hello, World";
		p("parts", s.substring(7) + "|" + s.substring(0, 5) + "|" + s.subSequence(3, 5) + "|" + s.charAt(4) + "|" + s.length());
		p("found", s.indexOf('o') + " " + s.indexOf('o', 5) + " " + s.lastIndexOf('o') + " " + s.lastIndexOf('o', 7) + " " + s.indexOf("lo") + " "
			+ s.indexOf("l", 4) + " " + s.lastIndexOf("l") + " " + s.lastIndexOf("l", 5) + " " + s.indexOf("") + " " + s.indexOf("xyz"));
		p("asked", s.contains("World") + " " + s.startsWith("Hell") + " " + s.startsWith("World", 7) + " " + s.endsWith("ld") + " " + "".isEmpty() + " " + s.contentEquals(new StringBuilder(s)));

		p("changed", s.replace('l', 'L') + " " + s.replace("l", "[l]") + " " + s.replace("", "-") + " " + s.toUpperCase() + " " + s.toLowerCase()
			+ " " + "  x y ".trim() + "|" + s.concat("!") + " " + "aaa".replace("aa", "b"));
		p("compared", "a".compareTo("b") + " " + "abc".compareTo("ab") + " " + "ABC".compareToIgnoreCase("abd") + " " + "ABC".equalsIgnoreCase("abc")
			+ " " + "ABC".equals("abc") + " " + "xABCx".regionMatches(true, 1, "abc", 0, 3) + " " + "B".compareTo("a"));
		String[] some = { "b", "C", "a", "B" };
		Arrays.sort(some, String.CASE_INSENSITIVE_ORDER);
		p("sorted", String.join(" ", some));
		p("joined", String.join(", ", "a", "b", "c") + " " + String.join("-", Arrays.asList("x", null)) + " " + new StringJoiner("/", "<", ">").add("1").add("2")
			+ " " + new StringJoiner("/", "<", ">") + " " + new StringJoiner(",").setEmptyValue("none"));
		p("split", Arrays.toString("a,b,,c,,".split(",")) + Arrays.toString("a,b,,c,,".split(",", -1)) + Arrays.toString("a,b,c".split(",", 2))
			+ Arrays.toString("a.b".split("\\.")) + Arrays.toString("".split(",")) + Arrays.toString("a1b22c".split("[0-9]+")));
		StringTokenizer t = new StringTokenizer("one two;three", " ;", true);
		StringBuilder all = new StringBuilder().append(t.countTokens());
		while (t.hasMoreTokens()) all.append('[').append(t.nextToken()).append(']');
		p("tokens", all);
		p("made", new String(new char[] { 'a', 'b', 'c' }, 1, 2) + " " + String.valueOf(new char[] { 'x', 'y' }) + " " + String.copyValueOf(new char[] { 'z' })
			+ " " + new String("copy") + " " + String.valueOf((Object) null) + " " + new String(new StringBuffer("buffer")) + new String(new int[] { 65, 0x1F600 }, 0, 2).length());
		p("hash", s.hashCode() + " " + "".hashCode() + " " + s.hashCode() + " " + "中￿".hashCode());
		String made = new StringBuilder("Hel").append("lo").toString();
		p("interned", (made == "Hello") + " " + (made.intern() == "Hello") + " " + (new String("one of a kind").intern() == new String("one of a kind").intern()));
		p("out of bounds", caught(() -> s.charAt(12)) + " " + caught(() -> s.substring(5, 4)) + " " + caught(() -> s.substring(-1)));
	}

	private static void encoded() {
		String s = "aé€😀";
		p("UTF-8", bytes(s.getBytes(StandardCharsets.UTF_8)));
		p("Latin-1 and ASCII", bytes(s.getBytes(StandardCharsets.ISO_8859_1)) + " " + bytes(s.getBytes(StandardCharsets.US_ASCII)));
		p("UTF-16", bytes(s.getBytes(StandardCharsets.UTF_16BE)) + " " + bytes("a".getBytes(StandardCharsets.UTF_16LE)));
		p("and back", new String(s.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8).equals(s) + " "
			+ new String(s.getBytes(StandardCharsets.UTF_16BE), StandardCharsets.UTF_16BE).equals(s) + " "
			+ (int) new String(new byte[] { (byte) 0xe9 }, StandardCharsets.ISO_8859_1).charAt(0));
		String bad = new String(new byte[] { 'a', (byte) 0xc3, 'b', (byte) 0xff, (byte) 0xe2, (byte) 0x82 }, StandardCharsets.UTF_8);
		StringBuilder codes = new StringBuilder();
		for (char c : bad.toCharArray()) codes.append((int) c).append(' ');
		p("malformed", codes);
		StringBuilder never = new StringBuilder();
		for (int first : new int[] { 0xc080, 0xe08080, 0xeda080, 0xefbfbf, 0xf0808080, 0xf0908080, 0xf48fbfbf, 0xf4908080, 0xf5808080 }) {
			byte[] b = { (byte) (first >> 24), (byte) (first >> 16), (byte) (first >> 8), (byte) first };
			for (char c : new String(b, StandardCharsets.UTF_8).toCharArray()) never.append(Integer.toHexString(c)).append(' ');
			never.append('|');
		}
		p("too long, half a pair, too large", never);
		try {
			p("by name", bytes("é".getBytes("UTF-8")) + " " + new String(new byte[] { 72, 105 }, "US-ASCII"));
			"x".getBytes("no-such");
		} catch (java.io.UnsupportedEncodingException e) {
			p("no such charset", e.getMessage());
		}
		p("code points", s.codePointAt(3) + " " + s.codePointCount(0, s.length()) + " " + s.offsetByCodePoints(0, 4) + " " + s.codePointBefore(5)
			+ " " + Character.toChars(0x1F600).length + " " + Character.charCount(0x20ac) + " " + Character.isSurrogatePair('\ud83d', '\ude00'));
	}

	private static void builders() {
		StringBuilder b = new StringBuilder("abc");
		b.append(1).append('x').append(2.5).append(true).append((Object) null).append(new char[] { 'q' }).append("wxyz", 1, 3).append(9L).append(1.5f);
		p("appended", b);
		b.insert(0, "<").insert(1, 42).insert(3, 'c').insert(4, false).insert(b.length(), 1.25);
		p("inserted", b);
		p("deleted", new StringBuilder("0123456789").delete(2, 5).deleteCharAt(0).append('!') + " " + new StringBuilder("abc").delete(1, 99));
		p("replaced", new StringBuilder("0123456789").replace(2, 5, "-").reverse() + " " + new StringBuilder("a😀b").reverse().codePointAt(1));
		p("found in it", b.indexOf("c") + " " + b.lastIndexOf("c") + " " + b.charAt(2) + " " + b.substring(3, 5));
		b.setLength(3);
		b.setCharAt(1, 'Z');
		p("shortened", b + " " + b.length() + " " + (b.capacity() >= 3));
		StringBuffer f = new StringBuffer();
		f.append(-12).append(Integer.MIN_VALUE).append(Long.MIN_VALUE).append("s").insert(0, 7).reverse();
		p("a buffer", f);
	}

	private static void characters() {
		StringBuilder s = new StringBuilder();
		for (int c = 0; c < 256; ++c) {
			int k = (Character.isLetter(c) ? 1 : 0) + (Character.isDigit(c) ? 2 : 0) + (Character.isUpperCase(c) ? 4 : 0) + (Character.isLowerCase(c) ? 8 : 0)
				+ (Character.isWhitespace(c) ? 16 : 0) + (Character.isSpaceChar(c) ? 32 : 0) + (Character.isISOControl(c) ? 64 : 0) + (Character.isLetterOrDigit(c) ? 128 : 0)
				+ (Character.isJavaIdentifierStart(c) ? 256 : 0) + (Character.isJavaIdentifierPart(c) ? 512 : 0) + (Character.isAlphabetic(c) ? 1024 : 0);
			s.append(Integer.toString(k + 2048 * Character.getType(c), 36)).append(c % 32 == 31 ? '\n' : ' ');
		}
		p("each of Latin-1", s);
		s = new StringBuilder();
		for (int c = 0; c < 256; ++c) {
			int u = Character.toUpperCase(c), l = Character.toLowerCase(c);
			if (u != c || l != c) s.append(Integer.toHexString(u)).append(Integer.toHexString(l));
		}
		p("upper and lower", s);
		p("digits", Character.digit('7', 10) + " " + Character.digit('f', 16) + " " + Character.digit('F', 15) + " " + Character.digit('z', 36) + " " + Character.forDigit(11, 16)
			+ " " + Character.getNumericValue('a') + " " + Character.getNumericValue('-') + " " + Character.isDefined('a') + " " + Character.reverseBytes('ሴ'));
		p("ÄÖüß in capitals", "ÄÖüß".toUpperCase() + " " + "ÄÖü".toLowerCase());
	}

	private static void numbers() {
		p("written", Integer.toHexString(-1) + " " + Integer.toOctalString(8) + " " + Integer.toBinaryString(10) + " " + Integer.toString(-255, 16) + " " + Long.toHexString(-1L)
			+ " " + Long.toBinaryString(5) + " " + Long.toString(-255, 36) + " " + Integer.toUnsignedString(-1) + " " + Long.toUnsignedString(-1L)
			+ " " + 5000000000L + " " + -1000000000001L + " " + Long.MAX_VALUE + " " + 1000000000000000000L + " " + 100200300 + " " + -10 + " " + Integer.MIN_VALUE);
		p("read", Integer.parseInt("-123") + " " + Integer.parseInt("+7") + " " + Integer.parseInt("zz", 36) + " " + Integer.valueOf("80") + " " + Integer.decode("0x1F")
			+ " " + Integer.decode("-010") + " " + Long.parseLong("-9223372036854775808") + " " + Short.parseShort("-32768") + " " + Byte.parseByte("7f", 16)
			+ " " + Boolean.parseBoolean("TRUE") + " " + Integer.parseUnsignedInt("4294967295"));
		p("refused", caught(() -> Integer.parseInt("")) + " " + caught(() -> Integer.parseInt("12x")) + " " + caught(() -> Integer.parseInt("2147483648")) + " "
			+ caught(() -> Integer.parseInt(null)) + " " + caught(() -> Byte.parseByte("128")) + " " + caught(() -> Long.parseLong("9223372036854775808")));
		try {
			Integer.parseInt("1o");
		} catch (NumberFormatException e) {
			p("said", e.getMessage());
		}
		p("bits", Integer.bitCount(255) + " " + Integer.reverse(1) + " " + Integer.highestOneBit(100) + " " + Integer.numberOfLeadingZeros(1) + " " + Integer.numberOfTrailingZeros(8)
			+ " " + Integer.rotateLeft(1, 33) + " " + Integer.reverseBytes(1) + " " + Integer.signum(-5) + " " + Long.bitCount(-1L) + " " + Long.reverse(1L) + " " + Long.numberOfTrailingZeros(256L)
			+ " " + Long.numberOfLeadingZeros(1L) + " " + Long.highestOneBit(1000L) + " " + Long.rotateRight(1L, 1));
		p("unsigned", Integer.compareUnsigned(-1, 1) + " " + Integer.divideUnsigned(-1, 10) + " " + Integer.remainderUnsigned(-1, 10) + " " + Long.divideUnsigned(-1L, 10) + " " + Long.remainderUnsigned(-1L, 10)
			+ " " + Integer.toUnsignedLong(-1) + " " + Byte.toUnsignedInt((byte) -1) + " " + Short.toUnsignedInt((short) -1));
		p("their classes", int.class + " " + Integer.TYPE.getName() + " " + double[].class.getComponentType() + " " + void.class + " " + Integer.SIZE + " " + Long.BYTES + " " + int.class.isPrimitive());
	}

	public static void main(String[] args) {
		strings();
		encoded();
		builders();
		characters();
		numbers();
	}
}
