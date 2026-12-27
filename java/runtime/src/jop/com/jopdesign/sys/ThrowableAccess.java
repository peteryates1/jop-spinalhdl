// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.sys;

/**
 * What the machine does with a Throwable that a program may not: Throwable gives it, as
 * the JDK's SharedSecrets does it (status item 224). The exceptions that the machine
 * throws, a null pointer's and the like, are one object each, made at boot, since there
 * may be no memory or no free lock when one is needed. So a cause or a suppressed
 * exception that one was given would still be there the next time.
 */
public abstract class ThrowableAccess {

	public static ThrowableAccess access;

	/** Forgets both. */
	public abstract void renew(Throwable t);
}
