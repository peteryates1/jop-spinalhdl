// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.io.Closeable;
import java.io.IOException;
import java.util.function.Supplier;

/**
 * Exceptions as objects, and try with resources (status item 224, step 5.4). Until then
 * a Throwable on JOP had a message and nothing else: a cause given to it was lost.
 */
public class Exceptions {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	static class Resource implements AutoCloseable {
		final String name;
		final boolean fails;

		Resource(String name, boolean fails) {
			this.name = name;
			this.fails = fails;
			log.append("open ").append(name).append(", ");
		}

		public void close() {
			log.append("close ").append(name).append(", ");
			if (fails) throw new IllegalStateException("closing " + name);
		}
	}

	private static StringBuilder log = new StringBuilder();

	private static String logged() {
		String s = log.toString();
		log = new StringBuilder();
		return s;
	}

	static class Own extends Exception {
		final int code;

		Own(int code, Throwable cause) {
			super("own " + code, cause);
			this.code = code;
		}
	}

	static class Quiet extends RuntimeException {
		Quiet() {
			super("quiet", null, false, false);
		}
	}

	private static Throwable caught(Supplier<?> s) {
		try {
			return new Error("nothing thrown, but " + s.get());
		} catch (Throwable t) {
			return t;
		}
	}

	private static int close(int[] none, boolean fails) {
		try (Resource a = new Resource("a", false); Resource b = new Resource("b", fails)) {
			log.append("body, ");
			return none.length;
		}
	}

	public static void main(String[] args) {
		p("closed", close(new int[3], false) + " " + logged());
		Throwable t = caught(() -> close(new int[3], true));
		p("closing fails", t + " " + t.getSuppressed().length + " " + logged());
		t = caught(() -> close(null, true));
		p("both fail", t.getClass().getName() + " and " + t.getSuppressed()[0] + ", " + logged());
		t = caught(() -> close(null, false));
		p("the next is a clean one", t.getClass().getName() + " " + t.getSuppressed().length + " " + logged());
		try (Resource none = null) {
			p("a null resource", none == null);
		}
		try (Closeable c = () -> { throw new IOException("cannot"); }) {
			p("in the body", c != null);
		} catch (IOException e) {
			p("from close", e);
		} finally {
			p("finally", "too");
		}

		Exception inner = new IOException("inner"), middle = new RuntimeException(inner), outer = new Own(7, middle);
		p("causes", outer + " <- " + outer.getCause() + " <- " + outer.getCause().getCause() + " <- " + inner.getCause());
		p("messages", outer.getMessage() + ", " + middle.getMessage() + ", " + new RuntimeException((Throwable) null).getMessage()
			+ ", " + new Error().getMessage() + ", " + outer.getLocalizedMessage());
		Exception late = new Exception("late");
		p("a cause given later", late.initCause(inner) == late && late.getCause() == inner);
		p("given twice", caught(() -> late.initCause(middle)));
		p("of itself", caught(() -> new Error("self").initCause(null)) + " " + caught(() -> {
			Error e = new Error("e");
			return e.initCause(e);
		}));
		Exception quiet = new Quiet();
		quiet.addSuppressed(inner);
		p("suppression off", quiet.getSuppressed().length);
		p("suppressing itself", caught(() -> {
			inner.addSuppressed(inner);
			return null;
		}));
		p("suppressing null", caught(() -> {
			inner.addSuppressed(null);
			return null;
		}));

		p("names", new IllegalArgumentException("x") + ", " + new ArrayStoreException("y") + ", " + new ClassCastException("z") + ", "
			+ new NegativeArraySizeException("n") + ", " + new UnsupportedOperationException() + ", " + new AssertionError(5) + ", "
			+ new AssertionError("a", inner).getCause());
		int zero = args.length;
		Object text = "s";
		int[] none = new int[2];
		p("the machine's own", caught(() -> 1 / zero) + ", " + caught(() -> (Object) new int[2 - 3 * (zero + 1)]).getClass().getSimpleName() + ", "
			+ caught(() -> (Integer) text).getClass() + ", " + caught(() -> none[5 - zero]).getClass().getSimpleName());
		p("rethrown", caught(() -> {
			try {
				throw new IllegalStateException("first");
			} catch (RuntimeException e) {
				throw e;
			}
		}));
		p("a chain, from the end", deepest(outer).getMessage());
	}

	private static Throwable deepest(Throwable t) {
		while (t.getCause() != null) t = t.getCause();
		return t;
	}
}
