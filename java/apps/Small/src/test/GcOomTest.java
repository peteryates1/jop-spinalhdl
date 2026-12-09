// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package test;

import com.jopdesign.sys.*;

/**
 * Does the heap survive an OutOfMemoryError? (status item 202)
 *
 * GcObjSizeTest at a 1 MB heap fits its 2-word row, throws OutOfMemoryError
 * on the larger ones, and the next collection then found a handle whose data
 * ran past the end of the heap. This is that sequence and nothing else: for
 * each size, fill the heap with int[size] arrays held in a list until the
 * allocation throws, drop the list, collect, and ask the compactor how many
 * bad handles it dropped (it counts them in GC.gcBadHandleCnt and frees them
 * instead of sliding them off the end of the heap), and how many survivors
 * a minor collection could not promote because they were larger than the
 * nursery (GC.gcBadYoungCnt) -- left in the nursery, their data is overwritten
 * by the next allocations.
 *
 * After each case a fresh allocation of the same size must succeed and read
 * back what was written, so a heap left unusable fails too.
 *
 * Prints "GCOOM OK <n> sizes"; anything else is a failure.
 */
public class GcOomTest {

	static final int[] SIZES = { 2, 10, 40, 100, 200, 3000 };

	static class Node {
		int[] a;
		Node next;
	}

	static Node head;

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char)('0' + d)); lead = true; }
		}
	}

	/** Arrays fill() handed out before it ran out. */
	static int filled;

	/**
	 * Fill the heap with int[size] arrays on the list at `head` until an
	 * allocation throws. Its own method so that its locals -- the last node,
	 * which reaches the whole list -- are gone when the caller collects: JOP
	 * scans the stack conservatively, so a dead local in main's frame would
	 * keep the list alive and the next allocation would run out legitimately.
	 */
	static boolean fill(int size) {
		filled = 0;
		try {
			for (;;) {
				Node nd = new Node();
				nd.next = head;
				head = nd;
				int[] a = new int[size];
				a[0] = filled;
				a[size - 1] = size;
				nd.a = a;
				++filled;
			}
		} catch (OutOfMemoryError e) {
			return true;
		}
	}

	public static void main(String[] args) {
		JVMHelp.wr("GcOomTest start\n");
		int ok = 0;
		for (int s = 0; s < SIZES.length; ++s) {
			int size = SIZES[s];
			head = null;
			GC.gc();
			boolean oom = fill(size);
			int n = filled;
			// Every array that was handed out is intact. The walk CUTS each
			// link behind it: JOP scans the stack conservatively, and a stale
			// copy of some node in a dead stack slot would otherwise keep the
			// whole chain alive and fail the allocation below for the test's
			// reasons, not the collector's. Cut, a stale pointer holds one node.
			int bad = 0, seen = 0;
			Node p = head;
			head = null;
			while (p != null) {
				if (p.a != null) {                  // null: the node whose array threw
					++seen;
					if (p.a.length != size || p.a[size - 1] != size) ++bad;
				}
				Node q = p.next;
				p.next = null;
				p.a = null;
				p = q;
			}
			GC.gc();
			int[] again = new int[size];
			again[size - 1] = 7;
			boolean usable = again.length == size && again[size - 1] == 7 && again[0] == 0;
			wrInt(size); JVMHelp.wr(" words: "); wrInt(n); JVMHelp.wr(" arrays, oom ");
			JVMHelp.wr(oom ? "yes" : "no"); JVMHelp.wr(", corrupt "); wrInt(bad);
			JVMHelp.wr(", bad handles "); wrInt(GC.gcBadHandleCnt);
			JVMHelp.wr(", unpromotable "); wrInt(GC.gcBadYoungCnt);
			JVMHelp.wr(usable ? "" : ", heap unusable");
			JVMHelp.wr("\n");
			if (GC.gcBadHandleCnt != 0) {
				JVMHelp.wr("first bad handle "); wrInt(GC.gcBadHandle);
				JVMHelp.wr(" size "); wrInt(GC.gcBadHandleSize);
				JVMHelp.wr(" type "); wrInt(GC.gcBadHandleType);
				JVMHelp.wr(" alen "); wrInt(GC.gcBadHandleAlen);
				JVMHelp.wr(" ptr "); wrInt(GC.gcBadHandlePtr);
				JVMHelp.wr("\n");
			}
			if (oom && bad == 0 && seen == n && usable && GC.gcBadHandleCnt == 0
					&& GC.gcBadYoungCnt == 0) ++ok;
			else break;
		}
		if (ok == SIZES.length) {
			JVMHelp.wr("GCOOM OK "); wrInt(ok); JVMHelp.wr(" sizes\n");
		} else {
			JVMHelp.wr("GCOOM FAIL\n");
		}
		JVMHelp.wr("GcOomTest done\n");
	}
}
