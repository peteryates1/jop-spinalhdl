// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

/**
 * The root of the unchecked exceptions: an Exception, as the Java language has
 * it (JLS 11.1.1), so `catch (Exception e)` catches it. It extended Throwable
 * directly from the JDK class-library port (309f4518) until 2026-12-25, and
 * such a handler missed every NullPointerException, ArithmeticException and
 * other runtime exception (status item 218; ExceptionHierarchyTest). The
 * original JOP's library had it right.
 */
public class RuntimeException extends Exception {

	public RuntimeException() {
	}
	
	public RuntimeException(String message) {
		super(message);
	}

	public RuntimeException(String message, Throwable cause) {
		super(message);
	}

	public RuntimeException(Throwable cause) {
		super(cause == null ? null : cause.toString());
	}

}
