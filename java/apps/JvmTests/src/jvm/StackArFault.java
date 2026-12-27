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
  both. The address is past the core's region and inside its stack pointer's
  range: 60000 for a stack of up to 32768 words (8192 unless a design asks;
  16384 in JopJvmTestsStackCacheBramSim), and past the design's own stack for a
  larger one (status item 227; it was always 60000, a word of such a stack).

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

	static final int PAST = Const.STACK_SIZE < 59000 ? 60000 : Const.STACK_SIZE + 1000;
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
