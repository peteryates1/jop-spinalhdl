// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import com.jopdesign.sys.Native;

public class Object {

	public int hashCode() {
		return Native.toInt(this);
	}

	public boolean equals(Object that) {
		return this == that;
	}

	public String toString() {
		return "Object " + hashCode();
	}
}
