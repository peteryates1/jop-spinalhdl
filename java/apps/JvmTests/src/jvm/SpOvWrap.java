// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  A stack overflow by ONE large frame, on a core with no stack cache (status
  item 197). Its own main, like SpOvAll: the overflow ends the program.

  The non-cache stack is a 256-word RAM with an 8-bit SP (or 2^ramWidth
  words, `stack=512`); spOv rises at SP >= Const.STACK_LIMIT, 239 at 256
  words with the original 16-word margin. The invoke microcode moves SP up by a
  method's locals (varcnt, up to 31 words) in ONE `stsp`, then pushes the
  5-word frame. A call made with SP just under 239 and 18+ locals therefore
  lands SP past 255, which wraps to the bottom of the RAM -- the microcode's
  scratch variables and constants, 0-63 -- and SP never reads >= 239, so no
  overflow is raised.

  Without a stack cache an overflow is fatal by design (item 185): the right
  outcome is "Uncaught exception: java.lang.StackOverflowError" before big() returns.
  If big() returns, SP wrapped and nothing noticed; it prints the SP it saw.
  Judged by SimVerdict.fatalStackOverflow (JopJvmTestsBramSim).
*/
package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

public class SpOvWrap {

	// spOv's threshold (SP >= LIMIT); climb to a little under it.
	static final int LIMIT = Const.STACK_LIMIT;
	static final int NEAR = LIMIT - 12;

	static int bigSp;

	/** 31 locals, no arguments: varcnt = 31, the most one invoke adds. */
	static int big() {
		int a0 = 0, a1 = 1, a2 = 2, a3 = 3, a4 = 4, a5 = 5, a6 = 6, a7 = 7;
		int a8 = 8, a9 = 9, a10 = 10, a11 = 11, a12 = 12, a13 = 13, a14 = 14;
		int a15 = 15, a16 = 16, a17 = 17, a18 = 18, a19 = 19, a20 = 20;
		int a21 = 21, a22 = 22, a23 = 23, a24 = 24, a25 = 25, a26 = 26;
		int a27 = 27, a28 = 28, a29 = 29;
		int a30 = Native.getSP();
		bigSp = a30;
		return a0 + a1 + a2 + a3 + a4 + a5 + a6 + a7 + a8 + a9 + a10 + a11
				+ a12 + a13 + a14 + a15 + a16 + a17 + a18 + a19 + a20 + a21
				+ a22 + a23 + a24 + a25 + a26 + a27 + a28 + a29;
	}

	static int climbSp;

	/** Small frames up to NEAR, then the big one. */
	static int climb(int d) {
		int sp = Native.getSP();
		if (sp >= NEAR) {
			climbSp = sp;
			return big();
		}
		return climb(d + 1) + 1;
	}

	public static void main(String[] args) {
		System.out.println("SpOvWrap: 1 tests");
		System.out.print("BigFrameOverflow");
		climb(0);
		// Reached only if no overflow was raised.
		System.out.print(" failed! no StackOverflowError: SP ");
		System.out.print(climbSp);
		System.out.print(" before the call, ");
		System.out.print(bigSp);
		System.out.print(" inside it (limit ");
		System.out.print(LIMIT);
		System.out.println(")");
		System.out.println("SpOvWrap done");
	}
}
