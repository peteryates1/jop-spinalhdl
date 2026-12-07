// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * DOES A MAJOR COLLECTION WAIT FOR THE WORLD TO STOP? -- status item 181.
 *
 * `IO_GC_HALT` is a request. A core that owns a lock is exempt from it, so it
 * can reach its monitorexit, and only `IO_GC_HALTED` says every core has
 * stopped. `minorGc` spins on it (item 158); the major collector (`gcLocked`,
 * reached from `GC.gc()` -- JOP's `System` has no `gc()`) and the incremental
 * one did not, and went straight on to mark, move objects and rewrite handles.
 *
 * Every core but 0 increments a heap field, `box.v`, inside
 * `synchronized (lock)` -- so it is a lock owner nearly all the time -- and
 * counts the same increments in a local. Core 0 runs MAJORS `GC.gc()`.
 * If a collection moves `box` while a core is still incrementing, the
 * increments after the copy land in the old copy and are lost: at the end
 * `box.v` is short of the locals' total.
 *
 * Run by `JopSmpMajorStopSim`, whose probe also checks the protocol in the RTL:
 * between the halt request and its acknowledgement the collector writes
 * nothing to memory.
 */
public class SmpMajorStop implements Runnable {

	static final class Box { int v; }

	/** Increments per lock hold: long enough that a core is nearly always an owner. */
	static final int PER_HOLD = 2000;
	/** Major collections core 0 runs while the others increment. */
	static final int MAJORS = 6;

	static int cpuCnt;
	static volatile int stop;
	static Box box;
	static Object lock;
	/** Per core, allocated by core 0 before the release. */
	static int[] started, counted, done;

	static void worker(int me) {
		started[me] = 1;
		int n = 0;
		while (stop == 0) {
			synchronized (lock) {
				Box b = box;
				for (int i = 0; i < PER_HOLD; i++) b.v++;
				n += PER_HOLD;
			}
			counted[me] = n;
		}
		done[me] = 1;
		for (;;) { }
	}

	static int count(int[] a) {
		int n = 0;
		for (int c = 1; c < cpuCnt; c++) if (a[c] != 0) n++;
		return n;
	}

	static void core0() {
		cpuCnt = Native.rdMem(Const.IO_CPUCNT);
		started = new int[cpuCnt];
		counted = new int[cpuCnt];
		done = new int[cpuCnt];
		box = new Box();
		lock = new Object();
		Native.wr(1, Const.IO_SIGNAL);
		int others = cpuCnt - 1;
		for (int i = 0; i < 1000000 && count(started) < others; i++) { }
		if (count(started) < others) {
			JVMHelp.wr("SMPMAJORSTOP STALLED (not every core started)\r\n");
			return;
		}
		int g0 = GC.gcMajorCount;
		for (int g = 0; g < MAJORS; g++) {
			// Let the workers get well inside a hold before each collection.
			for (int i = 0; i < 2000; i++) { }
			GC.gc();
		}
		int majors = GC.gcMajorCount - g0;
		stop = 1;
		// A worker finishes within one hold (PER_HOLD increments). Bounded
		// SHORT, so a wedged worker is reported as STALLED, not as a sim that
		// ran out of cycles with no verdict.
		for (int i = 0; i < 20000 && count(done) < others; i++) { }
		report(majors);
	}

	static void report(int majors) {
		int want = 0;
		for (int c = 1; c < cpuCnt; c++) want += counted[c];
		int got = box.v;
		JVMHelp.wr("SmpMajorStop: cores ");
		wrInt(cpuCnt);
		JVMHelp.wr(" majors ");
		wrInt(majors);
		JVMHelp.wr(" increments ");
		wrInt(want);
		JVMHelp.wr(" box ");
		wrInt(got);
		JVMHelp.wr(" haltWaitMax ");
		wrInt(GC.haltWaitMax);
		JVMHelp.wr("\r\n");
		if (count(done) < cpuCnt - 1) JVMHelp.wr("SMPMAJORSTOP STALLED (not every core finished)\r\n");
		else if (got != want) JVMHelp.wr("SMPMAJORSTOP FAIL (increments lost across a major collection)\r\n");
		else if (majors < MAJORS || want == 0) JVMHelp.wr("SMPMAJORSTOP INCONCLUSIVE\r\n");
		else JVMHelp.wr("SMPMAJORSTOP OK\r\n");
	}

	static void wrInt(int v) { JVMHelp.wr(Integer.toString(v)); }

	public void run() {
		int id = Native.rdMem(Const.IO_CPU_ID);
		if (id == 0) core0();
		else worker(id);
	}

	public static void main(String[] args) {
		new SmpMajorStop().run();
	}
}
