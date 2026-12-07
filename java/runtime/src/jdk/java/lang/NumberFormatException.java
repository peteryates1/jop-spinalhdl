// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class NumberFormatException extends IllegalArgumentException {

	private static final long serialVersionUID = 6751378892046668104L;

	public NumberFormatException() {
	}

	public NumberFormatException(java.lang.String message) {
		super(message);
	}

	public NumberFormatException(java.lang.String message, java.lang.Throwable cause) {
		super(message, cause);
	}

	public NumberFormatException(java.lang.Throwable cause) {
		super(cause);
	}

}
