// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class RuntimeException extends Throwable {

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
