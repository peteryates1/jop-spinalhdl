// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

/** The class of nothing, for a type parameter that needs one (status item 224). */
public final class Void {

	/** void.class */
	@SuppressWarnings("unchecked")
	public static final Class<Void> TYPE = (Class<Void>) Class.ofArray(12);

	private Void() {
	}
}
