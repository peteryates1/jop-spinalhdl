// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.nio.charset;

/** Thrown for an illegal name (status item 224). */
public class IllegalCharsetNameException extends IllegalArgumentException {

	private static final long serialVersionUID = 1457525358470002989L;

	private final String charsetName;

	public IllegalCharsetNameException(String charsetName) {
		super(String.valueOf(charsetName));
		this.charsetName = charsetName;
	}

	public String getCharsetName() {
		return charsetName;
	}
}
