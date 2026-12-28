// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.Native;

import joprt.RtThread;

/**
 * A real-time mission with two threads on every core (status item 229). Each thread
 * keeps a list that only its own stack knows of, and waits for its next period while
 * main collects, or another thread does: so the collector has to find it in the saved stack of a thread that is
 * switched out, on this core and on the others. Then it looks whether it is whole.
 */
public class SmpMission {

	static final int COLLECTIONS = 6, SWITCHES = 50;
	/** Main has collected as often as it wanted. */
	static volatile boolean enough;
	/** Main waits, and a thread of its core is to collect. */
	static volatile boolean yours;

	static final class Node {
		final int value;
		final Node next;

		Node(int value, Node next) {
			this.value = value;
			this.next = next;
		}
	}

	static final class Worker extends RtThread {
		final int id, core, nodes;
		volatile int rounds;
		volatile boolean over;
		volatile int wrong;
		volatile int elsewhere;

		Worker(int id, int core, int priority, int period, int nodes) {
			super(priority, period);
			this.id = id;
			this.core = core;
			this.nodes = nodes;
			setProcessor(core);
		}

		public void run() {
			if (id == 1) {
				while (!yours) waitForNextPeriod();
				young();
				yours = false;
			}
			for (int r = 0; !enough; ++r) {
				int first = id * 1000000 + r * 100;
				Node list = list(first, nodes);
				waitForNextPeriod();
				waitForNextPeriod();
				if (!whole(list, first, nodes)) ++wrong;
				if (Native.rdMem(Const.IO_CPU_ID) != core) ++elsewhere;
				rounds = r + 1;
			}
			over = true;
			for (;;) waitForNextPeriod();
		}
	}

	/** Allocates until the young area is full and collected. */
	static boolean young() {
		int before = GC.gcMinorCount, t0 = Native.rd(Const.IO_US_CNT);
		while (GC.gcMinorCount == before && Native.rd(Const.IO_US_CNT) - t0 < 200000) kept += new int[256].length;
		for (int i = 0; i < 100; ++i) kept += new int[8].length;
		return GC.gcMinorCount != before;
	}

	static int kept;

	static Node list(int first, int n) {
		Node list = null;
		for (int i = 0; i < n; ++i) list = new Node(first + i, list);
		return list;
	}

	static boolean whole(Node list, int first, int n) {
		int i = n;
		for (Node m = list; m != null; m = m.next) if (m.value != first + --i) return false;
		return i == 0;
	}

	public static void main(String[] args) {
		int cores = Native.rdMem(Const.IO_CPUCNT);
		System.out.println("SmpMission on " + cores + " cores");
		Worker[] all = new Worker[2 * cores];
		for (int c = 0; c < cores; ++c) {
			all[2 * c] = new Worker(2 * c, c, 10, 500, 4);
			all[2 * c + 1] = new Worker(2 * c + 1, c, 9, 6000, 20);
		}
		// Before there is a mission no core has a list of threads.
		GC.gc();
		// So little is left that the start itself has to collect, with its lists half made.
		boolean cards = Native.rdMem(Const.IO_CARD_COUNT) != 0;
		int before = GC.gcMinorCount;
		if (cards) {
			// In large pieces first: with small ones alone the handles run out before.
			while (GC.nurseryAllocPtr - GC.nurseryBase > 2000) kept += new int[1000].length;
			while (GC.nurseryAllocPtr - GC.nurseryBase > 150) kept += new int[8].length;
		}
		boolean filled = GC.gcMinorCount == before;
		RtThread.startMission();
		boolean during = GC.gcMinorCount != before;
		System.out.println("started" + (filled && during ? ", and collected on the way" : ""));

		// Garbage in between, so that what was freed wrongly is written over; and young
		// collections, where the design has them: they have roots of their own to find.
		int wrong = 0;
		if (cards) {
			// Main's own saved stack was made by the start and is itself young, so no card
			// tells of what it holds: a collection by another thread has to look there.
			Node mine = list(-500, 20);
			yours = true;
			while (yours) RtThread.sleepMs(1);
			if (!whole(mine, -500, 20)) {
				System.out.println("main's own list is lost");
				++wrong;
			}
		}
		int young = 0;
		for (int n = 0; n < COLLECTIONS; ++n) {
			// Not all at one point of the threads' periods.
			RtThread.sleepMs(3);
			GC.gc();
			for (int i = 0; i < 100; ++i) kept += new int[8].length;
			if (cards) {
				// By then the threads have lists that are young.
				RtThread.sleepMs(13);
				if (young()) ++young;
			}
		}
		// Many quick ones: now and then another core is in the middle of a switch.
		for (int n = 0; n < SWITCHES; ++n) {
			GC.gc();
			for (int i = 0; i < 40; ++i) kept += new int[4].length;
		}
		enough = true;
		int t0 = Native.rd(Const.IO_US_CNT);
		boolean over = false;
		while (!over && Native.rd(Const.IO_US_CNT) - t0 < 200000) {
			over = true;
			for (int i = 0; i < all.length; ++i) if (!all[i].over) over = false;
		}
		for (int i = 0; i < all.length; ++i) {
			System.out.println("thread " + i + " core " + all[i].core + (all[i].rounds >= 3 ? " worked" : " stood still") + (all[i].over ? " to the end" : " and never ended") + ", wrong " + all[i].wrong + " elsewhere " + all[i].elsewhere);
			wrong += all[i].wrong + all[i].elsewhere + (all[i].over && all[i].rounds >= 3 ? 0 : 1);
		}
		System.out.println("collections " + (kept > 0 ? COLLECTIONS : 0) + ", young " + young);

		// The other cores run by now: a second mission could never start them.
		String second = "went on";
		if (cores > 1) {
			try {
				RtThread.startMission();
			} catch (IllegalStateException e) {
				second = "refused";
			}
			System.out.println("a second mission: " + second);
			if (!second.equals("refused")) ++wrong;
		}
		System.out.println(wrong == 0 && (young == COLLECTIONS && filled && during || !cards) ? "SMPMISSION OK" : "SMPMISSION FAIL");
	}
}
