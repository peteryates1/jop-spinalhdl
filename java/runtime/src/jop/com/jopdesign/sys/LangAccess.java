// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.sys;

/**
 * What the machine and the library do with java.lang that a program may not (status item
 * 224): Throwable gives it, as the JDK's SharedSecrets does it.
 */
public abstract class LangAccess {

	public static LangAccess access;

	/**
	 * Forgets a cause and what was suppressed. The exceptions that the machine throws, a
	 * null pointer's and the like, are one object each, made at boot, since there may be
	 * no memory or no free lock when one is needed. So what one was given would still be
	 * there the next time.
	 */
	public abstract void renew(Throwable t);

	/** The address of a class's structure, or an array type's descriptor. */
	public abstract int descriptor(Class<?> c);
}
