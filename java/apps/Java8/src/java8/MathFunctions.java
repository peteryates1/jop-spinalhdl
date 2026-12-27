// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

/**
 * Math and StrictMath (status item 224). Until 2026-12-26 sqrt(1e300) was 9.5E293,
 * sin(100) 4.17 and floor(-1.5) -1, and most of the rest was not there. StrictMath's
 * results are specified to the last bit, so those are printed; Math's sin and the like
 * may differ from it by one unit in the last place, and are compared so.
 */
public class MathFunctions {

	private static final double[] SOME = {
		0.0, -0.0, 1e-300, 1e-5, 0.3, -0.5, 0.75, 1.0, -1.0, 1.5, 2.4, Math.PI, 10.0, -22.5, 100.0, 709.0, 1e6, 1e15, 1e22, 1e300,
		Double.MIN_VALUE, Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN
	};

	// Small enough for the linker to inline, with a constant whose sign is easily lost.
	private static float below() {
		return -0.0f;
	}

	private static double belowToo() {
		return -0.0;
	}

	private static void p(String what, double... values) {
		StringBuilder s = new StringBuilder(what).append(':');
		for (double v : values) s.append(' ').append(v);
		System.out.println(s);
	}

	private static boolean near(double a, double b) {
		return a == b || a != a && b != b || Math.abs(a - b) <= Math.ulp(b);
	}

	private static int nearly(double x) {
		int n = 0;
		if (near(Math.sin(x), StrictMath.sin(x))) ++n;
		if (near(Math.cos(x), StrictMath.cos(x))) ++n;
		if (near(Math.tan(x), StrictMath.tan(x))) ++n;
		if (near(Math.exp(x), StrictMath.exp(x))) ++n;
		if (near(Math.log(x), StrictMath.log(x))) ++n;
		if (near(Math.log10(x), StrictMath.log10(x))) ++n;
		if (near(Math.pow(x, 0.7), StrictMath.pow(x, 0.7))) ++n;
		return n;
	}

	public static void main(String[] args) {
		for (double x : SOME) {
			System.out.println("of " + x);
			p("  sin cos tan", StrictMath.sin(x), StrictMath.cos(x), StrictMath.tan(x));
			p("  asin acos atan", StrictMath.asin(x), StrictMath.acos(x), StrictMath.atan(x));
			p("  exp log log10", StrictMath.exp(x), StrictMath.log(x), StrictMath.log10(x));
			p("  sqrt cbrt", Math.sqrt(x), StrictMath.cbrt(x));
			p("  sinh cosh tanh", StrictMath.sinh(x), StrictMath.cosh(x), StrictMath.tanh(x));
			p("  expm1 log1p", StrictMath.expm1(x), StrictMath.log1p(x));
			p("  floor ceil rint", Math.floor(x), Math.ceil(x), Math.rint(x));
			System.out.println("  round: " + Math.round(x) + " " + Math.round((float) x));
			p("  ulp signum nextUp", Math.ulp(x), Math.signum(x), Math.nextUp(x));
			System.out.println("  Math's as near as they must be: " + nearly(x) + " of 7");
		}
		double[] few = { -0.0, 0.5, -2.0, 3.0, 1e10, Double.POSITIVE_INFINITY, Double.NaN };
		for (double x : few) {
			for (double y : few) {
				p(x + ", " + y, StrictMath.atan2(x, y), StrictMath.pow(x, y), StrictMath.hypot(x, y), StrictMath.IEEEremainder(x, y),
					x % y, Math.max(x, y), Math.min(x, y), Math.copySign(x, y));
			}
		}
		p("halves", Math.rint(2.5), Math.rint(3.5), Math.rint(-0.5), Math.floor(-1.5), Math.ceil(-1.5), Math.round(-2.5), Math.round(2.5));
		p("an int's root", Math.sqrt(2), Math.sin(100), Math.pow(2, 10));
		p("angles", Math.toRadians(180.0), Math.toDegrees(Math.PI));
		System.out.println("whole numbers: " + Math.abs(-5) + " " + Math.abs(-5L) + " " + Math.max(3, 4) + " " + Math.min(3L, 4L) + " "
			+ Math.floorDiv(-7, 2) + " " + Math.floorMod(-7, 2) + " " + Math.abs(-1.5f) + " " + Math.max(-0.0f, 0.0f));
		String over = "";
		try { Math.addExact(Integer.MAX_VALUE, 1); } catch (ArithmeticException e) { over += e.getMessage() + ", "; }
		try { Math.multiplyExact(1L << 40, 1L << 40); } catch (ArithmeticException e) { over += e.getMessage() + ", "; }
		try { Math.toIntExact(1L << 40); } catch (ArithmeticException e) { over += e.getMessage(); }
		System.out.println("too large: " + over);
		System.out.println("scaled: " + Math.scalb(1.5, 10) + " " + Math.getExponent(1e10) + " " + Math.nextAfter(1.0, 2.0) + " " + Math.scalb(1.0, -1074));
		System.out.println("negative zeros: " + below() + " " + belowToo() + " " + 1 / below() + " " + 1 / belowToo());
		double r = Math.random();
		System.out.println("random: " + (r >= 0 && r < 1));
	}
}
