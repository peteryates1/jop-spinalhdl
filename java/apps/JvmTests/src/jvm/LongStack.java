// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.Native;

/**
 * A stack of more than 65,536 words (status item 227), with its own main: it
 * needs a design that has one, `stackcache=131072`. On any other it says so
 * and fails.
 *
 * It climbs past word 65,536 and comes back three times: only climbing; with
 * the collector at the bottom, when the one reference to every 16th frame's
 * object is in that frame; and by an exception, caught at the top. Then it
 * runs off the stack's end.
 *
 * A pointer of 16 bits comes round to word 0 at 65,536, where the microcode has
 * its variables. A collector that looks at 65,536 words loses the objects above.
 */
public class LongStack {

	/** Far enough past 65,536 that the banks on the chip all lie above it. */
	static final int GOAL = 65536 + 1024;

	static final int CLIMB = 0, COLLECT = 1, THROW = 2, OVERFLOW = 3;

	static final class Box {
		final int magic;

		Box(int magic) {
			this.magic = magic;
		}
	}

	static final class Bottom extends RuntimeException {
		private static final long serialVersionUID = 1;
	}

	static int what, deepest, frames, wrong, lost;

	/** Its 24 locals are most of its frame, so that few calls go far. */
	static int descend(int n) {
		int a = n, b = n + 1, c = n + 2, d = n + 3, e = n + 4, f = n + 5, g = n + 6, h = n + 7, i = n + 8, j = n + 9;
		int k = n + 10, l = n + 11, m = n + 12, o = n + 13, p = n + 14, q = n + 15, s = n + 16, t = n + 17, u = n + 18;
		int v = n + 19;
		Box held = (n & 15) == 0 ? new Box(0x5eed0000 + n) : null;
		int r = 0;
		int sp = Native.getSP();
		if (sp > deepest) deepest = sp;
		if (what != OVERFLOW && sp >= GOAL) {
			frames = n;
			bottom();
		} else {
			r = descend(n + 1);
		}
		if (a + b + c + d + e + f + g + h + i + j + k + l + m + o + p + q + s + t + u + v != 20 * n + 190
			|| (a ^ v) != (n ^ (n + 19)) || (k ^ m) != ((n + 10) ^ (n + 12))) ++wrong;
		if (held != null && held.magic != 0x5eed0000 + n) ++lost;
		return r + 1;
	}

	static void bottom() {
		if (what == THROW) throw new Bottom();
		if (what == COLLECT) {
			GC.gc();
			// Over what it freed.
			for (int i = 0; i < 400; ++i) new Box(i);
		}
	}

	static boolean run(String name, int how) {
		what = how;
		deepest = frames = wrong = lost = 0;
		System.out.print(name);
		boolean ok;
		try {
			int r = descend(0);
			ok = how <= COLLECT && r == frames + 1;
		} catch (Bottom e) {
			ok = how == THROW;
		} catch (StackOverflowError e) {
			ok = how == OVERFLOW && deepest >= Const.STACK_LIMIT - 64;
		}
		ok &= deepest > 65536 + 3 * 192 && wrong == 0 && lost == 0;
		System.out.print(" to word " + deepest + ", " + frames + " frames, " + wrong + " wrong, " + lost + " lost");
		System.out.println(ok ? " ok" : " failed!");
		return ok;
	}

	public static void main(String[] args) {
		System.out.println("LongStack: 4 tests");
		System.out.println("the stack ends at word " + Const.STACK_LIMIT);
		if (Const.STACK_LIMIT <= GOAL) {
			System.out.println("LongStack failed! It needs a design with stackcache=131072");
			return;
		}
		run("climb", CLIMB);
		run("collect", COLLECT);
		run("throw", THROW);
		run("overflow", OVERFLOW);
		System.out.println("LongStack done");
	}
}
