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

package com.jopdesign.tools;

import com.jopdesign.sys.Const;

public class IOSimMin {
	protected JopSim js;

	protected static final int SIM_CACHE_FLUSH = -51;
	protected static final int SIM_CACHE_COST = -52;
	protected static final int SIM_CACHE_DUMP = -53;

	// find JVM exit
	protected static String exitStr = "JVM exit!";
	protected char[] exitBuf = new char[exitStr.length()];

	protected int cpuId;
	protected static int cpuCnt = 1;
	protected static boolean startCMP = false;
	static boolean globalLock = false;

	int moncnt = 0;

	protected int interrupt;
	protected int mask;
	protected boolean intEna;
	protected boolean timeShot;
	protected int nextTimerInt;
	protected int intNr;

	// ------------------------------------------------------------------
	// CARD TABLE, ZERO-FILL AND GC HALT -- the generational collector's
	// hardware (status item 189). Modelled from the RTL, not from GC.java:
	//   jop.memory.CardTable          mark rule, table words, clear
	//   JopCluster (cardTable block)  the barrier: EVERY bus write marks, if
	//                                 its word address is in [lo, hi)
	//   JopCore (card read mux)       SHIFT, COUNT = 32-card WORDS, DATA
	//   JopMemoryConfig.cardShift     geometry from memory size and budget
	//   BmbMemoryController (ZERO_*)  START latches, END launches [start, end)
	//   Sys IO_GC_HALTED / IO_GC_MUTATOR
	// Without any of it IO_CARD_SHIFT read 0 and GC.init chose the classic
	// collector, so JopSim ran a GC no board runs.
	//
	// What is NOT modelled: timing (the clear sweep and zero-fill complete at
	// once; the RTL stalls the next access instead), and more than one core
	// (IO_GC_HALTED answers 1, the single-core tie-off; the root port is not
	// answered, and GC.java reads it only for OTHER cores).
	//
	// -Dcardbudget=<bytes> sets the table's budget as JopMemoryConfig's
	// cardTableBudgetBytes does (default 16384, the ep4cgx150 presets'); 0
	// builds no card table, which is the classic collector.

	static final int CARD_MIN_SHIFT = 2;	// JopMemoryConfig.cardMinShift
	static final int cardBudget = Integer.getInteger("cardbudget", 16 * 1024);
	static final int cardShift = cardShiftFor(JopSim.MAX_MEM, cardBudget);
	static final int cardWords32 = cardBudget == 0 ? 0 : (JopSim.MAX_MEM >>> cardShift) / 32;
	// One table for the cluster, as in the RTL: every core's writes mark it.
	static final int[] cardTable = new int[cardWords32];
	static int cardLo, cardHi, cardRdIdx;
	int zeroStart;

	static int cardShiftFor(int memWords, int budgetBytes) {
		if (budgetBytes == 0) return 0;
		long bits = (long) budgetBytes * 8;
		int sh = CARD_MIN_SHIFT;
		while ((memWords >>> sh) > bits) sh++;
		return sh;
	}

	/** The barrier: called for every write to main memory, before it lands. */
	static void markCard(int wordAddr) {
		if (cardWords32 == 0) return;
		if (wordAddr >= cardLo && wordAddr < cardHi) {
			int card = wordAddr >>> cardShift;
			cardTable[(card >>> 5) % cardWords32] |= 1 << (card & 31);
		}
	}

	public void setJopSimRef(JopSim jsRef) {
		js = jsRef;
	}

	public void setCpuId(int id) {
		cpuId = id;
		if (id + 1 > cpuCnt) {
			cpuCnt = id + 1;
		}
	}

	public int read(int addr) {

		int val;
		int i;

		try {
			switch (addr) {
			case Const.IO_STATUS:
				val = Const.MSK_UA_TDRE;
				if (System.in.available() != 0) {
					val |= Const.MSK_UA_RDRF;
				}
				break;
			case Const.IO_USB_STATUS:
				val = Const.MSK_UA_TDRE;
				break;
			case Const.IO_STATUS2:
				i = 0;
				val = i;
				break;
			case Const.IO_UART:
				if (System.in.available() != 0) {
					val = System.in.read();
				} else {
					val = '_';
				}
				break;
			case Const.IO_UART2:
				i = 0;
				val = i;
				break;
			case Const.IO_CNT:
				val = (int)js.clkCnt;
				break;
			case Const.IO_US_CNT:
				val = usCnt();
				break;
			case Const.IO_INTNR:
				val = intNr;
				break;
			case Const.IO_EXCPT:
				val = js.exceptReason;
				break;
			case Const.IO_CPU_ID:
				val = cpuId;
				break;
			case Const.IO_CPUCNT:
				val = cpuCnt;
				break;
			// The end of usable memory in words, as Sys answers it on a board.
			// Unanswered, it read 0, Startup put the heap 1 MB past the image,
			// and every image overran MAX_MEM in GC.init (item 154).
			case Const.IO_MEM_SIZE:
				val = JopSim.MAX_MEM;
				break;
			case Const.IO_CARD_SHIFT:
				val = cardShift;
				break;
			case Const.IO_CARD_COUNT:		// 32-card words, not cards
				val = cardWords32;
				break;
			case Const.IO_CARD_DATA:
				val = cardWords32 == 0 ? 0 : cardTable[cardRdIdx % cardWords32];
				break;
			// One core: nothing else can run, so the stop has taken effect at
			// once -- the lock manager's single-core tie-off. Read as 0 (the
			// default) the collector spun here forever.
			case Const.IO_GC_HALTED:
				val = 1;
				break;
			// Cycles a mutator ran while a GC halt was in force; with one core
			// there is no other mutator.
			case Const.IO_GC_MUTATOR:
				val = 0;
				break;
			case SIM_CACHE_COST:
				val = js.cacheCost;
				break;
			case SIM_CACHE_DUMP:
				js.objectCacheSim.dumpStats();
				val = js.objectCacheSim.getStats().accessCount;
				break;
			default:
				val = 0;
				System.out.println("Default read " + addr);
			}
		} catch (Exception e) {
			System.out.println(e);
			val = 0;
		}

		return val;
	}

