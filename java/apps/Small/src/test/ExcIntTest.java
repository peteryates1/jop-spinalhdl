// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.*;

/**
 * Does a caught exception leave the global interrupt enable as it found it?
 * (status item 186.)
 *
 * The hardware clears `intEna` when it acknowledges an exception
 * (Sys.scala, `when(io.ackIrq || io.ackExc) { intEna := False }`), and nothing
 * in JVMHelp.except()/handleException() writes IO_INT_ENA back. Item 186 read
 * that as "a caught null-pointer or bounds exception leaves interrupts off for
 * the rest of the program, a caught divide-by-zero does not".
 *
 * Every throw -- hardware-raised or not -- goes through `athrow`, which is
 * JVM.f_athrow(), and f_athrow brackets its unwind with Native.lock(0) /
 * Native.unlock(0). Those ARE the monitorenter/monitorexit microcode, and
 * monitorexit writes IO_INT_ENA = 1 when the lock count returns to 0. So the
 * catch re-enables interrupts, unless the exception was raised inside a
 * monitor, where the enclosing monitorexit does it later.
 *
 * Each case raises the exception, catches it, then raises a SOFTWARE interrupt
 * (IO_SWINT) and requires the handler to run within a bounded spin. A software
 * interrupt is used, not the timer, so the arrival is immediate when enabled and
 * the test does not depend on timer rates.
 *
 * Nothing here allocates after setup: allocation takes GC.mutex, and its
 * monitorexit would re-enable interrupts by itself and mask the effect under
 * test.
 *
 * The cases that start with interrupts DISABLED (Native.wr(0, IO_INT_ENA), no
 * monitor) are reported as INFO, not judged: there the catch turns interrupts
 * ON, for the same reason any synchronized block or allocation inside such a
 * region does (Scheduler.java's "DON'T call a method with synchronized").
 *
 * Output: one line per case, then EXCINT PASS or EXCINT FAIL.
 */
public class ExcIntTest {

	static final int INT_NR = 2;
	static final int SPIN = 5000;

	static volatile int runs;

	static class Handler implements Runnable {
		public void run() {
			runs++;
		}
	}

	static class Holder {
		int val;
	}

	static Holder nullRef;   // never assigned: getfield on it is a hardware NPE
	static int[] arr;
	static int badIdx = 5;
	static int zero = 0;
	static int sink;
	static Object lockObj;

	static boolean allOk = true;

	/** Raise the interrupt in software; did the handler run within SPIN? */
	static boolean fire() {
		int before = runs;
		Native.wr(INT_NR, Const.IO_SWINT);
		for (int i = 0; i < SPIN; ++i) {
			if (runs != before) return true;
		}
		return false;
	}

	/** 0 = hardware NPE, 1 = hardware array bounds, 2 = software divide by zero */
	static int raise(int kind) {
		int caught = 0;
		try {
			if (kind == 0) {
				sink = nullRef.val;
			} else if (kind == 1) {
				sink = arr[badIdx];
			} else {
				sink = 7 / zero;
			}
		} catch (NullPointerException e) {
			caught = 1;
		} catch (ArrayIndexOutOfBoundsException e) {
			caught = 2;
		} catch (ArithmeticException e) {
			caught = 3;
		}
		return caught;
	}

	static String name(int kind) {
		if (kind == 0) return "NPE ";
		if (kind == 1) return "AIOOBE ";
		return "DIV0 ";
	}

	static void judge(String what, boolean ok) {
		JVMHelp.wr(what);
		JVMHelp.wr(ok ? " ok\n" : " FAIL\n");
		if (!ok) allOk = false;
	}

