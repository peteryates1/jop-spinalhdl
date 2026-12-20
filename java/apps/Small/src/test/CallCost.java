// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * What one method call and its return cost, and where the cycles go (status
 * item 179).
 *
 * Each kind of call runs N times in a loop, and a loop that does the same
 * without the call runs N times; the difference is the call. Both loops are
 * bracketed by a reset and a snapshot of the hardware stall counters
 * (IO_PERFCNT, Sys.perf.catOf), so the difference splits into
 *
 *   exec      cycles the memory controller did not stall the pipeline:
 *             microinstructions, a hardware sequencer's target
 *   idle/dir  simple reads (stmra...) -- the constant pool entry and the
 *             method structure words, the target of on-chip method tables
 *   bc fill   method-cache lookups and fills
 *   statics, handle, other   should be ~0 for a call
 *
 * Every number is per call, in tenths of a cycle. One warm-up pass first, so
 * the measured loops run with the method cache warm -- a hot call site.
 *
 * Needs a bitstream or simulation with JopMemoryConfig.hasPerfCounters (the
 * `perf` preset switch); without it every category reads 0 and only `cycles`
 * means anything. The same image runs in CallCostSim and on a board.
 */
public class CallCost implements CallCostIface {

	static final int N = 1000;
	static final int CATS = 11;   // Sys.perf.N

	static int sink;
	int field;

	// ---- the callees ----
	static void s0() { }
	static int s2(int a, int b) { return a + b; }
	void v0() { }
	private void p0() { }
	public void i0() { }

	// ---- counters ----
	static void reset() { Native.wr(-1, Const.IO_PERFCNT); }

	static int counter(int idx) {
		Native.wr(idx, Const.IO_PERFCNT);
		return Native.rd(Const.IO_PERFCNT);
	}

	/** All counters into `v`, cycles first -- read before anything prints. */
	static void snapshot(int[] v) {
		for (int i = 0; i < CATS; ++i) v[i] = counter(i);
	}

	// ---- output ----
	static void wrInt(int val) {
		if (val < 0) { JVMHelp.wr('-'); val = -val; }
		if (val >= 10) wrInt(val / 10);
		JVMHelp.wr((char) ('0' + val % 10));
	}

	/** A per-call figure from a total over N calls, as cycles with one decimal. */
	static void wrPerCall(int total) {
		int t = total * 10 / N;
		if (t < 0) { JVMHelp.wr('-'); t = -t; }
		wrInt(t / 10);
		JVMHelp.wr('.');
		wrInt(t % 10);
	}

	static void field(String name, int total) {
		JVMHelp.wr(' ');
		JVMHelp.wr(name);
		JVMHelp.wr('=');
		wrPerCall(total);
	}

	/** One result line: call snapshot minus overhead snapshot, per call. */
	static void report(String name, int[] call, int[] ovh) {
		int cycles = call[0] - ovh[0];
		int stall = call[1] - ovh[1];
		JVMHelp.wr("CC ");
		JVMHelp.wr(name);
		field("cycles", cycles);
		field("exec", cycles - stall);
		field("stall", stall);
		field("idle/dir", call[2] - ovh[2]);
		field("bcfill", call[3] - ovh[3]);
		field("statics", call[4] - ovh[4]);
		field("handle", call[6] - ovh[6]);
		int other = 0;
		for (int i = 5; i < CATS; ++i) if (i != 6) other += call[i] - ovh[i];
		field("other", other);
		JVMHelp.wr('\n');
	}

	// ---- the loops: each pair differs only in the call ----
	static void loopEmpty(int n) { for (int i = 0; i < n; i++) { } }
	static void loopS0(int n) { for (int i = 0; i < n; i++) s0(); }

	static void loopAdd(int n) {
		int a = sink, b = 3, r = 0;
		for (int i = 0; i < n; i++) r = a + b;
		sink = r;
	}
	static void loopS2(int n) {
		int a = sink, b = 3, r = 0;
		for (int i = 0; i < n; i++) r = s2(a, b);
		sink = r;
	}

	void loopV0(int n) { for (int i = 0; i < n; i++) v0(); }
	void loopP0(int n) { for (int i = 0; i < n; i++) p0(); }
	static void loopI0(CallCostIface o, int n) { for (int i = 0; i < n; i++) o.i0(); }

	public static void main(String[] args) {
		CallCost o = new CallCost();
		int[] ovh = new int[CATS];
		int[] call = new int[CATS];

		JVMHelp.wr("CallCost N=");
		wrInt(N);
		JVMHelp.wr('\n');

		// warm the method cache: every loop and callee once
		loopEmpty(2); loopS0(2); loopAdd(2); loopS2(2);
		o.loopV0(2); o.loopP0(2); loopI0(o, 2);

		reset(); loopEmpty(N); snapshot(ovh);
		int emptyCycles = ovh[0];
		reset(); loopS0(N); snapshot(call);
		report("invokestatic", call, ovh);

		reset(); o.loopV0(N); snapshot(call);
		report("invokevirtual", call, ovh);

		reset(); o.loopP0(N); snapshot(call);
		report("invokespecial", call, ovh);

		reset(); loopI0(o, N); snapshot(call);
		report("invokeinterface", call, ovh);

		reset(); loopAdd(N); snapshot(ovh);
		reset(); loopS2(N); snapshot(call);
		report("invokestatic(II)I", call, ovh);

		// the baseline itself, so a reader can see what the subtraction removed
		// (the loop's own iteration, and the counter reads, spread over N)
		JVMHelp.wr("CC empty-loop");
		field("cycles", emptyCycles);
		JVMHelp.wr('\n');

		JVMHelp.wr("CALLCOST DONE\n");
	}
}

interface CallCostIface {
	void i0();
}
