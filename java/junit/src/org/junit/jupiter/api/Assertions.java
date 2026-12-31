// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package org.junit.jupiter.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.function.ThrowingSupplier;
import org.opentest4j.AssertionFailedError;
import org.opentest4j.MultipleFailuresError;

/**
 * What a test says is so: JUnit 5's assertions, by the same names and with the same words when
 * they are not. Written for JOP, since JUnit's own need reflection and streams;
 * .github/scripts/check-tests.py holds them to JUnit's. One with a Supplier asks for its text
 * only if it fails.
 *
 * Not here: assertTimeout, assertLinesMatch.
 */
public class Assertions {
	protected Assertions() {
	}

	// ---- the words ----

	private static String text(Object o) {
		if (o == null) return "null";
		String s = o.toString();
		return s == null ? "null" : s;
	}

	private static AssertionFailedError failed(Object message, String what) {
		return failed(message, what, null);
	}

	/** The message is a text, or gives one, or there is none. */
	private static AssertionFailedError failed(Object message, String what, Throwable cause) {
		Object m = message instanceof Supplier ? ((Supplier<?>) message).get() : message;
		String own = m == null ? "" : m.toString();
		return new AssertionFailedError(own.trim().isEmpty() ? what : own + " ==> " + what, cause);
	}

	/** Two that look alike and are not the same are told apart by their classes. */
	private static String expected(Object expected, Object actual) {
		String e = text(expected), a = text(actual);
		if (e.equals(a)) {
			e = classed(expected, e);
			a = classed(actual, a);
		} else {
			e = "<" + e + ">";
			a = "<" + a + ">";
		}
		return "expected: " + e + " but was: " + a;
	}

