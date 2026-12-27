// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.io.*;
import java.lang.reflect.Array;
import java.math.BigInteger;
import java.util.*;

/** The smaller classes of java.util and java.lang (status item 224, step 5.4). */
public class Utilities {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	/** Each that can end in an exception. */
	interface Act {
		Object run() throws Exception;
	}

	private static String caught(Act a) {
		try {
			return "nothing: " + a.run();
		} catch (Exception e) {
			return e.getClass().getSimpleName();
		}
	}

	static class Point implements Cloneable {
		int x = 1;
		long y = 1L << 40;
		int[] shared = { 5 };

		Point copy() throws CloneNotSupportedException {
			return (Point) clone();
		}
	}

	static class Spot extends Point {
		String name = "spot";
	}

	static class Fixed {
		Object copy() throws CloneNotSupportedException {
			return clone();
		}
	}

	private static void objects() throws Exception {
		Spot s = new Spot();
		s.x = 7;
		Spot t = (Spot) s.copy();
		t.x = 8;
		t.shared[0] = 6;
		p("cloned", s.x + " " + t.x + " " + (t.y >> 40) + " " + s.shared[0] + " " + t.name + " " + (s != t) + " " + caught(() -> new Fixed().copy()));
		int[][] a = (int[][]) Array.newInstance(int.class, 2, 3);
		Array.set(a[1], 2, (byte) 5);
		Array.setInt(a[0], 0, 9);
		Object names = Array.newInstance(String.class, 2);
		Array.set(names, 0, "n");
		p("made by reflection", Arrays.deepToString(a) + " " + Array.getLength(names) + " " + Array.get(a[1], 2) + " " + Array.getLong(a[0], 0) + " " + ((String[]) names)[0] + " " + a.getClass().getTypeName()
			+ " " + caught(() -> Array.get("no array", 0)) + " " + caught(() -> { Array.set(names, 1, 1); return 0; }) + " " + caught(() -> { Array.setLong(a[0], 0, 1L); return 0; }) + " " + caught(() -> Array.newInstance(int.class, -1)));
		Object longs = Array.newInstance(long.class, 3), flags = Array.newInstance(boolean.class, 2);
		Array.setLong(longs, 2, 1L << 40);
		Array.setBoolean(flags, 1, true);
		p("of longs", Arrays.toString(((long[]) longs).clone()) + " " + Arrays.toString((boolean[]) flags));
		p("classes", String.class.asSubclass(CharSequence.class) + " " + caught(() -> String.class.asSubclass(Number.class)) + " " + Void.TYPE + " " + Integer[][].class.getTypeName());
		ThreadLocal<StringBuilder> own = ThreadLocal.withInitial(() -> new StringBuilder("new"));
		own.get().append('+');
		String before = own.get().toString();
		own.remove();
		p("a thread's own", before + " " + own.get());
		BigInteger big = BigInteger.ONE.shiftLeft(62);
		p("exact", big.longValueExact() + " " + caught(() -> big.intValueExact()) + " " + BigInteger.TEN.byteValueExact() + " " + caught(() -> big.shiftLeft(1).longValueExact()) + " " + caught(() -> BigInteger.valueOf(200).byteValueExact()));
	}

	private static void coded() throws Exception {
		byte[] b = new byte[50];
		for (int i = 0; i < b.length; ++i) b[i] = (byte) (i * 37);
		String s = Base64.getEncoder().encodeToString(b), url = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
		p("base 64", s + " " + url.length() + " " + Arrays.equals(Base64.getDecoder().decode(s), b) + Arrays.equals(Base64.getUrlDecoder().decode(url), b) + " " + caught(() -> Base64.getDecoder().decode("a*b=")));
		p("in lines", Base64.getMimeEncoder(20, new byte[] { '|' }).encodeToString(b));
		Properties p = new Properties(), q = new Properties(p);
		p.load(new StringReader("# not\nkey = value\nother:a\\\n  b\n\\u0041\\ c\\t=x=y\nempty\n"));
		q.setProperty("mine", "1");
		p("properties", new TreeMap<>(p) + " " + q.getProperty("key") + " " + q.size() + " " + new TreeSet<>(q.stringPropertyNames()) + " " + q.getProperty("no", "none"));
		StringWriter w = new StringWriter();
		q.setProperty("with space", " =\u00e9");
		q.remove("mine");
		q.store(w, "stored");
		StringBuilder lines = new StringBuilder();
		for (String l : w.toString().split("\n")) if (!l.matches("#.*\\d\\d:\\d\\d:\\d\\d.*")) lines.append(l).append('|');
		p("stored", lines);
		UUID u = new UUID(0x123456789abcdef0L, 0x8edcba9876543210L);
		p("a UUID", u + " " + u.equals(UUID.fromString(u.toString())) + " " + u.version() + " " + UUID.randomUUID().version() + " " + u.compareTo(new UUID(0, 0)) + " " + u.hashCode());
		IntSummaryStatistics i = new IntSummaryStatistics();
		DoubleSummaryStatistics d = new DoubleSummaryStatistics();
		for (int k = 1; k < 5; ++k) {
			i.accept(k * k);
			d.accept(1.0 / k);
		}
		p("statistics", i + " " + d);
		StringJoiner j = new StringJoiner("-", "[", "]");
		p("joined", j.add("a").merge(new StringJoiner("+").add("b").add("c")).add("d") + " " + j.length());
		class Seen extends Observable {
			void change(int v) {
				setChanged();
				notifyObservers(v);
			}
		}
		Seen seen = new Seen();
		StringBuilder told = new StringBuilder();
		seen.addObserver((o, v) -> told.append(v).append(o == seen));
		seen.change(3);
		p("told", told + " " + seen.countObservers());
	}

	private static void system() {
		p("a property", System.setProperty("own.key", "7") + " " + System.getProperty("own.key") + " " + Integer.getInteger("own.key") + " " + Integer.getInteger("no.key", 3) + " " + System.clearProperty("own.key") + " " + System.getProperty("own.key", "gone")
			+ " " + (System.getProperty("line.separator").equals(System.lineSeparator())) + " " + (System.getenv("no such") == null));
		long t = System.nanoTime(), m = System.currentTimeMillis();
		int n = 0;
		while (System.nanoTime() - t < 2000000) ++n;
		p("time goes on", (n > 0) + " " + (System.currentTimeMillis() - m >= 1));
		Object o = new Object();
		p("identity", (System.identityHashCode(o) == o.hashCode()) + " " + System.identityHashCode(null));
		PrintStream out = System.out;
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		System.setOut(new PrintStream(b));
		System.out.println("elsewhere");
		System.setOut(out);
		p("caught", b.toString().trim());
	}

	public static void main(String[] args) throws Exception {
		objects();
		coded();
		system();
	}
}
