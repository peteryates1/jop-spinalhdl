// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * A static synchronized method locks its class, and lets go of it however it ends
 * (status item 224). Until 2026-12-26 the linker refused one. This core would not
 * notice a lock it kept, since it may take it again; so the count of the locks it
 * holds is read, in the method and after it.
 */
public class StaticSyncTest extends TestCase {

	private static int within;

	private static int locks() {
		return Native.rdIntMem(Const.RAM_LOCKCNT);
	}

	static synchronized int plain(int n) {
		within = locks();
		return n + 1;
	}

	static synchronized long early(int n) {
		if (n < 0) return -1;
		if (n == 0) return 1L << 40;
		return early(n - 1);
	}

	static synchronized void fails(int n) {
		within = locks();
		if (n > 0) fails(n - 1);
		throw new IllegalStateException();
	}

	static synchronized int catches() {
		try {
			fails(2);
		} catch (IllegalStateException e) {
			return locks();
		}
		return -1;
	}

	synchronized int member() {
		return plain(1) + locks();
	}

	public String toString() {
		return "StaticSyncTest";
	}

	private static boolean check(String probe, int is, int want) {
		if (is != want) {
			System.out.print(probe);
			System.out.print(" is ");
			System.out.print(is);
			System.out.println(" failed");
		}
		return is == want;
	}

	public boolean test() {
		boolean ok = true;
		int before = locks();
		ok &= check(" returned", plain(4), 5);
		ok &= check(" locked within", within, before + 1);
		ok &= check(" unlocked after", locks(), before);
		ok &= check(" several returns", (int) (early(3) >>> 40) + (int) early(-1), 0);
		ok &= check(" unlocked after those", locks(), before);
		int caught = 0;
		try {
			fails(2);
		} catch (IllegalStateException e) {
			caught = 1;
		}
		ok &= check(" thrown", caught, 1);
		ok &= check(" locked within three", within, before + 3);
		ok &= check(" unlocked after it threw", locks(), before);
		ok &= check(" caught in another", catches(), before + 1);
		ok &= check(" unlocked after that", locks(), before);
		ok &= check(" from a member", member(), before + 3);
		ok &= check(" unlocked at the end", locks(), before);
		return ok;
	}
}