	public void write(int addr, int val) {

		switch (addr) {
		case Const.IO_UART:
			if (JopSim.log)
				System.out.print("\t->");
			System.out.print((char) val);
			if (JopSim.log)
				System.out.println("<-");
			// check the output for JVM exit!
			for (int i = 0; i < exitStr.length() - 1; ++i) {
				exitBuf[i] = exitBuf[i + 1];
			}
			exitBuf[exitBuf.length - 1] = (char) val;
			if (new String(exitBuf).equals(exitStr)) {
				JopSim.exit();
			}
			break;
		case Const.IO_USB_DATA:
			break;
		case Const.IO_UART2:
			break;
		case Const.IO_STATUS2:
			break;
		case Const.IO_INT_ENA:
			intEna = (val == 0) ? false : true;
			break;
		case Const.IO_TIMER:
			nextTimerInt = val;
			timeShot = false;
			break;
		case Const.IO_SWINT:
			interrupt |= 1 << val;
			break;
		case Const.IO_WD:
			break;
		case Const.IO_EXCPT:
			js.intExcept = true;
			js.exceptReason = val;
			break;
		case Const.IO_LOCK:
			break;
		case Const.IO_SIGNAL:
			startCMP = (val != 0);
			break;
		case Const.IO_INTMASK:
			mask = val;
			break;
		case Const.IO_INTCLEARALL:
			interrupt = 0;
			break;
		case Const.IO_PERFCNT:
			js.resetStat();
			break;
		case SIM_CACHE_COST:
			js.cacheCost = val;
			break;
		case SIM_CACHE_FLUSH:
			js.cache.flushCache();
			js.objectCacheSim.flushCache();
			break;
		case Const.IO_DEADLINE:
			js.localCnt += (val-((int) js.clkCnt));
			break;
		case Const.IO_CARD_TENURE_LO:
			cardLo = val;
			break;
		case Const.IO_CARD_TENURE_HI:
			cardHi = val;
			break;
		case Const.IO_CARD_IDX:
			cardRdIdx = val;
			break;
		case Const.IO_CARD_CLEAR:		// -1 clears every word, else one word
			if (cardWords32 != 0) {
				if (val == -1) {
					java.util.Arrays.fill(cardTable, 0);
				} else {
					cardTable[val % cardWords32] = 0;
				}
			}
			break;
		// The SDR backend's block fill, as on the default preset: it does not
		// cross the bus, so it marks no cards (BmbMemoryController's per-word
		// ZERO_RUN on presets without a backend fill would). An empty or
		// inverted range zeroes nothing, as the RTL's `newEnd <= zeroCur`.
		case Const.IO_ZERO_START:
			zeroStart = val;
			break;
		case Const.IO_ZERO_END:
			for (int a = zeroStart; a < val; ++a) {
				JopSim.mem[a % JopSim.MAX_MEM] = 0;
			}
			break;
		case Const.IO_GC_HALT:			// one core: nothing to stop
			break;
		// The cross-core root port's selector. GC.java reads IO_ROOT_DATA only
		// for OTHER cores, so with one core only its reset-to-0 arrives here.
		case Const.IO_ROOT_SEL:
			break;
		default:
			System.out.println("Default write " + addr + " " + val);
		}
	}

	boolean monEnter() {
		intEna = false;
		if (moncnt == 0) {
			if (globalLock) {
				return false;
			} else {
				++moncnt;
				globalLock = true;
				return true;
			}
		} else {
			++moncnt;
			return true;
		}
	}

	void monExit() {
		--moncnt;
		if (moncnt == 0) {
			intEna = true;
			globalLock = false;
		}
	}

	boolean intPending() {
		int i;
		if ((nextTimerInt - usCnt() < 0) && !timeShot) {
			timeShot = true;
			interrupt |= 1;
		}
		int val = interrupt & mask;
		if (val != 0 && intEna) {
			for (i = 0; val != 0; ++i) {
				if ((val & 1) != 0) {
					break;
				}
				val >>>= 1;
			}
			intNr = i;
			interrupt &= ~(1 << i);
			intEna = false;
			return true;
		}
		return false;
	}

	// Microseconds since the simulation started, as Sys counts them from reset.
	// This was ((int) System.currentTimeMillis()) * 1000, the wall clock cut to
	// 32 bits: negative for 36 minutes in every 72, and for all of them
	// HelloWorld (n = 0; if (n <= c)) printed nothing (item 154).
	protected static final long startNanos = System.nanoTime();

	public int usCnt() {
		return (int) ((System.nanoTime() - startNanos) / 1000);
	}

}
