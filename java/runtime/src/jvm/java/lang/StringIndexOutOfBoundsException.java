// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class StringIndexOutOfBoundsException extends IndexOutOfBoundsException {

	public StringIndexOutOfBoundsException() {
	}
	
	public StringIndexOutOfBoundsException(int index) {
		super("String index out of range: " + index);
	}
}
