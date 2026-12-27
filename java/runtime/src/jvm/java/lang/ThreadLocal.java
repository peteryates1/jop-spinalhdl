// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

import com.jopdesign.sys.RtThreadImpl;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * One value for each thread, on whichever core it runs (status item 224). JOP's threads
 * are never taken away, so neither are their values, but by remove(). Before 2026-12-27
 * there was one value for all of them.
 */
public class ThreadLocal<T> {

	private static final class Value<T> {
		final int thread;
		T value;
		Value<T> next;

		Value(int thread, T value, Value<T> next) {
			this.thread = thread;
			this.value = value;
			this.next = next;
		}
	}

	/** Read without the lock, for a new one only ever comes before the others. */
	private volatile Value<T> first;

	public ThreadLocal() {
	}

	public static <S> ThreadLocal<S> withInitial(Supplier<? extends S> supplier) {
		Objects.requireNonNull(supplier);
		return new ThreadLocal<S>() {
			protected S initialValue() {
				return supplier.get();
			}
		};
	}

	protected T initialValue() {
		return null;
	}

	private Value<T> mine(int thread) {
		Value<T> v = first;
		while (v != null && v.thread != thread) v = v.next;
		return v;
	}

	public T get() {
		int thread = RtThreadImpl.currentNumber();
		Value<T> v = mine(thread);
		if (v != null) return v.value;
		T value = initialValue();
		set(value);
		return value;
	}

	public void set(T value) {
		int thread = RtThreadImpl.currentNumber();
		Value<T> v = mine(thread);
		if (v != null) {
			v.value = value;
			return;
		}
		synchronized (this) {
			first = new Value<T>(thread, value, first);
		}
	}

	public void remove() {
		Value<T> v = mine(RtThreadImpl.currentNumber());
		if (v == null) return;
		synchronized (this) {
			Value<T> before = null;
			for (Value<T> x = first; x != v; x = x.next) before = x;
			if (before == null) first = v.next; else before.next = v.next;
		}
	}
}
