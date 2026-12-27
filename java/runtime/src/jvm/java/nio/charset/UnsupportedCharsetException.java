// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.nio.charset;

/** Thrown for a name of no charset here (status item 224). */
public class UnsupportedCharsetException extends IllegalArgumentException {

	private static final long serialVersionUID = 1457525358470002989L;

	private final String charsetName;

	public UnsupportedCharsetException(String charsetName) {
		super(String.valueOf(charsetName));
		this.charsetName = charsetName;
	}

	public String getCharsetName() {
		return charsetName;
	}
}
