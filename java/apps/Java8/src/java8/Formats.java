// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Formattable;
import java.util.Formatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Numbers written and read, and regular expressions (status item 224, step 5.4). */
public class Formats {

	private static void f(String format, Object... args) {
		try {
			System.out.println(format + " = [" + String.format(format, args) + "]");
		} catch (RuntimeException e) {
			System.out.println(format + " : " + e);
		}
	}

	private static void formats() {
		f("%d %5d|%-5d|%05d|%+d|% d|%,d|%(d", 42, 42, 42, -42, 42, 42, 1234567, -5);
		f("%x %X %#x %08x %o %#o %x %x", 255, 255, 255, -1, 8, 8, (byte) -1, -1L);
		f("%d %,d %x %+,014d", new BigInteger("123456789012345678901234567890"), new BigInteger("-1234567890123"), new BigInteger("-255"), 1234567);
		f("%f %.2f %.0f %10.3f|%-10.1f|%010.2f|%+.1f|%,.2f|%(.1f|%#.0f", 1.5, 2.675, 2.5, Math.PI, 0.05, -3.14159, 0.25, 9876543.215, -1.0, 3.0);
		f("%e %.3e %E %12.2e|%g %g %g %.3g %G", 12345.678, 0.00012345, 1e100, -5e-324, 0.0001, 123456.0, 1234567.0, 0.0000123, 1e-10);
		f("%f %e %g %.3f %a %a %.2a", Double.NaN, Double.NEGATIVE_INFINITY, 0.0, -0.0, 1.0, 0.1f, 1.999);
		f("%.3f %.10f %e %g %,.1f", new BigDecimal("2.0005"), new BigDecimal("1").divide(new BigDecimal("8")), new BigDecimal("123456789.12345"), new BigDecimal("0.00001"), new BigDecimal("1234567.89"));
		f("%s %S %10s|%-10s|%.3s|%s %s", "text", "text", "right", "left", "cut off", null, 'c');
		f("%c %C %c %b %B %b %h %n%%|%5%|", 'a', 'b', 0x20ac, true, null, "x", "hash");
		f("%2$s %1$s %<s %s %s", "a", "b");
		f("%s %s", "only one");
		f("%d", "text");
		f("%q", 1);
		f("%-d", 1);
		f("%-05d", 1);
		f("%#s", "x");
		f("%.2d", 1);
		f("%,x", 1);
		f("%--5d", 1);
		f("%", 1);
		f("%c", 0x110000);
		Formattable own = (to, flags, width, precision) -> to.format("own %d %d %d", flags, width, precision);
		f("%s %-#8.3S", own, own);
		StringBuilder b = new StringBuilder("so far: ");
		Formatter to = new Formatter(b);
		to.format("%d", 1).format(Locale.GERMANY, "%s", "more");
		to.close();
		System.out.println(b);
		try {
			to.format("x");
		} catch (IllegalStateException e) {
			System.out.println(e.getClass().getSimpleName());
		}
		System.out.printf("%s and %.1f%n", "printed", 2.25);
	}

	private static void read() {
		StringBuilder s = new StringBuilder("read:");
		for (String t : new String[] { "1", " -2.5e3 ", ".5", "5.", "1e400", "-1e-400", "4.9e-324", "2.4703282292062327e-324", "2.4703282292062328e-324", "1.7976931348623157e308", "1.7976931348623159e308",
				"9007199254740993", "9007199254740993.0000001", "0.1", "123456789012345678901234567890", "NaN", "-Infinity", "0x1.8p1", "0x1p-1074", "1f", "1D", "2.2250738585072012e-308",
				"", " ", "1x", "1e", "--1", "0x1", "1,5", "." }) {
			try {
				s.append(' ').append(Double.parseDouble(t));
			} catch (NumberFormatException e) {
				s.append(" (").append(e.getMessage()).append(')');
			}
		}
		System.out.println(s);
		// Exactly between two doubles, but for a digit a thousand places on.
		StringBuilder half = new StringBuilder("9007199254740993.");
		for (int i = 0; i < 1000; ++i) half.append('0');
		System.out.println("between two: " + Double.parseDouble(half.toString()) + " " + Double.parseDouble(half.append('1').toString()) + " " + Double.parseDouble(half.append("e-1").toString()));
		s = new StringBuilder("as floats:");
		for (String t : new String[] { "0.1", "16777217", "16777217.000001", "3.4028235e38", "3.4028236e38", "1.4e-45", "7e-46", "-0", "1.00000017881393432617187499", "1.00000017881393432617187500" }) s.append(' ').append(Float.parseFloat(t));
		System.out.println(s);
		System.out.println("hexadecimal: " + Double.toHexString(1.0) + " " + Double.toHexString(-0.1) + " " + Double.toHexString(Double.MIN_VALUE) + " " + Float.toHexString(1.5f) + " " + Float.toHexString(Float.MIN_VALUE) + " " + Double.toHexString(0));
		System.out.println("decimals: " + new BigDecimal(0.1) + " " + new BigDecimal("1e3").toPlainString() + " " + BigDecimal.valueOf(2.50) + " " + new BigDecimal("1.10").stripTrailingZeros() + " " + new BigDecimal("12.345").doubleValue()
			+ " " + new BigInteger("123456789012345678901").doubleValue());
		System.out.println("compared: " + Double.compare(0.0, -0.0) + " " + Double.valueOf(Double.NaN).equals(Double.NaN) + " " + Double.hashCode(1.5) + " " + Float.valueOf(2f).compareTo(1f) + " " + Double.isFinite(1 / 0.0) + " " + Double.sum(1, 2) + " " + Float.max(1, 2));
	}

