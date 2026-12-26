// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * java.math as a Java program uses it. Until 2026-12-26 its constants were null and its
 * tables empty until a call that only JOP had, ensureConstants() (status item 224).
 */
public class BigNumbers {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	/** Used before anything else has touched the class. */
	private static final BigInteger LARGE = new BigInteger("123456789012345678901234567890");

	public static void main(String[] args) {
		p("a constant of this class", LARGE);
		p("constants", BigInteger.ZERO + " " + BigInteger.ONE + " " + BigInteger.TEN);
		p("small", new BigInteger("77") + " " + BigInteger.valueOf(-5) + " " + BigInteger.valueOf(1L << 40));
		p("product", LARGE.multiply(LARGE));
		p("quotient", LARGE.divide(new BigInteger("987654321987")) + " " + LARGE.mod(BigInteger.valueOf(97)));
		p("power", BigInteger.valueOf(3).pow(100));
		p("negative", LARGE.negate().subtract(BigInteger.ONE) + " " + LARGE.negate().signum());
		p("in base 16", LARGE.toString(16) + " " + new BigInteger("-ff", 16));
		p("in base 2", BigInteger.valueOf(1000).toString(2));
		p("odd modulus", LARGE.modPow(BigInteger.valueOf(65537), new BigInteger("1000000000000000000000000000057")));
		p("even modulus", LARGE.modPow(BigInteger.valueOf(65537), new BigInteger("1000000000000000000000000000058")));
		p("inverse", BigInteger.valueOf(3).modInverse(BigInteger.valueOf(1000003)));
		p("gcd", LARGE.gcd(BigInteger.valueOf(3600)));
		p("bits", LARGE.bitLength() + " " + LARGE.bitCount() + " " + LARGE.shiftRight(65) + " " + BigInteger.ONE.shiftLeft(70));
		p("logic", LARGE.and(BigInteger.valueOf(0xffff)) + " " + LARGE.xor(LARGE) + " " + BigInteger.valueOf(-2).not());
		p("compared", LARGE.equals(new BigInteger("123456789012345678901234567890")) + " " + LARGE.compareTo(BigInteger.TEN));

		p("decimal constants", BigDecimal.ZERO + " " + BigDecimal.ONE + " " + BigDecimal.TEN);
		BigDecimal d = new BigDecimal("12.345"), e = new BigDecimal("-0.007");
		p("decimals", d.add(e) + " " + d.subtract(e) + " " + d.multiply(e) + " " + d.negate());
		p("divided", d.divide(new BigDecimal("7"), 10, RoundingMode.HALF_UP) + " " + d.divide(new BigDecimal("7"), MathContext.DECIMAL32));
		p("scaled", d.setScale(1, RoundingMode.HALF_EVEN) + " " + d.setScale(5) + " " + d.scale() + " " + d.precision());
		p("rounded", new BigDecimal("2.5").setScale(0, RoundingMode.HALF_EVEN) + " " + new BigDecimal("3.5").setScale(0, RoundingMode.HALF_EVEN)
			+ " " + new BigDecimal("-2.5").setScale(0, RoundingMode.HALF_UP) + " " + new BigDecimal("2.1").setScale(0, RoundingMode.CEILING));
		p("from a double", BigDecimal.valueOf(0.1) + " " + BigDecimal.valueOf(1234.5));
		p("large and small", new BigDecimal("1E+30").add(BigDecimal.ONE) + " " + new BigDecimal("1E-30") + " " + new BigDecimal("123E5").toPlainString());
		p("equal in value", new BigDecimal("2.0").equals(new BigDecimal("2.00")) + " " + new BigDecimal("2.0").compareTo(new BigDecimal("2.00")));
		p("stripped", new BigDecimal("100.500").stripTrailingZeros());
		p("contexts", MathContext.DECIMAL64.getPrecision() + " " + MathContext.UNLIMITED.getPrecision() + " " + RoundingMode.valueOf(4));
	}
}
