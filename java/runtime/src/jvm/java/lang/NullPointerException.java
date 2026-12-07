// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class NullPointerException extends RuntimeException {
	public NullPointerException() {
	}
	public NullPointerException(String message) {
		super(message);
	}
}
