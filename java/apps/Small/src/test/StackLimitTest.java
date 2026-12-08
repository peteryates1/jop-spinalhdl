// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * WHERE the stack overflows, to the word (status item 189).
 *
 * Recursion climbs to about 40 words below Const.STACK_LIMIT; then one
 * expression, mark(0) + (mark(1) + (mark(2) + ...)), calls mark() with one
 * more operand on the stack each time, so each call runs one word deeper than
 * the last. mark() prints its Native.getSP() through inline UART writes -- no
 * method call, almost no stack -- so the last SP printed before the
 * StackOverflowError report fixes the point of the overflow to one word.
 * JopSim and the RTL must print the same lines: an off-by-one between JopSim's
 * SP and the hardware's shows here.
 *
 * Since status item 198 the overflow is CAUGHT on this design too (the
 * 512-word stack's 96-word margin holds the handler), and the run ends at
 * "STACKLIMIT OK". It used to end in the uncaught report; that report now
 * traces the real frames at the overflow point, where the RTL can take a
 * second, nested overflow exception -- SP oscillates at the limit inside one
 * bytecode, and the RTL sees every cycle while JopSim samples at each fetch --
 * so JopSim and the RTL print different traces. Catching it keeps the
 * comparison to what both decide: the SP, to the word.
 *
 * Build:  make -C java/apps/Small APP_NAME=StackLimitTest APP_PKG=test
 */
public class StackLimitTest {

	static final char[] HEX = { '0', '1', '2', '3', '4', '5', '6', '7',
	                            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f' };

	/** Prints "p<sp in hex>" with no method call, and returns i. */
	static int mark(int i) {
		int sp = Native.getSP();
		while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
		Native.wr('p', Const.IO_UART);
		while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
		Native.wr(HEX[(sp >>> 8) & 15], Const.IO_UART);
		while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
		Native.wr(HEX[(sp >>> 4) & 15], Const.IO_UART);
		while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
		Native.wr(HEX[sp & 15], Const.IO_UART);
		while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
		Native.wr('\n', Const.IO_UART);
		return i;
	}

	static int probe() {
		return mark(0) + (mark(1) + (mark(2) + (mark(3) + (mark(4) + (mark(5)
			+ (mark(6) + (mark(7) + (mark(8) + (mark(9) + (mark(10) + (mark(11)
			+ (mark(12) + (mark(13) + (mark(14) + (mark(15) + (mark(16) + (mark(17)
			+ (mark(18) + (mark(19) + (mark(20) + (mark(21) + (mark(22) + (mark(23)
			+ (mark(24) + (mark(25) + (mark(26) + (mark(27) + (mark(28) + (mark(29)
			+ (mark(30) + (mark(31) + (mark(32) + (mark(33) + (mark(34) + (mark(35)
			+ (mark(36) + (mark(37) + (mark(38) + mark(39)))))))))))))))))))))))))))))))))))))));
	}

	static int climb(int d) {
		if (Native.getSP() >= Const.STACK_LIMIT - 40) return probe();
		return climb(d + 1) + 1;
	}

	public static void main(String[] args) {
		JVMHelp.wr("StackLimitTest start\n");
		JVMHelp.wr("limit "); JVMHelp.wr(Integer.toString(Const.STACK_LIMIT)); JVMHelp.wr("\n");
		try {
			int r = climb(0);
			JVMHelp.wr("STACKLIMIT NO OVERFLOW " + r + "\n");
		} catch (StackOverflowError e) {
			JVMHelp.wr("caught\n");
			JVMHelp.wr("STACKLIMIT OK\n");
		}
		for (;;) { }
	}
}
