// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang;

import com.jopdesign.sys.Literals;

import java.util.HashMap;

/** Of all equal strings the one that String.intern gives: a literal if there is one. */
final class Interned {

	private static HashMap<String, String> all;

	private Interned() {
	}

	static synchronized String of(String s) {
		if (all == null) all = new HashMap<String, String>();
		String one = all.get(s);
		if (one == null) {
			one = Literals.find(s);
			if (one == null) one = s;
			all.put(one, one);
		}
		return one;
	}
}
