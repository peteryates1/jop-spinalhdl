// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang.invoke;

/** Only declared, for javac, which names it in a class with a serialisable lambda, in a
 *  method that the linker leaves out: JOP reads no objects from a stream. */
public final class SerializedLambda implements java.io.Serializable {
	private SerializedLambda() {
	}

	public String getFunctionalInterfaceClass() {
		return null;
	}

	public String getFunctionalInterfaceMethodName() {
		return null;
	}

	public String getFunctionalInterfaceMethodSignature() {
		return null;
	}

	public String getImplClass() {
		return null;
	}

	public String getImplMethodName() {
		return null;
	}

	public String getImplMethodSignature() {
		return null;
	}

	public int getImplMethodKind() {
		return 0;
	}

	public Object getCapturedArg(int i) {
		return null;
	}
}
