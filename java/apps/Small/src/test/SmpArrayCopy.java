// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * DOES System.arraycopy SURVIVE A COLLECTION THAT MOVES ITS ARRAYS? -- status
 * item 182.
 *
 * `arraycopy` read the source and destination DATA pointers once and then
 * copied element by element across many bytecode boundaries. A core halts for
 * a collection at a bytecode boundary, so a minor GC on another core can
 * promote either array mid-copy. The remaining reads then come from the dead
 * nursery copy, and the remaining writes land in it -- lost, and outside the
 * tenure window, so no card is set either.
 *
 * Core 1 repeatedly builds a young `Object[]` of fresh `Item`s and copies it
 * twice: into a young destination, and into `tenured`, a destination core 0
 * allocated first (promoted by the first minors). Then it checks:
 *
 *   - every destination element is the source's element (identity);
 *   - at the start of the NEXT round, after more collections, every element
 *     of `tenured` is still the Item with the id it was given -- the young
 *     references `arraycopy` stored into tenured memory were carded, so the
 *     collector kept them (item 192's missing arraycopy coverage).
 *
 * Then it copies a young `int[]` several of `arraycopy`'s locked chunks long
 * into fresh young arrays, and moves it up by one within itself (a backward,
 * overlapping copy). The fixed `arraycopy` locks out collections only WITHIN a
 * chunk (64 elements), so a copy no longer than one chunk can never be
 * overlapped: in the sim, where N is 32, only these copies can be.
 *
 * Core 0 allocates garbage to drive minor collections; fewer than MINORS, or
 * fewer than two rounds, and the verdict is INCONCLUSIVE. A copy is OVERLAPPED
 * when the minor count changed while it ran. The count is reported, not
 * required: on the old `arraycopy` copies overlap (2-8 of 56 in the sim) and come
 * out wrong, but the fixed one keeps collections out of each chunk, and in the
 * sim core 1 takes the lock back between chunks before core 0's collector gets
 * it, so there none overlap (on the A-E115FB, 6 of 268 did). A green run
 * therefore says nothing alone; the red run on the old runtime is what shows
 * this test reaches the hazard.
 *
 * Run by `JopSmpArrayCopySim`.
 */
public class SmpArrayCopy implements Runnable {

	static final class Item {
		int id;
		Item(int id) { this.id = id; }
	}

	/**
	 * Elements per copy, and minor collections core 0 drives, both sized from
	 * the nursery in core0(). The sim's heap is ~14 KB after the image, so
	 * there N is 32 and 24 minors overlap a few copies. A board's nursery is
	 * thousands of times larger, minors are far apart, and 32-element copies
	 * were never overlapped (0 of 5,036 on the A-E115FB): there N grows with
	 * the nursery, and the run is longer.
	 */
	static int N, MINORS;
	/** int elements per primitive copy: four of arraycopy's 64-element chunks, or N. */
	static int INTS;
	/** Primitive copies per round. */
	static final int INT_REPS = 4;
	/** Idle iterations between core 0's allocations. */
	static final int PACE = 100;

	static volatile int stop;
	static volatile Object junk;
	static Object[] tenured;
	static volatile int phase;
	static int started, done, rounds, copies, overlapped, bad, badRound = -1, badIdx = -1, badKind;

	static void worker() {
		started = 1;
		int base = 0, prev = -1;
		while (stop == 0) {
			phase = 1;
			// The tenured destination must still hold last round's Items.
			if (prev >= 0) {
				for (int i = 0; i < N; i++) {
					Object o = tenured[i];
					if (o == null || ((Item) o).id != prev + i) { note(3, i); break; }
				}
			}
			phase = 2;
			Object[] src = new Object[N];
			for (int i = 0; i < N; i++) src[i] = new Item(base + i);
			Object[] dst = new Object[N];

			phase = 3;
			int m0 = GC.gcMinorCount;
			System.arraycopy(src, 0, dst, 0, N);
			if (GC.gcMinorCount != m0) overlapped++;
			copies++;
			for (int i = 0; i < N; i++) if (dst[i] != src[i]) { note(1, i); break; }

			phase = 4;
			m0 = GC.gcMinorCount;
			System.arraycopy(src, 0, tenured, 0, N);
			if (GC.gcMinorCount != m0) overlapped++;
			copies++;
			for (int i = 0; i < N; i++) if (tenured[i] != src[i]) { note(2, i); break; }

			phase = 5;
			int[] a = new int[INTS];
			for (int i = 0; i < INTS; i++) a[i] = base ^ (i << 12) ^ 0x5A5A0000;
			for (int r = 0; r < INT_REPS; r++) {
				int[] b = new int[INTS];
				m0 = GC.gcMinorCount;
				System.arraycopy(a, 0, b, 0, INTS);
				if (GC.gcMinorCount != m0) overlapped++;
				copies++;
				for (int i = 0; i < INTS; i++) if (b[i] != a[i]) { note(4, i); break; }
			}
			phase = 6;
			m0 = GC.gcMinorCount;
			System.arraycopy(a, 0, a, 1, INTS - 1);
			if (GC.gcMinorCount != m0) overlapped++;
			copies++;
			if (a[0] != (base ^ 0x5A5A0000)) note(5, 0);
			else for (int i = 1; i < INTS; i++) if (a[i] != (base ^ ((i - 1) << 12) ^ 0x5A5A0000)) { note(5, i); break; }

			prev = base;
			base += N;
			rounds++;
		}
		done = 1;
		for (;;) { }
	}

	/**
	 * kind: 1 young destination, 2 tenured destination, 3 tenured lost its
	 * Item, 4 int[] destination, 5 int[] moved up by one within itself.
	 */
	static void note(int kind, int i) {
		bad++;
		if (badRound < 0) { badRound = rounds; badIdx = i; badKind = kind; }
	}

	static void core0() {
		int cpuCnt = Native.rdMem(Const.IO_CPUCNT);
		int nursery = GC.nurseryTop - GC.nurseryBase;
		N = nursery >> 6;
		if (N < 32) N = 32;
		if (N > 2048) N = 2048;
		MINORS = nursery > 8192 ? 200 : 24;
		INTS = N > 256 ? N : 256;
		// Junk sized so a minor takes ~1,000 of core 0's allocations anywhere.
		int junkLen = nursery >> 10;
		if (junkLen < 16) junkLen = 16;
		tenured = new Object[N];
		// Promote `tenured` before core 1 starts, so the second copy really
		// targets tenured memory.
		int g0 = GC.gcMinorCount;
		for (int i = 0; i < 200000 && GC.gcMinorCount - g0 < 2; i++) junk = new int[junkLen];
		Native.wr(1, Const.IO_SIGNAL);
		for (int i = 0; i < 1000000 && started == 0; i++) { }
		if (cpuCnt < 2 || started == 0) {
			JVMHelp.wr("SMPARRAYCOPY STALLED (core 1 did not start)\r\n");
			return;
		}
		g0 = GC.gcMinorCount;
		// Paced, so core 1 is not starved of the allocation lock.
		for (int i = 0; i < 2000000 && GC.gcMinorCount - g0 < MINORS; i++) {
			junk = new int[junkLen];
			for (int k = 0; k < PACE; k++) { }
		}
		int minors = GC.gcMinorCount - g0;
		stop = 1;
		// Core 1 finishes its round first; on a board one round of 2048-element
		// copies outlasts a short wait, and reporting while it still allocates
		// lost the verdict line.
		for (int i = 0; i < 50000000 && done == 0; i++) { }
		report(minors);
	}

	static void report(int minors) {
		JVMHelp.wr("SmpArrayCopy: n ");
		wrInt(N);
		JVMHelp.wr(" minors ");
		wrInt(minors);
		JVMHelp.wr(" rounds ");
		wrInt(rounds);
		JVMHelp.wr(" copies ");
		wrInt(copies);
		JVMHelp.wr(" overlapped ");
		wrInt(overlapped);
		JVMHelp.wr(" phase ");
		wrInt(phase);
		JVMHelp.wr(" bad ");
		wrInt(bad);
		JVMHelp.wr(" done ");
		wrInt(done);
		if (bad > 0) {
			JVMHelp.wr(" first kind ");
			wrInt(badKind);
			JVMHelp.wr(" round ");
			wrInt(badRound);
			JVMHelp.wr(" index ");
			wrInt(badIdx);
		}
		JVMHelp.wr("\r\n");
		if (done == 0) JVMHelp.wr("SMPARRAYCOPY STALLED (core 1 did not finish)\r\n");
		else if (bad > 0) JVMHelp.wr("SMPARRAYCOPY FAIL (an arraycopy lost or misread elements across a collection)\r\n");
		else if (minors < MINORS || rounds < 2) JVMHelp.wr("SMPARRAYCOPY INCONCLUSIVE\r\n");
		else JVMHelp.wr("SMPARRAYCOPY OK\r\n");
	}

	/**
	 * Prints without allocating. `Integer.toString` allocates, and an
	 * allocation here can start a minor collection a few frames deeper than
	 * the junk loop's; on the BRAM sim's stack that overflowed (a
	 * StackOverflowError in the report, before any number was printed).
	 */
	static void wrInt(int v) {
		if (v < 0) { JVMHelp.wr('-'); v = -v; }
		int d = 1;
		while (v / d >= 10) d *= 10;
		for (; d > 0; d /= 10) JVMHelp.wr('0' + (v / d) % 10);
	}

	public void run() {
		if (Native.rdMem(Const.IO_CPU_ID) == 0) core0();
		else worker();
	}

	public static void main(String[] args) {
		new SmpArrayCopy().run();
	}
}