	private static String classed(Object o, String text) {
		if (o == null) return "<null>";
		return o.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(o)) + "<" + text + ">";
	}

	private static AssertionFailedError differs(Object expected, Object actual, Object message) {
		return failed(message, expected(expected, actual));
	}

	private static AssertionFailedError notOther(Object actual, Object message) {
		return failed(message, "expected: not equal but was: <" + text(actual) + ">");
	}

	// ---- when two are equal ----

	private static boolean equal(Object a, Object b) {
		return a == null ? b == null : a.equals(b);
	}

	private static boolean near(float a, float b, float delta) {
		if (!(delta > 0)) throw failed(null, "positive delta expected but was: <" + delta + ">");
		return Float.floatToIntBits(a) == Float.floatToIntBits(b) || Math.abs(a - b) <= delta;
	}

	private static boolean near(double a, double b, double delta) {
		if (!(delta > 0)) throw failed(null, "positive delta expected but was: <" + delta + ">");
		return Double.doubleToLongBits(a) == Double.doubleToLongBits(b) || Math.abs(a - b) <= delta;
	}

	/** -1 for one that is null. */
	private static void lengths(int expected, int actual, String at, Object message) {
		if (expected < 0) throw failed(message, "expected array was <null>" + (at.isEmpty() ? "" : " at index " + at));
		if (actual < 0) throw failed(message, "actual array was <null>" + (at.isEmpty() ? "" : " at index " + at));
		if (expected != actual) {
			throw failed(message, "array lengths differ" + (at.isEmpty() ? "" : " at index " + at) + ", expected: <" + expected + "> but was: <" + actual + ">");
		}
	}

	private static AssertionFailedError contents(Object expected, Object actual, String at, Object message) {
		return failed(message, "array contents differ at index " + at + ", " + expected(expected, actual));
	}

	private static void arrays(Object[] expected, Object[] actual, String at, Object message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, at, message);
		for (int i = 0; i < expected.length; ++i) {
			Object e = expected[i], a = actual[i];
			if (e == a) continue;
			String here = at + "[" + i + "]";
			if (e instanceof Object[] && a instanceof Object[]) arrays((Object[]) e, (Object[]) a, here, message);
			else if (e != null && a != null && e.getClass().isArray() && e.getClass() == a.getClass()) arrays(boxed(e), boxed(a), here, message);
			else if (!equal(e, a)) throw contents(e, a, here, message);
		}
	}

	/** An array of numbers, as objects. */
	private static Object[] boxed(Object array) {
		List<Object> all = new ArrayList<Object>();
		if (array instanceof int[]) for (int x : (int[]) array) all.add(x);
		else if (array instanceof long[]) for (long x : (long[]) array) all.add(x);
		else if (array instanceof byte[]) for (byte x : (byte[]) array) all.add(x);
		else if (array instanceof char[]) for (char x : (char[]) array) all.add(x);
		else if (array instanceof short[]) for (short x : (short[]) array) all.add(x);
		else if (array instanceof boolean[]) for (boolean x : (boolean[]) array) all.add(x);
		else if (array instanceof float[]) for (float x : (float[]) array) all.add(x);
		else if (array instanceof double[]) for (double x : (double[]) array) all.add(x);
		return all.toArray();
	}

	private static void iterables(Iterable<?> expected, Iterable<?> actual, String at, Object message) {
		if (expected == actual) return;
		String where = at.isEmpty() ? "" : " at index " + at;
		if (expected == null) throw failed(message, "expected iterable was <null>" + where);
		if (actual == null) throw failed(message, "actual iterable was <null>" + where);
		Iterator<?> e = expected.iterator(), a = actual.iterator();
		int n = 0;
		for (; e.hasNext() && a.hasNext(); ++n) {
			Object x = e.next(), y = a.next();
			if (x == y || equal(x, y)) continue;
			String here = at + "[" + n + "]";
			if (x instanceof Iterable && y instanceof Iterable) iterables((Iterable<?>) x, (Iterable<?>) y, here, message);
			else throw failed(message, "iterable contents differ at index " + here + ", " + expected(x, y));
		}
		if (!e.hasNext() && !a.hasNext()) return;
		int more = n, less = n;
		for (; e.hasNext(); e.next()) ++more;
		for (; a.hasNext(); a.next()) ++less;
		throw failed(message, "iterable lengths differ" + where + ", expected: <" + more + "> but was: <" + less + ">");
	}

	// ---- what is thrown ----

	private static <T extends Throwable> T thrown(Class<T> type, Executable executable, boolean exactly, Object message) {
		try {
			executable.execute();
		} catch (Throwable t) {
			if (exactly ? t.getClass() == type : type.isInstance(t)) return type.cast(t);
			throw failed(message, "Unexpected exception type thrown, expected: <" + type.getName() + "> but was: <" + t.getClass().getName() + ">", t);
		}
		throw failed(message, "Expected " + type.getName() + " to be thrown, but nothing was thrown.");
	}

	private static AssertionFailedError unwanted(Throwable t, Object message) {
		String text = t.getMessage();
		return failed(message, "Unexpected exception thrown: " + t.getClass().getName() + (text == null || text.trim().isEmpty() ? "" : ": " + text), t);
	}

	// ---- to be called ----

	public static <V> V fail() {
		throw new AssertionFailedError();
	}

	public static <V> V fail(String message) {
		throw new AssertionFailedError(message);
	}

	public static <V> V fail(String message, Throwable cause) {
		throw new AssertionFailedError(message, cause);
	}

	public static <V> V fail(Throwable cause) {
		throw new AssertionFailedError(null, cause);
	}

	public static <V> V fail(Supplier<String> message) {
		throw new AssertionFailedError(message.get());
	}

	/** All of them, and then what was wrong with any. */
	public static void assertAll(Executable... executables) {
		assertAll(null, executables);
	}

	public static void assertAll(String heading, Executable... executables) {
		assertAll(heading, Arrays.asList(executables));
	}

	public static void assertAll(Collection<Executable> executables) {
		assertAll(null, executables);
	}

	public static void assertAll(String heading, Collection<Executable> executables) {
		List<Throwable> failures = new ArrayList<Throwable>();
		for (Executable e : executables) {
			try {
				e.execute();
			} catch (OutOfMemoryError t) {
				throw t;
			} catch (Throwable t) {
				failures.add(t);
			}
		}
		if (!failures.isEmpty()) throw new MultipleFailuresError(heading, failures);
	}

	public static <T extends Throwable> T assertThrows(Class<T> type, Executable executable) {
		return thrown(type, executable, false, null);
	}

	public static <T extends Throwable> T assertThrows(Class<T> type, Executable executable, String message) {
		return thrown(type, executable, false, message);
	}

	public static <T extends Throwable> T assertThrows(Class<T> type, Executable executable, Supplier<String> message) {
		return thrown(type, executable, false, message);
	}

	public static <T extends Throwable> T assertThrowsExactly(Class<T> type, Executable executable) {
		return thrown(type, executable, true, null);
	}

	public static <T extends Throwable> T assertThrowsExactly(Class<T> type, Executable executable, String message) {
		return thrown(type, executable, true, message);
	}

	public static <T extends Throwable> T assertThrowsExactly(Class<T> type, Executable executable, Supplier<String> message) {
		return thrown(type, executable, true, message);
	}

	public static void assertDoesNotThrow(Executable executable) {
		try {
			executable.execute();
		} catch (Throwable e) {
			throw unwanted(e, null);
		}
	}

	public static void assertDoesNotThrow(Executable executable, String message) {
		try {
			executable.execute();
		} catch (Throwable e) {
			throw unwanted(e, message);
		}
	}

	public static void assertDoesNotThrow(Executable executable, Supplier<String> message) {
		try {
			executable.execute();
		} catch (Throwable e) {
			throw unwanted(e, message);
		}
	}

	public static <T> T assertDoesNotThrow(ThrowingSupplier<T> supplier) {
		try {
			return supplier.get();
		} catch (Throwable e) {
			throw unwanted(e, null);
		}
	}

	public static <T> T assertDoesNotThrow(ThrowingSupplier<T> supplier, String message) {
		try {
			return supplier.get();
		} catch (Throwable e) {
			throw unwanted(e, message);
		}
	}

	public static <T> T assertDoesNotThrow(ThrowingSupplier<T> supplier, Supplier<String> message) {
		try {
			return supplier.get();
		} catch (Throwable e) {
			throw unwanted(e, message);
		}
	}

	public static <T> T assertInstanceOf(Class<T> type, Object actual) {
		if (type.isInstance(actual)) return type.cast(actual);
		throw failed(null, actual == null ? "Unexpected null value, expected: <" + type.getName() + "> but was: <null>"
			: "Unexpected type, expected: <" + type.getName() + "> but was: <" + actual.getClass().getName() + ">");
	}

	public static <T> T assertInstanceOf(Class<T> type, Object actual, String message) {
		if (type.isInstance(actual)) return type.cast(actual);
		throw failed(message, actual == null ? "Unexpected null value, expected: <" + type.getName() + "> but was: <null>"
			: "Unexpected type, expected: <" + type.getName() + "> but was: <" + actual.getClass().getName() + ">");
	}

	public static <T> T assertInstanceOf(Class<T> type, Object actual, Supplier<String> message) {
		if (type.isInstance(actual)) return type.cast(actual);
		throw failed(message, actual == null ? "Unexpected null value, expected: <" + type.getName() + "> but was: <null>"
			: "Unexpected type, expected: <" + type.getName() + "> but was: <" + actual.getClass().getName() + ">");
	}

	public static void assertEquals(byte expected, byte actual) {
		if (!(expected == actual)) throw differs(Byte.valueOf(expected), Byte.valueOf(actual), null);
	}

	public static void assertEquals(byte expected, byte actual, String message) {
		if (!(expected == actual)) throw differs(Byte.valueOf(expected), Byte.valueOf(actual), message);
	}

	public static void assertEquals(byte expected, byte actual, Supplier<String> message) {
		if (!(expected == actual)) throw differs(Byte.valueOf(expected), Byte.valueOf(actual), message);
	}

	public static void assertEquals(byte expected, Byte actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(byte expected, Byte actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(byte expected, Byte actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Byte expected, byte actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Byte expected, byte actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Byte expected, byte actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Byte expected, Byte actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Byte expected, Byte actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Byte expected, Byte actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(byte unexpected, byte actual) {
		if (unexpected == actual) throw notOther(Byte.valueOf(actual), null);
	}

	public static void assertNotEquals(byte unexpected, byte actual, String message) {
		if (unexpected == actual) throw notOther(Byte.valueOf(actual), message);
	}

	public static void assertNotEquals(byte unexpected, byte actual, Supplier<String> message) {
		if (unexpected == actual) throw notOther(Byte.valueOf(actual), message);
	}

	public static void assertNotEquals(byte unexpected, Byte actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(byte unexpected, Byte actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(byte unexpected, Byte actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Byte unexpected, byte actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Byte unexpected, byte actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Byte unexpected, byte actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Byte unexpected, Byte actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Byte unexpected, Byte actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Byte unexpected, Byte actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(short expected, short actual) {
		if (!(expected == actual)) throw differs(Short.valueOf(expected), Short.valueOf(actual), null);
	}

	public static void assertEquals(short expected, short actual, String message) {
		if (!(expected == actual)) throw differs(Short.valueOf(expected), Short.valueOf(actual), message);
	}

	public static void assertEquals(short expected, short actual, Supplier<String> message) {
		if (!(expected == actual)) throw differs(Short.valueOf(expected), Short.valueOf(actual), message);
	}

	public static void assertEquals(short expected, Short actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(short expected, Short actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(short expected, Short actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Short expected, short actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Short expected, short actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Short expected, short actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Short expected, Short actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Short expected, Short actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Short expected, Short actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(short unexpected, short actual) {
		if (unexpected == actual) throw notOther(Short.valueOf(actual), null);
	}

	public static void assertNotEquals(short unexpected, short actual, String message) {
		if (unexpected == actual) throw notOther(Short.valueOf(actual), message);
	}

	public static void assertNotEquals(short unexpected, short actual, Supplier<String> message) {
		if (unexpected == actual) throw notOther(Short.valueOf(actual), message);
	}

	public static void assertNotEquals(short unexpected, Short actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(short unexpected, Short actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(short unexpected, Short actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Short unexpected, short actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Short unexpected, short actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Short unexpected, short actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Short unexpected, Short actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Short unexpected, Short actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Short unexpected, Short actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(int expected, int actual) {
		if (!(expected == actual)) throw differs(Integer.valueOf(expected), Integer.valueOf(actual), null);
	}

	public static void assertEquals(int expected, int actual, String message) {
		if (!(expected == actual)) throw differs(Integer.valueOf(expected), Integer.valueOf(actual), message);
	}

	public static void assertEquals(int expected, int actual, Supplier<String> message) {
		if (!(expected == actual)) throw differs(Integer.valueOf(expected), Integer.valueOf(actual), message);
	}

	public static void assertEquals(int expected, Integer actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(int expected, Integer actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(int expected, Integer actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Integer expected, int actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Integer expected, int actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Integer expected, int actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Integer expected, Integer actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Integer expected, Integer actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Integer expected, Integer actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(int unexpected, int actual) {
		if (unexpected == actual) throw notOther(Integer.valueOf(actual), null);
	}

	public static void assertNotEquals(int unexpected, int actual, String message) {
		if (unexpected == actual) throw notOther(Integer.valueOf(actual), message);
	}

	public static void assertNotEquals(int unexpected, int actual, Supplier<String> message) {
		if (unexpected == actual) throw notOther(Integer.valueOf(actual), message);
	}

	public static void assertNotEquals(int unexpected, Integer actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(int unexpected, Integer actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(int unexpected, Integer actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Integer unexpected, int actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Integer unexpected, int actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Integer unexpected, int actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Integer unexpected, Integer actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Integer unexpected, Integer actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Integer unexpected, Integer actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(long expected, long actual) {
		if (!(expected == actual)) throw differs(Long.valueOf(expected), Long.valueOf(actual), null);
	}

	public static void assertEquals(long expected, long actual, String message) {
		if (!(expected == actual)) throw differs(Long.valueOf(expected), Long.valueOf(actual), message);
	}

	public static void assertEquals(long expected, long actual, Supplier<String> message) {
		if (!(expected == actual)) throw differs(Long.valueOf(expected), Long.valueOf(actual), message);
	}

	public static void assertEquals(long expected, Long actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(long expected, Long actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(long expected, Long actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Long expected, long actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Long expected, long actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Long expected, long actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Long expected, Long actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Long expected, Long actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Long expected, Long actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(long unexpected, long actual) {
		if (unexpected == actual) throw notOther(Long.valueOf(actual), null);
	}

	public static void assertNotEquals(long unexpected, long actual, String message) {
		if (unexpected == actual) throw notOther(Long.valueOf(actual), message);
	}

	public static void assertNotEquals(long unexpected, long actual, Supplier<String> message) {
		if (unexpected == actual) throw notOther(Long.valueOf(actual), message);
	}

	public static void assertNotEquals(long unexpected, Long actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(long unexpected, Long actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(long unexpected, Long actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Long unexpected, long actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Long unexpected, long actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Long unexpected, long actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Long unexpected, Long actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Long unexpected, Long actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Long unexpected, Long actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(char expected, char actual) {
		if (!(expected == actual)) throw differs(Character.valueOf(expected), Character.valueOf(actual), null);
	}

	public static void assertEquals(char expected, char actual, String message) {
		if (!(expected == actual)) throw differs(Character.valueOf(expected), Character.valueOf(actual), message);
	}

	public static void assertEquals(char expected, char actual, Supplier<String> message) {
		if (!(expected == actual)) throw differs(Character.valueOf(expected), Character.valueOf(actual), message);
	}

	public static void assertEquals(char expected, Character actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(char expected, Character actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(char expected, Character actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Character expected, char actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Character expected, char actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Character expected, char actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Character expected, Character actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Character expected, Character actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Character expected, Character actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(char unexpected, char actual) {
		if (unexpected == actual) throw notOther(Character.valueOf(actual), null);
	}

	public static void assertNotEquals(char unexpected, char actual, String message) {
		if (unexpected == actual) throw notOther(Character.valueOf(actual), message);
	}

	public static void assertNotEquals(char unexpected, char actual, Supplier<String> message) {
		if (unexpected == actual) throw notOther(Character.valueOf(actual), message);
	}

	public static void assertNotEquals(char unexpected, Character actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(char unexpected, Character actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(char unexpected, Character actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Character unexpected, char actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Character unexpected, char actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Character unexpected, char actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Character unexpected, Character actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Character unexpected, Character actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Character unexpected, Character actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(float expected, float actual) {
		if (!(Float.floatToIntBits(expected) == Float.floatToIntBits(actual))) throw differs(Float.valueOf(expected), Float.valueOf(actual), null);
	}

	public static void assertEquals(float expected, float actual, String message) {
		if (!(Float.floatToIntBits(expected) == Float.floatToIntBits(actual))) throw differs(Float.valueOf(expected), Float.valueOf(actual), message);
	}

	public static void assertEquals(float expected, float actual, Supplier<String> message) {
		if (!(Float.floatToIntBits(expected) == Float.floatToIntBits(actual))) throw differs(Float.valueOf(expected), Float.valueOf(actual), message);
	}

	public static void assertEquals(float expected, Float actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(float expected, Float actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(float expected, Float actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Float expected, float actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Float expected, float actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Float expected, float actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Float expected, Float actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Float expected, Float actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Float expected, Float actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(float unexpected, float actual) {
		if (Float.floatToIntBits(unexpected) == Float.floatToIntBits(actual)) throw notOther(Float.valueOf(actual), null);
	}

	public static void assertNotEquals(float unexpected, float actual, String message) {
		if (Float.floatToIntBits(unexpected) == Float.floatToIntBits(actual)) throw notOther(Float.valueOf(actual), message);
	}

	public static void assertNotEquals(float unexpected, float actual, Supplier<String> message) {
		if (Float.floatToIntBits(unexpected) == Float.floatToIntBits(actual)) throw notOther(Float.valueOf(actual), message);
	}

	public static void assertNotEquals(float unexpected, Float actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(float unexpected, Float actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(float unexpected, Float actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Float unexpected, float actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Float unexpected, float actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Float unexpected, float actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Float unexpected, Float actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Float unexpected, Float actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Float unexpected, Float actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(double expected, double actual) {
		if (!(Double.doubleToLongBits(expected) == Double.doubleToLongBits(actual))) throw differs(Double.valueOf(expected), Double.valueOf(actual), null);
	}

	public static void assertEquals(double expected, double actual, String message) {
		if (!(Double.doubleToLongBits(expected) == Double.doubleToLongBits(actual))) throw differs(Double.valueOf(expected), Double.valueOf(actual), message);
	}

	public static void assertEquals(double expected, double actual, Supplier<String> message) {
		if (!(Double.doubleToLongBits(expected) == Double.doubleToLongBits(actual))) throw differs(Double.valueOf(expected), Double.valueOf(actual), message);
	}

	public static void assertEquals(double expected, Double actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(double expected, Double actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(double expected, Double actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Double expected, double actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Double expected, double actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Double expected, double actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Double expected, Double actual) {
		assertEquals((Object) expected, (Object) actual, (String) null);
	}

	public static void assertEquals(Double expected, Double actual, String message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertEquals(Double expected, Double actual, Supplier<String> message) {
		assertEquals((Object) expected, (Object) actual, message);
	}

	public static void assertNotEquals(double unexpected, double actual) {
		if (Double.doubleToLongBits(unexpected) == Double.doubleToLongBits(actual)) throw notOther(Double.valueOf(actual), null);
	}

	public static void assertNotEquals(double unexpected, double actual, String message) {
		if (Double.doubleToLongBits(unexpected) == Double.doubleToLongBits(actual)) throw notOther(Double.valueOf(actual), message);
	}

	public static void assertNotEquals(double unexpected, double actual, Supplier<String> message) {
		if (Double.doubleToLongBits(unexpected) == Double.doubleToLongBits(actual)) throw notOther(Double.valueOf(actual), message);
	}

	public static void assertNotEquals(double unexpected, Double actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(double unexpected, Double actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(double unexpected, Double actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Double unexpected, double actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Double unexpected, double actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Double unexpected, double actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Double unexpected, Double actual) {
		assertNotEquals((Object) unexpected, (Object) actual, (String) null);
	}

	public static void assertNotEquals(Double unexpected, Double actual, String message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertNotEquals(Double unexpected, Double actual, Supplier<String> message) {
		assertNotEquals((Object) unexpected, (Object) actual, message);
	}

	public static void assertEquals(float expected, float actual, float delta) {
		if (!near(expected, actual, delta)) throw differs(Float.valueOf(expected), Float.valueOf(actual), null);
	}

	public static void assertEquals(float expected, float actual, float delta, String message) {
		if (!near(expected, actual, delta)) throw differs(Float.valueOf(expected), Float.valueOf(actual), message);
	}

	public static void assertEquals(float expected, float actual, float delta, Supplier<String> message) {
		if (!near(expected, actual, delta)) throw differs(Float.valueOf(expected), Float.valueOf(actual), message);
	}

	public static void assertNotEquals(float unexpected, float actual, float delta) {
		if (near(unexpected, actual, delta)) throw notOther(Float.valueOf(actual), null);
	}

	public static void assertNotEquals(float unexpected, float actual, float delta, String message) {
		if (near(unexpected, actual, delta)) throw notOther(Float.valueOf(actual), message);
	}

	public static void assertNotEquals(float unexpected, float actual, float delta, Supplier<String> message) {
		if (near(unexpected, actual, delta)) throw notOther(Float.valueOf(actual), message);
	}

	public static void assertEquals(double expected, double actual, double delta) {
		if (!near(expected, actual, delta)) throw differs(Double.valueOf(expected), Double.valueOf(actual), null);
	}

	public static void assertEquals(double expected, double actual, double delta, String message) {
		if (!near(expected, actual, delta)) throw differs(Double.valueOf(expected), Double.valueOf(actual), message);
	}

	public static void assertEquals(double expected, double actual, double delta, Supplier<String> message) {
		if (!near(expected, actual, delta)) throw differs(Double.valueOf(expected), Double.valueOf(actual), message);
	}

	public static void assertNotEquals(double unexpected, double actual, double delta) {
		if (near(unexpected, actual, delta)) throw notOther(Double.valueOf(actual), null);
	}

	public static void assertNotEquals(double unexpected, double actual, double delta, String message) {
		if (near(unexpected, actual, delta)) throw notOther(Double.valueOf(actual), message);
	}

	public static void assertNotEquals(double unexpected, double actual, double delta, Supplier<String> message) {
		if (near(unexpected, actual, delta)) throw notOther(Double.valueOf(actual), message);
	}

	public static void assertEquals(Object expected, Object actual) {
		if (!equal(expected, actual)) throw differs(expected, actual, null);
	}

	public static void assertEquals(Object expected, Object actual, String message) {
		if (!equal(expected, actual)) throw differs(expected, actual, message);
	}

	public static void assertEquals(Object expected, Object actual, Supplier<String> message) {
		if (!equal(expected, actual)) throw differs(expected, actual, message);
	}

	public static void assertNotEquals(Object unexpected, Object actual) {
		if (equal(unexpected, actual)) throw notOther(actual, null);
	}

	public static void assertNotEquals(Object unexpected, Object actual, String message) {
		if (equal(unexpected, actual)) throw notOther(actual, message);
	}

	public static void assertNotEquals(Object unexpected, Object actual, Supplier<String> message) {
		if (equal(unexpected, actual)) throw notOther(actual, message);
	}

	public static void assertSame(Object expected, Object actual) {
		if (expected != actual) throw differs(expected, actual, null);
	}

	public static void assertSame(Object expected, Object actual, String message) {
		if (expected != actual) throw differs(expected, actual, message);
	}

	public static void assertSame(Object expected, Object actual, Supplier<String> message) {
		if (expected != actual) throw differs(expected, actual, message);
	}

	public static void assertNotSame(Object unexpected, Object actual) {
		if (unexpected == actual) throw failed(null, "expected: not same but was: <" + text(actual) + ">");
	}

	public static void assertNotSame(Object unexpected, Object actual, String message) {
		if (unexpected == actual) throw failed(message, "expected: not same but was: <" + text(actual) + ">");
	}

	public static void assertNotSame(Object unexpected, Object actual, Supplier<String> message) {
		if (unexpected == actual) throw failed(message, "expected: not same but was: <" + text(actual) + ">");
	}

	public static void assertNull(Object actual) {
		if (actual != null) throw differs(null, actual, null);
	}

	public static void assertNull(Object actual, String message) {
		if (actual != null) throw differs(null, actual, message);
	}

	public static void assertNull(Object actual, Supplier<String> message) {
		if (actual != null) throw differs(null, actual, message);
	}

	public static void assertNotNull(Object actual) {
		if (actual == null) throw failed(null, "expected: not <null>");
	}

	public static void assertNotNull(Object actual, String message) {
		if (actual == null) throw failed(message, "expected: not <null>");
	}

	public static void assertNotNull(Object actual, Supplier<String> message) {
		if (actual == null) throw failed(message, "expected: not <null>");
	}

	public static void assertTrue(boolean condition) {
		if (!condition) throw differs(Boolean.TRUE, Boolean.FALSE, null);
	}

	public static void assertTrue(boolean condition, String message) {
		if (!condition) throw differs(Boolean.TRUE, Boolean.FALSE, message);
	}

	public static void assertTrue(boolean condition, Supplier<String> message) {
		if (!condition) throw differs(Boolean.TRUE, Boolean.FALSE, message);
	}

	public static void assertTrue(BooleanSupplier condition) {
		assertTrue(condition.getAsBoolean(), (String) null);
	}

	public static void assertTrue(BooleanSupplier condition, String message) {
		assertTrue(condition.getAsBoolean(), message);
	}

	public static void assertTrue(BooleanSupplier condition, Supplier<String> message) {
		assertTrue(condition.getAsBoolean(), message);
	}

	public static void assertFalse(boolean condition) {
		if (condition) throw differs(Boolean.FALSE, Boolean.TRUE, null);
	}

	public static void assertFalse(boolean condition, String message) {
		if (condition) throw differs(Boolean.FALSE, Boolean.TRUE, message);
	}

	public static void assertFalse(boolean condition, Supplier<String> message) {
		if (condition) throw differs(Boolean.FALSE, Boolean.TRUE, message);
	}

	public static void assertFalse(BooleanSupplier condition) {
		assertFalse(condition.getAsBoolean(), (String) null);
	}

	public static void assertFalse(BooleanSupplier condition, String message) {
		assertFalse(condition.getAsBoolean(), message);
	}

	public static void assertFalse(BooleanSupplier condition, Supplier<String> message) {
		assertFalse(condition.getAsBoolean(), message);
	}

	public static void assertArrayEquals(byte[] expected, byte[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Byte.valueOf(expected[i]), Byte.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(byte[] expected, byte[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Byte.valueOf(expected[i]), Byte.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(byte[] expected, byte[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Byte.valueOf(expected[i]), Byte.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(short[] expected, short[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Short.valueOf(expected[i]), Short.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(short[] expected, short[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Short.valueOf(expected[i]), Short.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(short[] expected, short[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Short.valueOf(expected[i]), Short.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(int[] expected, int[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Integer.valueOf(expected[i]), Integer.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(int[] expected, int[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Integer.valueOf(expected[i]), Integer.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(int[] expected, int[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Integer.valueOf(expected[i]), Integer.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(long[] expected, long[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Long.valueOf(expected[i]), Long.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(long[] expected, long[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Long.valueOf(expected[i]), Long.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(long[] expected, long[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Long.valueOf(expected[i]), Long.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(char[] expected, char[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Character.valueOf(expected[i]), Character.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(char[] expected, char[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Character.valueOf(expected[i]), Character.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(char[] expected, char[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Character.valueOf(expected[i]), Character.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(float[] expected, float[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (Float.floatToIntBits(expected[i]) != Float.floatToIntBits(actual[i])) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(float[] expected, float[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (Float.floatToIntBits(expected[i]) != Float.floatToIntBits(actual[i])) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(float[] expected, float[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (Float.floatToIntBits(expected[i]) != Float.floatToIntBits(actual[i])) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(float[] expected, float[] actual, float delta) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(float[] expected, float[] actual, float delta, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(float[] expected, float[] actual, float delta, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Float.valueOf(expected[i]), Float.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(double[] expected, double[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (Double.doubleToLongBits(expected[i]) != Double.doubleToLongBits(actual[i])) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(double[] expected, double[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (Double.doubleToLongBits(expected[i]) != Double.doubleToLongBits(actual[i])) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(double[] expected, double[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (Double.doubleToLongBits(expected[i]) != Double.doubleToLongBits(actual[i])) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(double[] expected, double[] actual, double delta) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(double[] expected, double[] actual, double delta, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(double[] expected, double[] actual, double delta, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (!near(expected[i], actual[i], delta)) throw contents(Double.valueOf(expected[i]), Double.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(boolean[] expected, boolean[] actual) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", null);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Boolean.valueOf(expected[i]), Boolean.valueOf(actual[i]), "[" + i + "]", null);
	}

	public static void assertArrayEquals(boolean[] expected, boolean[] actual, String message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Boolean.valueOf(expected[i]), Boolean.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(boolean[] expected, boolean[] actual, Supplier<String> message) {
		if (expected == actual) return;
		lengths(expected == null ? -1 : expected.length, actual == null ? -1 : actual.length, "", message);
		for (int i = 0; i < expected.length; ++i) if (expected[i] != actual[i]) throw contents(Boolean.valueOf(expected[i]), Boolean.valueOf(actual[i]), "[" + i + "]", message);
	}

	public static void assertArrayEquals(Object[] expected, Object[] actual) {
		arrays(expected, actual, "", null);
	}

	public static void assertArrayEquals(Object[] expected, Object[] actual, String message) {
		arrays(expected, actual, "", message);
	}

	public static void assertArrayEquals(Object[] expected, Object[] actual, Supplier<String> message) {
		arrays(expected, actual, "", message);
	}

	public static void assertIterableEquals(Iterable<?> expected, Iterable<?> actual) {
		iterables(expected, actual, "", null);
	}

	public static void assertIterableEquals(Iterable<?> expected, Iterable<?> actual, String message) {
		iterables(expected, actual, "", message);
	}

	public static void assertIterableEquals(Iterable<?> expected, Iterable<?> actual, Supplier<String> message) {
		iterables(expected, actual, "", message);
	}
}
