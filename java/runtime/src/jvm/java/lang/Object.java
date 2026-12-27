// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import com.jopdesign.sys.Native;

public class Object {

	/** Every call of it goes to ArrayCalls.getClass, by the linker. */
	public final Class<?> getClass() {
		return ArrayCalls.getClass(this);
	}

	public int hashCode() {
		return Native.toInt(this);
	}

	public boolean equals(Object that) {
		return this == that;
	}

	public String toString() {
		return ArrayCalls.text(this);
	}

	/** For an object: an array's goes to ArrayCalls.clone, by the linker. */
	protected Object clone() throws CloneNotSupportedException {
		if (!(this instanceof Cloneable)) throw new CloneNotSupportedException();
		return System.copy(this);
	}
}