	private static void m(String regex, String... inputs) {
		StringBuilder s = new StringBuilder(regex).append(':');
		try {
			Pattern p = Pattern.compile(regex);
			for (String in : inputs) {
				Matcher m = p.matcher(in);
				s.append(' ').append(m.matches() ? "yes" : "no");
				m.reset();
				while (m.find()) {
					s.append('[').append(m.start()).append('-').append(m.end());
					for (int g = 1; g <= m.groupCount(); ++g) s.append(',').append(m.group(g));
					s.append(']');
				}
			}
		} catch (PatternSyntaxException e) {
			s.append(' ').append(e.getDescription()).append(" at ").append(e.getIndex());
		}
		System.out.println(s);
	}

	private static void patterns() {
		m("a*b", "aaab", "b", "ac", "xaab ab");
		m("(\\d+)-(\\d+)", "12-34", "x1-2y33-4");
		m("(a|ab)(c|bcd)(d*)", "abcd");
		m("^\\s*(\\w+)\\s*=\\s*(.*?)\\s*$", " key = the value  ", "none");
		m("[^aeiou\\s]+", "hello world");
		m("(?i)HeLLo", "hello HELLO");
		m("x{2,3}y?+", "xxxxxy x");
		m("(\\w)\\1", "hello book");
		m("(?<first>\\w+) (?<last>\\w+)", "Ada Lovelace");
		m("\\bcat\\b", "cat concat cat's");
		m("(?=.*\\d)(?!.*x)\\w+", "abc1", "abc", "abc1x");
		m("(?<=\\$)\\d+(?:\\.\\d\\d)?", "cost $42.50 or 42");
		m("[a-f&&[^c]]+", "abcdef");
		m("\\p{Upper}\\p{Lower}*|\\p{Punct}|\\p{L}\\p{Nd}", "Ab,c9Ä");
		m("\\Qa.b\\E+", "a.bb axb");
		m("(?s)a.b(?-s).", "a\nbc", "a\nb\n");
		m("(?m)^\\w", "ab\ncd\nef");
		m("(ab)+$", "abababx", "xabab");
		m("(", "x");
		m("a{2", "x");
		m("[z-a]", "x");
		m("*a", "x");
		StringBuilder all = new StringBuilder();
		for (String name : ("Cn Lu Ll Lt Lm Lo Mn Me Mc Nd Nl No Zs Zl Zp Cc Cf Co Cs Pd Ps Pe Pc Po Sm Sc Sk So Pi Pf L M N Z C P S LC LD L1 all ASCII Alnum Alpha Blank Cntrl Digit Graph Lower Print Punct Space Upper XDigit "
				+ "javaLowerCase javaUpperCase javaAlphabetic javaIdeographic javaTitleCase javaDigit javaDefined javaLetter javaLetterOrDigit javaJavaIdentifierStart javaJavaIdentifierPart javaUnicodeIdentifierStart "
				+ "javaIdentifierIgnorable javaSpaceChar javaWhitespace javaISOControl javaMirrored IsAlphabetic IsLetter IsUppercase IsLOWERCASE IsTitlecase IsIdeographic IsDigit IsPunctuation IsControl IsLu").split(" ")) {
			Matcher m = Pattern.compile((name.length() == 1 && name.equals("L") ? "\\pL" : "\\p{" + name + "}")).matcher("");
			int n = 0, sum = 0;
			for (char c = 0; c < 256; ++c) {
				if (m.reset(String.valueOf(c)).matches()) {
					++n;
					sum = sum * 31 + c;
				}
			}
			all.append(n).append(',').append(sum).append(' ');
		}
		System.out.println("properties: " + all);
		m("\\P{Lu}", "a", "A");
		m("\\p{Nonsense}", "x");
		System.out.println("replaced: " + "one two  three".replaceAll("\\s+", "_") + " " + "aabfooaab".replaceFirst("a*b", "X") + " " + "John Smith".replaceAll("(\\w+) (\\w+)", "$2, $1") + " "
			+ "cost: 5".replaceAll("\\d", Matcher.quoteReplacement("$6")) + " " + "abc".replaceAll("", "-"));
		System.out.println("split: " + String.join("|", "a1b22c".split("\\d+")) + " " + String.join("|", "abc".split("")) + " " + String.join("|", Pattern.compile("[,;]\\s*").split("a, b;c,,", -1)) + " " + "x-1".matches("[a-z]-\\d"));
		StringBuffer b = new StringBuffer();
		Matcher m = Pattern.compile("\\d+").matcher("1 and 22 and 333");
		while (m.find()) m.appendReplacement(b, String.valueOf(m.group().length()));
		System.out.println("one by one: " + m.appendTail(b) + " " + Pattern.quote("a.b") + " " + Pattern.compile("^b").asPredicate().test("bc"));
	}

	public static void main(String[] args) {
		formats();
		read();
		patterns();
	}
}
