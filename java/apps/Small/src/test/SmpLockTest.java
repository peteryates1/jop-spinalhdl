// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * Mutual exclusion across cores (status item 189).
 *
 * Every core increments one shared counter ROUNDS times inside
 * `synchronized (lock)`, with a deliberate delay between reading the counter
 * and writing it back. Without mutual exclusion two cores read the same value
 * and one increment is lost; with it the total is exactly cores * ROUNDS.
 * JopSim ignored a refused monitorenter until item 189 and lost updates here.
 *
 * Build:  make -C java/apps/Small APP_NAME=SmpLockTest APP_PKG=test
 * Run:    JopSim with -Dcpucnt=2 (or more), or a multi-core build.
 */
public class SmpLockTest {

	static final int ROUNDS = 200;

	static final Object lock = new Object();
	static int counter;
	static int classCounter;
	static int sink;
	static int[] done;

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char) ('0' + d)); lead = true; }
		}
	}

	/**
	 * A static synchronized method locks its class, and must release THAT however it
	 * ends (status item 224). Every fourth call ends in an exception: were its lock
	 * not released, the other cores would wait for it for ever.
	 */
	static synchronized void count(int id, int i) {
		int v = classCounter;
		for (int j = 0; j < 8 + id; j++) sink += j;
		classCounter = v + 1;
		if ((i & 3) == 3) throw new IllegalStateException();
	}

	/** Each core's own, though all ask the same object for it (status item 224). */
	static final ThreadLocal<int[]> own = new ThreadLocal<int[]>() {
		protected int[] initialValue() {
			return new int[1];
		}
	};

	static void work(int id) {
		for (int i = 0; i < ROUNDS; i++) {
			++own.get()[0];
			synchronized (lock) {
				int v = counter;
				for (int j = 0; j < 8 + id; j++) sink += j;   // widen the window
				counter = v + 1;
			}
		}
		for (int i = 0; i < ROUNDS; i++) {
			try {
				count(id, i);
			} catch (IllegalStateException e) {
				sink++;
			}
		}
		done[id] = own.get()[0];
	}

	public static void main(String[] args) {
		int id = Native.rdMem(Const.IO_CPU_ID);
		int cnt = Native.rdMem(Const.IO_CPUCNT);
		if (id == 0) {
			JVMHelp.wr("SmpLockTest: cores "); wrInt(cnt); JVMHelp.wr("\n");
			done = new int[cnt];
			Native.wr(1, Const.IO_SIGNAL);     // release the other cores
			work(0);
			for (int c = 1; c < cnt; c++) {
				while (done[c] == 0) { }
			}
			int want = cnt * ROUNDS;
			JVMHelp.wr("count "); wrInt(counter);
			JVMHelp.wr(" want "); wrInt(want); JVMHelp.wr("\n");
			JVMHelp.wr("static "); wrInt(classCounter);
			JVMHelp.wr(" want "); wrInt(want); JVMHelp.wr("\n");
			boolean apart = true;
			for (int c = 0; c < cnt; c++) if (done[c] != ROUNDS) apart = false;
			JVMHelp.wr(apart ? "thread locals apart\n" : "THREAD LOCALS SHARED\n");
			JVMHelp.wr(cnt > 1 && counter == want && classCounter == want && apart ? "SMPLOCK OK\n" : "SMPLOCK FAIL\n");
			// "JVM exit!" ends a JopSim run at once instead of at its budget.
			System.exit(0);
		} else {
			while (done == null) { }
			work(id);
			for (;;) { }
		}
	}
}
