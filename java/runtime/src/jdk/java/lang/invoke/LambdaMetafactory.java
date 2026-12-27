// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang.invoke;

/** Only declared, for javac, which makes each lambda a call of one of these: see
 *  MethodHandle. The linker writes the class that they would. */
public class LambdaMetafactory {
	private LambdaMetafactory() {
	}

	public static CallSite metafactory(MethodHandles.Lookup caller, String invokedName, MethodType invokedType,
			MethodType samMethodType, MethodHandle implMethod, MethodType instantiatedMethodType) {
		throw new UnsupportedOperationException();
	}

	public static CallSite altMetafactory(MethodHandles.Lookup caller, String invokedName, MethodType invokedType, Object... args) {
		throw new UnsupportedOperationException();
	}
}