	/** Interrupts on; catch; an interrupt must still be delivered. */
	static void enabledCase(int kind) {
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INT_ENA);
		int caught = raise(kind);
		boolean ran = fire();
		JVMHelp.wr("on  ");
		JVMHelp.wr(name(kind));
		JVMHelp.wr(caught == kind + 1 ? "caught " : "NOT-CAUGHT ");
		JVMHelp.wr(ran ? "int=delivered" : "int=LOST");
		judge("", caught == kind + 1 && ran);
	}

	/**
	 * Interrupts off BY HAND, then something that takes and releases the
	 * global lock -- a caught exception (f_athrow), a synchronized block, an
	 * allocation (GC.mutex) -- then a software interrupt. It must stay HELD:
	 * the program said off. Until status item 196, monitorexit wrote
	 * IO_INT_ENA = 1 at lock count 0 and every one of these turned interrupts
	 * back on. Turning them on again must then deliver it, so nothing is lost.
	 */
	static void offCase(String what, int kind) {
		Native.wr(0, Const.IO_INT_ENA);
		Native.wr(1, Const.IO_INTCLEARALL);
		boolean caughtOk = true;
		if (kind < 3) {
			caughtOk = raise(kind) == kind + 1;
		} else if (kind == 3) {
			synchronized (lockObj) { sink++; }
		} else {
			Object o = new int[4];
			sink += ((int[]) o).length;
		}
		int before = runs;
		boolean ranWhileOff = fire();
		Native.wr(1, Const.IO_INT_ENA);
		for (int i = 0; i < SPIN && runs == before; ++i) ;
		boolean ranOnEnable = runs != before;
		JVMHelp.wr("off ");
		JVMHelp.wr(what);
		JVMHelp.wr(caughtOk ? "" : "NOT-CAUGHT ");
		JVMHelp.wr(ranWhileOff ? "int=DELIVERED-WHILE-OFF " : "int=held ");
		JVMHelp.wr(ranOnEnable ? "on-enable=delivered" : "on-enable=LOST");
		judge("", caughtOk && !ranWhileOff && ranOnEnable);
		Native.wr(1, Const.IO_INTCLEARALL);
	}

	/** Inside a monitor: held while in it, delivered when it is left. */
	static void monitorCase(int kind) {
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INT_ENA);
		int before = runs;
		boolean ranInside;
		int caught;
		synchronized (lockObj) {
			caught = raise(kind);
			ranInside = fire();
		}
		for (int i = 0; i < SPIN && runs == before; ++i) ;
		boolean ranAfter = runs != before;
		JVMHelp.wr("mon ");
		JVMHelp.wr(name(kind));
		JVMHelp.wr(caught == kind + 1 ? "caught " : "NOT-CAUGHT ");
		JVMHelp.wr(ranInside ? "inside=delivered " : "inside=held ");
		JVMHelp.wr(ranAfter ? "after=delivered" : "after=LOST");
		judge("", caught == kind + 1 && !ranInside && ranAfter);
	}

	public static void main(String[] args) {

		JVMHelp.wr("ExcIntTest start\n");

		int core = Native.rdMem(Const.IO_CPU_ID);
		arr = new int[2];
		lockObj = new Object();
		JVMHelp.addInterruptHandler(core, INT_NR, new Handler());

		Native.wr(1 << INT_NR, Const.IO_INTMASK);
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INT_ENA);

		// Baseline: without one, a later failure is ambiguous.
		judge("baseline int", fire());

		for (int k = 0; k < 3; ++k) enabledCase(k);
		for (int k = 0; k < 3; ++k) monitorCase(k);
		for (int k = 0; k < 3; ++k) offCase(name(k), k);
		offCase("synchronized ", 3);
		offCase("allocation ", 4);

		// Two in a row, then the interrupt: the second catch must not undo it.
		Native.wr(1, Const.IO_INTCLEARALL);
		Native.wr(1, Const.IO_INT_ENA);
		raise(0);
		raise(1);
		judge("on  NPE+AIOOBE int", fire());

		JVMHelp.wr(allOk ? "EXCINT PASS\n" : "EXCINT FAIL\n");
		JVMHelp.wr("ExcIntTest done\n");
	}
}
