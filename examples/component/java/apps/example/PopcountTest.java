// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package example;

import com.jopdesign.hw.Popcount;
import com.jopdesign.sys.JVMHelp;

/** Popcount through its generated driver, against a count in Java. */
public class PopcountTest {

	static int ones(int v) {
		int n = 0;
		for (; v != 0; v &= v - 1) ++n;
		return n;
	}

	public static void main(String[] args) {
		JVMHelp.wr("PopcountTest\n");
		Popcount p = Popcount.getInstance();
		boolean ok = true;
		int r = 0x12345678;
		for (int i = 0; i < 1000; ++i) {
			r ^= r << 13;
			r ^= r >>> 17;
			r ^= r << 5;
			p.value = r;
			ok &= p.value == r && p.ones == ones(r);
		}
		p.value = -1;
		ok &= p.ones == 32;
		p.value = 0;
		ok &= p.ones == 0;
		JVMHelp.wr(ok ? "POPCOUNT OK\n" : "POPCOUNT FAIL\n");
	}
}
