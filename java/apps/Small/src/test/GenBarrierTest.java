// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;

/**
 * A result that DEPENDS on the card-marking barrier (status item 189).
 *
 * A minor GC traces the nursery from the roots and from the dirty cards of
 * tenure; it does not trace tenure itself. So a young object whose only
 * reference sits in a TENURED object survives only if the store of that
 * reference marked the tenured object's card. This test makes exactly that
 * case and nothing else: `holder` is tenured first (every survivor of a minor
 * GC is promoted), then each round stores fresh young Cells into it, churns
 * through two minor GCs with nothing else referring to the Cells, and checks
 * every Cell's value. A Cell in a tenured object's field and one in a static
 * are checked the same way (status item 192).
 *
 * MultiArrayGcTest does not do this: it passes with the barrier switched off,
 * measured in JopSim 2026-12-07. This one must not.
 *
 * Build:  make -C java/apps/Small APP_NAME=GenBarrierTest APP_PKG=test
 */
public class GenBarrierTest {

	static final int N = 64;        // cells per round
	static final int ROUNDS = 16;

	static class Cell {
		int v;
		int pad0, pad1, pad2;       // a few words, so churn and cells mix
		Cell(int v) { this.v = v; }
	}

	static Cell[] holder;           // tenured; the ONLY path to the Cells (aastore)

	// The same case through the other two reference stores (status item 192):
	// a tenured object's field (putfield) and a static (putstatic). Statics are
	// a root of every minor GC, so `solo` checks that; `box.c` needs the card
	// mark, like holder[].
	static class Box {
		Cell c;
		int pad0, pad1;
	}
	static Box box;                 // tenured; the ONLY path to box.c
	static Cell solo;               // the ONLY path to its Cell
	static int[] sink;              // churn target, overwritten constantly

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char) ('0' + d)); lead = true; }
		}
	}

	/** The putfield and putstatic stores, in a frame of their own: the stack
	 *  is a conservative root, and in main's frame a stale operand-stack slot
	 *  kept the new Cells alive whatever the barrier or the static roots did.
	 *  churnMinors runs in the same stack words next and overwrites them. */
	static void store(int r) {
		box.c = new Cell(r * 1000 + 900);           // putfield, tenured -> young
		solo = new Cell(r * 1000 + 901);            // putstatic
	}

	/** Allocate garbage until `n` more minor GCs have run. */
	static void churnMinors(int n) {
		int target = GC.gcMinorCount + n;
		int guard = 0;
		while (GC.gcMinorCount < target && guard < 1000000) {
			sink = new int[16];
			guard++;
		}
	}

	public static void main(String[] args) {
		JVMHelp.wr("GenBarrierTest start\n");

		holder = new Cell[N];
		box = new Box();
		churnMinors(1);             // holder and box survive one minor GC: promoted

		int bad = 0, nulls = 0, badField = 0, badStatic = 0, minors0 = GC.gcMinorCount;
		for (int r = 0; r < ROUNDS; ++r) {
			for (int i = 0; i < N; ++i) {
				holder[i] = new Cell(r * 1000 + i);    // tenured -> young store
			}
			store(r);
			churnMinors(2);
			int badR = 0;
			for (int i = 0; i < N; ++i) {
				Cell c = holder[i];
				if (c == null) { ++nulls; ++badR; continue; }
				if (c.v != r * 1000 + i) { ++bad; ++badR; }
			}
			if (box.c == null || box.c.v != r * 1000 + 900) { ++badField; ++badR; }
			if (solo == null || solo.v != r * 1000 + 901) { ++badStatic; ++badR; }
			// What the collector saw this round. None of it is a time, so a
			// faithful model prints the same numbers as the RTL: the JopSim
			// differential compares these lines (status item 189).
			JVMHelp.wr("r"); wrInt(r);
			JVMHelp.wr(" m"); wrInt(GC.gcMinorCount);
			JVMHelp.wr(" f"); wrInt(GC.freeMemory());
			JVMHelp.wr(" n"); wrInt(GC.gcMinorNurseryWords);
			JVMHelp.wr(" p"); wrInt(GC.gcMinorPromotedWords);
			JVMHelp.wr(" s"); wrInt(GC.gcSweptHandles);
			JVMHelp.wr(" c"); wrInt(GC.gcCopiedHandles);
			JVMHelp.wr(" x"); wrInt(GC.gcReclaimedHandles);
			JVMHelp.wr(" bad"); wrInt(badR);
			JVMHelp.wr("\n");
		}
		int minors = GC.gcMinorCount - minors0;

		JVMHelp.wr("minor GCs "); wrInt(minors);
		JVMHelp.wr(", wrong "); wrInt(bad);
		JVMHelp.wr(", null "); wrInt(nulls);
		JVMHelp.wr(", field "); wrInt(badField);
		JVMHelp.wr(", static "); wrInt(badStatic);
		JVMHelp.wr("\n");
		// No minor GC means nothing was tested: classic GC, or a churn that
		// never filled the nursery.
		if (minors >= 2 * ROUNDS && bad == 0 && nulls == 0 && badField == 0 && badStatic == 0) {
			JVMHelp.wr("GENBARRIER OK\n");
		} else {
			JVMHelp.wr("GENBARRIER FAIL\n");
		}
		for (;;) { }
	}
}
