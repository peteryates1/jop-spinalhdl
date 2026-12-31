/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2001-2008, Martin Schoeberl (martin@jopdesign.com)

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU General Public License as published by
  the Free Software Foundation, either version 3 of the License, or
  (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

/*
 * Created on 24.05.2004
 *
 * To change the template for this generated file go to
 * Window&gt;Preferences&gt;Java&gt;Code Generation&gt;Code and Comments
 */
package com.jopdesign.sys;

/**
 * @author Martin martin@jopdesign.com
 *
 * Startup code: brings the JVM up, then runs every <clinit> before main().
 *
 * It used to carry a ~30-opcode JVM interpreter for <clinit> methods above a
 * size threshold, which could not run most bytecodes and printed "bytecode N
 * not implemented" at boot. Item 137 removed it: JOPizer now applies the same
 * size and locals limits to <clinit> as to any other method, so an oversized
 * one is a LINK ERROR naming the class rather than a board that bricks before
 * main(). The interpreter's stack, program counter and bytecode readers went
 * with it.
 */
public class Startup {
	
	// use static vars, don't waste stack space.
	//
	// msg(), version(), getSpeed() and getRamSize() were removed 2026-09-05:
	// none had a caller, and JOPizer runs no dead-code elimination, so every
	// one of them was LINKED into every image. Only boot() is reachable by
	// name (JOPizer.bootMethod = "boot()V"); everything else here must be
	// called from somewhere or it is cargo.
	/** Size of main memory in 32-bit words */
	static int mem_size;
	/** Size of scratchpad memory in 32-bit words */
	static int spm_size;

	/**
	 * How needs this field, and why?
	 */
	static boolean started;
	
	/**
	 * What cores 1 to n-1 run in the place of main, if anything: made by the first
	 * setRunnable, and null in a program that has none (status item 229).
	 */
	static Runnable[] cpuStart;
	
	/**
	 * called from jvm.asm as first method.
	 * Do all initialization here and call main method.
	 */
	static void boot() {
		// The boot frame: frame walks stop above it (JVMHelp.stackBottomFp,
		// status item 198). getSP() with nothing on the operand stack is this
		// frame's top word, four above its base.
		JVMHelp.stackBottomFp = Native.getSP() - 4;
		// No lock is held, whatever the count says: a reset clears registers and no
		// memory, and one that comes while this core has a lock leaves the count above 0.
		// The end of a lock then never let interrupts in again, in this program and in
		// every one after it, until the FPGA was loaded anew (status item 232).
		Native.wrIntMem(0, Const.RAM_LOCKCNT);
		// use local variable - statics are not CMP save!
		int val;

		// disable all interrupts locally
		Native.wr(0, Const.IO_INTMASK);

		// only CPU 0 does the initialization stuff
		if (Native.rdMem(Const.IO_CPU_ID) == 0) {
			started = false;

			// The design that this program was made for; not the one it is on (status item 249).
			JVMHelp.wr("\nJOP " + Const.MADE_FOR + "\n");
			spm_size = 0;

			// Memory size: use hardware-configured value if available,
			// otherwise fall back to legacy fixed heap.
			int appEnd = Native.rdMem(Const.IMAGE_LEN);
			int hwMemEnd = Native.rdMem(Const.IO_MEM_SIZE);
			if (hwMemEnd > appEnd) {
				mem_size = hwMemEnd;
			} else {
				mem_size = appEnd + 262144;  // 1MB heap (256K words)
			}

			JVMHelp.wr("GC init...\n");
			val = Native.rdMem(Const.IMAGE_SPECIAL);	// pointer to 'special' pointers
			GC.init(mem_size, val);
			JVMHelp.wr("GC done\n");

			started = true;
			JVMHelp.wr("CI\n");
			clazzinit();
			JVMHelp.wr("OK\n");
			JVMHelp.init();
		}

		// clear all pending interrupts (e.g. timer after reset)
		Native.wr(1, Const.IO_INTCLEARALL);
		// set global enable
		Native.wr(1, Const.IO_INT_ENA);
		// reset any performance counter
		Native.wr(-1, Const.IO_PERFCNT);

		// request CPU id
		val = Native.rdMem(Const.IO_CPU_ID);

		if (val == 0) {
			// only CPU 0 invokes main()
			JVMHelp.wr("M0\n");
			val = Native.rdMem(Const.IMAGE_SPECIAL);	// pointer to 'special' pointers
			val = Native.rdMem(val+Const.SPECIAL_MAIN);	// pointer to main method structure
			// main's argument is an empty array, as in Java, and not null (status item 224)
			Native.invoke(Native.toInt(new String[0]), val);
			exit();
		} else {
			// The microcode cpux_loop already waited for IO_SIGNAL,
			// so GC, clazzinit, and JVMHelp are initialized by core 0.
			// What core 0 has set for this core comes first; else it enters main() too.
			if (cpuStart != null && cpuStart[val-1] != null) {
				cpuStart[val-1].run();
			} else {
				val = Native.rdMem(Const.IMAGE_SPECIAL);
				val = Native.rdMem(val+Const.SPECIAL_MAIN);
				Native.invoke(Native.toInt(new String[0]), val);
			}
			for (;;) {
				;			// busy loop for other CPUs exit
			}
		}
	}
	

	
	/**
	 * Set what another core runs instead of main(). Core 0 calls it, before it lets
	 * the others start with IO_SIGNAL: a core that has started does not look again.
	 * @param r
	 * @param index the core's number less one
	 */
	public static void setRunnable(Runnable r, int index) {
		if (cpuStart == null) cpuStart = new Runnable[Native.rdMem(Const.IO_CPUCNT)-1];
		cpuStart[index] = r;
	}
	
	
	
	

	public static void exit() {
		
		for (;RtThreadImpl.mission;) {
			RtThreadImpl.sleepMs(1000);
		}
		JVMHelp.wr("\r\nJVM exit!\r\n");
		// Park this core WITHOUT holding a lock.
		//
		// This used to be `synchronized (stack) { for (;;) ; }`. On one core
		// that is harmless — the monitor was only ever a way to get interrupts
		// disabled, which monitorenter does as a side effect, and nothing was
		// ever going to release it. On SMP it is fatal: `synchronized` takes the
		// GLOBAL lock under CmpSync, and CmpSync halts every non-owner for as
		// long as it is held (CmpSync.scala:141-147), so ONE core reaching
		// exit() froze the entire cluster permanently. That was the 4-core
		// generational GC "hang" of current-status item 1 — the collector was
		// idle and the heap intact; a core had simply exited.
		//
		// Disable interrupts directly to keep the original intent. The other
		// park loops in this file (the non-zero-core wait in boot(), and the
		// ones at ~286 and ~416) already spin without a monitor.
		Native.wr(0, Const.IO_INT_ENA);
		for (;;) ;
	}
	
	public static int getSPMSize() {
		return spm_size*4;
	}
	static void clazzinit() {

		// The <clinit> table follows the special-pointer block (Const.SPECIAL_PTRS
		// words, status item 138; it was a literal 8, and before that a stale 6).
		int table = Native.rdMem(Const.IMAGE_SPECIAL)+Const.SPECIAL_PTRS;	// start of clinit table
		int cnt = Native.rdMem(table);		// number of methods
		++table;
		for (int i=0; i<cnt; ++i) {
			int addr = Native.rdMem(table+i);
			// THE METHOD STRUCT IS NOT DECODED HERE ANY MORE. This used to
			// unpack len/locals/args and the constant-pool address to decide
			// whether to interpret and to seed the interpreter; every one of
			// those values was then unused once the decision became "always
			// invoke". Native.invoke reads the struct itself.
			// ALWAYS INVOKE. A <clinit> is an ordinary method now -- status
			// item 137. It used to be interpreted above a size threshold, by a
			// ~30-opcode interpreter that printed "bytecode N not implemented"
			// and spun forever on anything else; and the threshold here (256)
			// disagreed with JOPizer's (512), so a <clinit> of 1024-2047 bytes
			// was handed to the interpreter while still perfectly invokable.
			//
			// JOPizer now applies the same size and locals limits to <clinit>
			// as to every other method, so an oversized one is a LINK ERROR
			// naming the class rather than a board that bricks before main().
			// Measured across four applications when this changed: 46 <clinit>
			// methods, largest 55 words against a limit of 512.
			Native.invoke(addr);
		}
	}



}
