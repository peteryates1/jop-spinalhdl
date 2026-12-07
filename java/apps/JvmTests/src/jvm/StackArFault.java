// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  A STACK ACCESS BY ADDRESS PAST THE SPILL REGION -- status item 195.

  On a stack-cache core, `Native.rdIntMem`/`wrIntMem` (`star`, then
  `ldmi`/`stmi`) at an address past the core's spill region reaches no memory
  and raises `arFault`, ORed into `spOv` (item 133), which `Sys` turns into
  EXC_SPOV. The program must see a StackOverflowError it can catch. It hung
  instead: the name printed, then nothing (20M cycles, max SP 169).

  One read and one write, each caught; a local of this frame must survive
  both. 60000 is past every region a stack-cache build gives a core (8192
  words on a board, 16384 in JopJvmTestsStackCacheBramSim) and inside the
  16-bit virtual stack address.

  Stack-cache cores only: without one, AR addresses the stack RAM itself,
  modulo its size, and nothing faults.
*/
package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

public class StackArFault extends TestCase {

	public String toString() {
		return "StackArFault";
	}

	static final int PAST = 60000;
	static int sink;

	public boolean test() {
		if (Const.STACK_CACHE == 0) return true;   // nothing to fault
		int mine = 0x195;
		boolean rd = false, wr = false;
		try {
			sink = Native.rdIntMem(PAST);
		} catch (StackOverflowError e) {
			rd = true;
		}
		if (!rd) System.out.print(" read not faulted");
		try {
			Native.wrIntMem(0x5A5A, PAST);
		} catch (StackOverflowError e) {
			wr = true;
		}
		if (!wr) System.out.print(" write not faulted");
		return rd && wr && mine == 0x195;
	}
}
