// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class IllegalArgumentException extends RuntimeException {

	private static final long serialVersionUID = -6268746629144039879L;

	public IllegalArgumentException() {
	}

	public IllegalArgumentException(java.lang.String message) {
		super(message);
	}

	public IllegalArgumentException(java.lang.String message, java.lang.Throwable cause) {
		super(message, cause);
	}

	public IllegalArgumentException(java.lang.Throwable cause) {
		super(cause);
	}

}
