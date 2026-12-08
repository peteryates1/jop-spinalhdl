// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * A FULL LOCK TABLE IS AN IllegalMonitorStateException -- status item 192.
 *
 * Ihlu has a fixed number of lock slots (32 by default), one per object locked
 * at a time across the cluster. When `monitorenter` asks for one more, the
 * microcode reads Ihlu's status, raises EXC_MON, and JVMHelp throws the
 * preallocated IllegalMonitorStateException. Nothing tested that path, and it
 * did not work: Ihlu cleared the table-full status in the cycle it set it, so
 * the lock was silently not taken and the program ran on as if it held it.
 *
 * Core 0 nests `synchronized` on distinct objects until a monitorenter fails,
 * and requires that to happen exactly at the slot count. Then it does it
 * again: the unwinding must have released every slot (each enclosing block's
 * monitorexit), and the failed monitorenter must not have left the lock count
 * or the interrupt hold behind.
 *
 * Run: sbt "Test/runMain jop.system.JopIhluAppSim Small LockTableFull \"LOCKFULL OK\" 2"
 */
public class LockTableFull {

	static final int SLOTS = 32;           // IhluConfig.lockSlots
	static Object[] objs;
	static int deepest;                    // the depth of the last lock taken

	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		boolean lead = false;
		for (int div = 1000000000; div > 0; div /= 10) {
			int d = (val / div) % 10;
			if (d != 0 || lead || div == 1) { JVMHelp.wr((char) ('0' + d)); lead = true; }
		}
	}

	static void nest(int d) {
		synchronized (objs[d]) {
			deepest = d;
			if (d + 1 < objs.length) nest(d + 1);
		}
	}

	/** Nest until a monitorenter fails; the number of locks taken, or -1 if none failed. */
	static int fill() {
		deepest = -1;
		try {
			nest(0);
		} catch (IllegalMonitorStateException e) {
			return deepest + 1;
		}
		return -1;
	}

	public static void main(String[] args) {
		if (Native.rdMem(Const.IO_CPU_ID) != 0) for (;;) { }
		JVMHelp.wr("LockTableFull start\n");
		objs = new Object[SLOTS + 8];
		for (int i = 0; i < objs.length; ++i) objs[i] = new Object();

		int first = fill();
		int second = fill();
		// The failed monitorenter had already counted the lock. The count
		// must be back to 0 out here, or the interrupt hold it gates is never
		// released (monitorexit clears the hold only when the count reaches 0).
		int lockcnt = Native.rdIntMem(Const.RAM_LOCKCNT);

		JVMHelp.wr("locks taken: "); wrInt(first);
		JVMHelp.wr(", then "); wrInt(second);
		JVMHelp.wr(", lock count after "); wrInt(lockcnt); JVMHelp.wr("\n");
		if (first == SLOTS && second == SLOTS && lockcnt == 0) JVMHelp.wr("LOCKFULL OK\n");
		else JVMHelp.wr("LOCKFULL FAIL\n");
		for (;;) { }
	}
}
