// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class IllegalStateException extends RuntimeException {

	private static final long serialVersionUID = 5083267876733660796L;

	public IllegalStateException() {
	}

	public IllegalStateException(java.lang.String message) {
		super(message);
	}

	public IllegalStateException(java.lang.String message, java.lang.Throwable cause) {
		super(message, cause);
	}

	public IllegalStateException(java.lang.Throwable cause) {
		super(cause);
	}

}
