// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.*;

/**
 * Is GcStressTest's falling free memory a leak? (status item 64)
 *
 * GcStressTest prints GC.freeMemory() after every round and it falls ~0.4 B a
 * round on every board, never recovering. Under the generational collector
 * freeMemory() is the OLD generation's gap (allocPtr - copyPtr): nursery
 * allocation does not move it, PROMOTION does, and only a major collection
 * gives it back. So a steady decline is what floating garbage in tenure looks
 * like -- objects live at the instant of a minor GC, promoted, dead later --
 * and also what a leak looks like. A full collection tells them apart: after
 * one, free memory must return to what it was after the first, because the
 * live data is the same.
 *
 * Prints the readings, the drift, the collection counts and what each minor
 * collection promoted, then "TENURE DRIFT RECOVERED" or "LEAK <bytes>".
 *
 * NOISE. The stack scan is conservative: a stale stack word that happens to
 * hold a dead array's handle keeps that array through a FULL collection too
 * (status item 206). On the RTL that is 5-6 of these int[32] per collection,
 * varying from one to the next (434,040..435,456 B); JopSim's stack holds no
 * such words and reads exactly. So "recovered" allows NOISE_BYTES, about eight
 * arrays -- far below what a leak leaves after ROUNDS: 0.05 B a round, an
 * eighth of the board's GcStressTest figure, is 1 KB here.
 *
 * Measured 2026-12-12 (JopSim, ep4cgx150Serial): 20,000 rounds, 411 minor
 * collections, 52,608 B of drift -- exactly 128 B (one int[32]) per minor
 * collection, the array `data` holds at that instant -- all of it recovered.
 */
public class GcTenureDrift {

	static int[] data;
	static final int ROUNDS = 20000;
	static final int NOISE_BYTES = 1024;

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char)('0' + d)); lead = true; }
		}
	}

	static void line(String tag, int v) {
		JVMHelp.wr(tag);
		wrInt(v);
		JVMHelp.wr('\n');
	}

	public static void main(String[] args) {
		run(ROUNDS);
	}

	/** The measurement, over `rounds` rounds. GcTenureDriftRtl runs fewer, on
	 *  the RTL, where JopSim's 20,000 would take half an hour (status item 205). */
	static void run(int rounds) {
		JVMHelp.wr("GcTenureDrift\n");
		data = new int[32];          // the one live array, in place for both readings
		// FULL COLLECTIONS IN PAIRS. On JopSim free memory alternates by 644 B
		// between consecutive full collections with nothing allocated between
		// them (435,484 / 434,840 / 435,484), so the baseline is the 2nd and
		// the final reading the 4th: the same parity, like with like.
		GC.gc();
		line("first-gc f=", GC.freeMemory());
		GC.gc();
		int f0 = GC.freeMemory();
		line("full-gc f=", f0);
		int minor0 = GC.gcMinorCount, major0 = GC.gcMajorCount;

		int low = f0;
		for (int round = 0; round < rounds; ++round) {
			// GcStressTest's round: ten int[32], all garbage by the next one
			for (int i = 0; i < 10; ++i) {
				data = new int[32];
				data[0] = round;
				data[31] = i;
			}
			int f = GC.freeMemory();
			if (f < low) low = f;
		}
		line("loop low f=", low);
		line("drift B=", f0 - low);
		int minors = GC.gcMinorCount - minor0;
		line("minor=", minors);
		// What each minor collection promoted, on average: one int[32] (128 B of
		// data) if only the array live at that instant survives.
		if (minors > 0) line("promoted B/minor=", (f0 - low) / minors);
		line("major=", GC.gcMajorCount - major0);

		GC.gc();
		line("third-gc f=", GC.freeMemory());
		GC.gc();
		int f1 = GC.freeMemory();
		line("full-gc f=", f1);
		if (f1 >= f0 - NOISE_BYTES) {
			JVMHelp.wr("TENURE DRIFT RECOVERED\n");
		} else {
			line("LEAK ", f0 - f1);
		}
	}
}
