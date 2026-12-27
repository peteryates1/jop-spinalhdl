// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.sys;

/**
 * The program's own string literals, for String.intern: they lie one after another in the
 * image, as jop.build.StringInfo writes them. Each is seven words and its characters, and
 * three of the seven are addresses within itself. What follows the last has no such words.
 */
public final class Literals {

	private Literals() {
	}

	/** The literal that is equal to this, or null. */
	public static String find(String s) {
		int at = Native.rdMem(Const.IMAGE_SPECIAL) + Const.SPECIAL_PTRS;
		at += 1 + Native.rdMem(at);								// after the class initialisers
		int n = s.length();
		while (Native.rdMem(at) == at + 6 && Native.rdMem(at + 4) == at + 7 && Native.rdMem(at + 6) == at + 4) {
			int length = Native.rdMem(at + 5), i = 0;
			if (length == n) {
				while (i < n && Native.rdMem(at + 7 + i) == s.charAt(i)) ++i;
				if (i == n) return (String) Native.toObject(at);
			}
			at += 7 + length;
		}
		return null;
	}
}
