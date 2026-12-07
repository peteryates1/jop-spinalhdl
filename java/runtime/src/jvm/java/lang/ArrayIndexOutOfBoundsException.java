// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

public class ArrayIndexOutOfBoundsException extends IndexOutOfBoundsException {

	public ArrayIndexOutOfBoundsException() {
	}

	public ArrayIndexOutOfBoundsException(String s) {
		super(s);
	}

	public ArrayIndexOutOfBoundsException(int index) {
		super("Array index out of range: " + index);
	}
}
