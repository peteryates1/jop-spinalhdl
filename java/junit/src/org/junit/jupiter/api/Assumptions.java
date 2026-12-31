// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package org.junit.jupiter.api;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.junit.jupiter.api.function.Executable;
import org.opentest4j.TestAbortedException;

/** What a test takes for granted: if it is not so, the test is skipped, and has not failed. */
public class Assumptions {
	protected Assumptions() {
	}

	private static TestAbortedException not(String message) {
		return new TestAbortedException(message == null || message.trim().isEmpty() ? "Assumption failed: assumption is not true" : "Assumption failed: " + message);
	}

	public static void assumeTrue(boolean assumption) {
		if (!assumption) throw new TestAbortedException("Assumption failed: assumption is not true");
	}

	public static void assumeTrue(BooleanSupplier assumption) {
		assumeTrue(assumption.getAsBoolean());
	}

	public static void assumeTrue(boolean assumption, String message) {
		if (!assumption) throw not(message);
	}

	public static void assumeTrue(boolean assumption, Supplier<String> message) {
		if (!assumption) throw not(message.get());
	}

	public static void assumeTrue(BooleanSupplier assumption, String message) {
		assumeTrue(assumption.getAsBoolean(), message);
	}

	public static void assumeFalse(boolean assumption) {
		if (assumption) throw new TestAbortedException("Assumption failed: assumption is not false");
	}

	public static void assumeFalse(BooleanSupplier assumption) {
		assumeFalse(assumption.getAsBoolean());
	}

	public static void assumeFalse(boolean assumption, String message) {
		if (assumption) throw not(message);
	}

	public static void assumeFalse(boolean assumption, Supplier<String> message) {
		if (assumption) throw not(message.get());
	}

	public static void assumingThat(boolean assumption, Executable executable) {
		if (!assumption) return;
		try {
			executable.execute();
		} catch (RuntimeException | Error e) {
			throw e;
		} catch (Throwable t) {
			throw new RuntimeException(t);
		}
	}
}
