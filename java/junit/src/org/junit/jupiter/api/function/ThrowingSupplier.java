// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package org.junit.jupiter.api.function;

/** Something to get that may throw anything. */
@FunctionalInterface
public interface ThrowingSupplier<T> {
	T get() throws Throwable;
}
