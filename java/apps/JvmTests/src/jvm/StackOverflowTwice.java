// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  A HARDWARE STACK OVERFLOW, CAUGHT, AND CAUGHT AGAIN -- status item 185.

  `spOvReg` (StackStage) was set at the stack limit and never cleared, and
  `Sys` raises EXC_SPOV on the RISING edge of `spOv = spOvReg || arFault`. So
  the first overflow of a run raised StackOverflowError and every later one
  raised nothing -- and on the stack-cache design the spill-region fault
  (`arFault`), ORed into the same level, could no longer raise either.

  This recurses until StackOverflowError, catches it, and does it three times.
  Each time a local of the catching frame must have survived, and the method
  must return normally -- the suite printing its last line proves the frames
  below this one survived the recovery too.

  The spill-region fault (`arFault`, an AR access past the region) is
  StackArFault's, which runs before this in SpOvAll (status item 195).

  Stack-cache cores only (SpOvAll on JopJvmTestsStackCacheBramSim). Without the
  cache there are 192 stack words and no room to recover: an overflow there is
  reported uncaught and ends the program (JVMHelp.except()).
*/
package jvm;

public class StackOverflowTwice extends TestCase {

	public String toString() {
		return "StackOverflowTwice";
	}

	static int depth;

	static int down(int n) {
		depth = n;
		return down(n + 1) + 1;
	}

	/** One overflow: caught here, and this frame's local intact after it. */
	static boolean once(int tag) {
		int mine = tag * 7 + 3;
		boolean caught = false;
		depth = 0;
		try {
			down(0);
		} catch (StackOverflowError e) {
			caught = true;
		}
		return caught && depth > 10 && mine == tag * 7 + 3;
	}

	public boolean test() {
		boolean ok = true;
		for (int i = 1; i <= 3; i++) {
			boolean r = once(i);
			if (!r) {
				System.out.print(" overflow ");
				System.out.print(i);
				System.out.print(" not caught");
			}
			ok &= r;
		}
		return ok;
	}
}
