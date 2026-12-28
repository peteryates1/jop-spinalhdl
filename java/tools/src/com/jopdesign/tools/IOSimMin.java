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

	// -Djopsim.stopat=<line>: stop, as at "JVM exit!", once the program has
	// printed exactly this line. The JopSim/RTL differentials compare output
	// only up to a verdict line, and TimerIntTest and StackLimitTest never
	// exit: without this JopSim ran on to its 400M-bytecode budget after the
	// verdict -- 68-76 s here, ~3.3 min on a CI runner, three times a run.
	protected static final String stopAt = System.getProperty("jopsim.stopat");
	protected final StringBuilder stopLine = new StringBuilder();

	protected int cpuId;
	protected static int cpuCnt = 1;
	protected static boolean startCMP = false;

	int moncnt = 0;

	protected int interrupt;
	protected int mask;
	protected boolean intEna;		// the PROGRAM's enable, IO_INT_ENA
	// The system's holds, apart from it (Sys monHold/excHold, status item 196):
	// monitorenter sets monHold, an exception excHold; the monitorexit that
	// takes the lock count to 0 releases both.
	protected boolean monHold, excHold;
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
	// Without any of it IO_CARD_SHIFT read 0 and GC.init chose the classic
	// collector, so JopSim ran a GC no board runs. The GC halt, IO_GC_HALTED,
	// IO_GC_MUTATOR and the root port are with the locks, further down.
	//
	// What is NOT modelled: timing -- the clear sweep and zero-fill complete
	// at once, where the RTL stalls the next access instead.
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

	/** -Djopsim.stackdump=FILE: at every IO_GC_MUTATOR read (the collector,
	 *  just before it scans its roots) append the stack words that are in
	 *  stack RAM on the board -- STACK_OFF up to sp-3: A and B hold the top
	 *  two, and the read's own address operand is still on JopSim's stack --
	 *  one dump per line. JopGenGcAppSim writes the same from the
	 *  RTL's stack RAM, so the two can be diffed (status item 205). */
	private static final String STACK_DUMP = System.getProperty("jopsim.stackdump");
	private static int stackDumpN;

	private void stackDump() {
		if (STACK_DUMP == null || js == null) return;
		// - 3, not - 2: JopSim performs the read while the address is still on
		// its operand stack; the board's microcode has popped it when the
		// memory controller sees the read, which is where JopGenGcAppSim
		// samples. With - 2 every dump was one word long -- the frame's saved
		// cp, which the board holds in B at that cycle (status item 205).
		int top = js.getSP() - 3;
		StringBuilder sb = new StringBuilder();
		sb.append(stackDumpN++).append(" sp=").append(top);
		for (int k = Const.STACK_OFF; k <= top; ++k) sb.append(' ').append(js.stack[k]);
		sb.append('\n');
		try (java.io.FileWriter w = new java.io.FileWriter(STACK_DUMP, true)) {
			w.write(sb.toString());
		} catch (java.io.IOException e) {
			throw new RuntimeException(e);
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

	/** An address nothing answers, by design: below the core's own registers
	 *  there are only the wide window's devices (SimDevices, asked first) and the
	 *  block of an absent one (status item 220, step 3.4). It reads 0 and a write
	 *  is lost, as in the RTL. JopSim.MIN_IO_ADDRESS bounds it. */
	private static boolean unanswered(int addr) {
		return addr < Const.IO_BASE;
	}

	/** The models of this build's devices (core 0's, as every device is). */
	private final SimDevice[] devices = SimDevices.make();

	/** Which of them answers at addr; -1 for none. */
	private static int deviceAt(int addr) {
		for (int i = 0; i < SimDevices.BASE.length; ++i) {
			if (addr >= SimDevices.BASE[i] && addr < SimDevices.BASE[i] + SimDevices.WORDS[i]) return i;
		}
		return -1;
	}

	public int read(int addr) {

		int val;
		int i;

		int dev = deviceAt(addr);
		if (dev >= 0) return devices[dev].read(addr - SimDevices.BASE[dev]);
		if (unanswered(addr)) return 0;

		try {
			switch (addr) {
			case Const.IO_STATUS:
				val = Const.MSK_UA_TDRE;
				if (System.in.available() != 0) {
					val |= Const.MSK_UA_RDRF;
				}
				break;
			case Const.IO_UART:
				if (System.in.available() != 0) {
					val = System.in.read();
				} else {
					val = '_';
				}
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
			case Const.IO_SIGNAL:
				val = startCMP ? 1 : 0;
				break;
			// The end of usable memory in words, as Sys answers it on a board.
			// Unanswered, it read 0, Startup put the heap 1 MB past the image,
			// and every image overran MAX_MEM in GC.init (item 154).
			case Const.IO_MEM_SIZE:
				val = Const.STACK_CACHE == 0 ? JopSim.MAX_MEM : Math.min(JopSim.MAX_MEM, JopSim.stacksBegin());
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
			// Every other core halted and stopped (Ihlu's othersHalted); with
			// one core, at once. Read as 0 (the old default) the collector
			// spun here forever.
			case Const.IO_GC_HALTED:
				val = othersHalted() ? 1 : 0;
				break;
			case Const.IO_GC_MUTATOR:
				val = gcMutatorCnt;
				stackDump();
				break;
			case Const.IO_ROOT_DATA:
				val = rootData();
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

		int dev = deviceAt(addr);
		if (dev >= 0) {
			if (devices[dev].write(addr - SimDevices.BASE[dev], val) && SimDevices.INT[dev] >= 0) {
				interrupt |= 1 << SimDevices.INT[dev];
			}
			return;
		}
		if (unanswered(addr)) return;
		switch (addr) {
		case Const.IO_UART:
			if (JopSim.log)
				System.out.print("\t->");
			System.out.write(val);			// the byte as it is, not as a character
			System.out.flush();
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
			if (stopAt != null) {
				if (val == '\n') {
					if (stopLine.toString().equals(stopAt)) JopSim.exit();
					stopLine.setLength(0);
				} else if (val != '\r') {
					stopLine.append((char) val);
				}
			}
			break;
		case Const.IO_INT_ENA:
			intEna = (val == 0) ? false : true;
			break;
		case Const.IO_INT_HOLD:			// Sys write 15 (item 196)
			monHold = (val & 1) != 0;
			if (!monHold) excHold = false;
			break;
		case Const.IO_TIMER:
			writeTimer(val);
			break;
		case Const.IO_SWINT:		// the whole number; past the sources, nothing
			if (val >= 0 && val < NUM_INT) interrupt |= 1 << val;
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
			mask = val & ((1 << NUM_INT) - 1);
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
		case Const.IO_GC_HALT:
			gcHalt[cpuId] = (val & 1) != 0;
			break;
		case Const.IO_ROOT_SEL:
			rootSel = val & 0x3fffff;		// Sys: 22 bits
			break;
		default:
			System.out.println("Default write " + addr + " " + val);
		}
	}

	// ------------------------------------------------------------------
	// MORE THAN ONE CORE: locks, the GC halt and the root port, as the RTL's
	// Ihlu (the SMP default) and JopCluster have them (status item 189).
	// JopSim steps every core one cycle at a time (runSimulation), so "halted"
	// and "stopped" below are per cycle, as in the RTL.
	//
	//   locks     PER OBJECT, keyed by the reference monitorenter hands the
	//             lock unit; a core may take a lock it holds again. A refused
	//             monitorenter is retried at the next fetch, and the core is
	//             halted meanwhile (Ihlu's lockWait). JopSim had one global
	//             flag and IGNORED the refusal: no mutual exclusion at all.
	//   GC halt   a core is halted while waiting for a lock, or while another
	//             core's IO_GC_HALT is set and it owns no lock (Ihlu: owners
	//             drain). A halted core freezes at its next bytecode boundary
	//             ("stopped"); IO_GC_HALTED reads 1 once every other core is
	//             halted AND stopped.
	//   mutator   IO_GC_MUTATOR counts cycles with a halt in force and some
	//             core neither halted nor requesting -- an exempt lock owner.
	//   root port IO_ROOT_SEL picks a core (bits 11..8), a field (13..12) and
	//             a stack index (21..14 ## 7..0); IO_ROOT_DATA answers that
	//             core's stack word, its SP REGISTER (the Java SP - 2), or A
	//             or B (the top two words). The probe banks (targets 8..15)
	//             are diagnostics and read 0 here.
	// Not modelled: Ihlu's lock-table capacity and its FIFO hand-over order
	// (JopSim's waiters retry in core order), and CmpSync, the other lock
	// unit, which halts every non-owner while any lock is held.

	static final java.util.HashMap<Integer, int[]> locks =
		new java.util.HashMap<Integer, int[]>();	// ref -> {owner, count}
	static final boolean[] gcHalt = new boolean[16];
	static int gcMutatorCnt;
	boolean lockWait;
	boolean stopped;
	int rootSel;

	boolean monEnter(int ref) {
		monHold = true;
		int[] e = locks.get(ref);
		if (e == null) {
			locks.put(ref, new int[] { cpuId, 1 });
		} else if (e[0] == cpuId) {
			e[1]++;
		} else {
			lockWait = true;
			return false;
		}
		lockWait = false;
		++moncnt;
		return true;
	}

	void monExit(int ref) {
		int[] e = locks.get(ref);
		if (e != null && e[0] == cpuId && --e[1] == 0) {
			locks.remove(ref);
		}
		--moncnt;
		if (moncnt == 0) {
			monHold = false;
			excHold = false;
		}
	}

	boolean isLockOwner() {
		for (int[] e : locks.values()) {
			if (e[0] == cpuId) return true;
		}
		return false;
	}

	boolean gcHaltFromOthers() {
		for (int j = 0; j < JopSim.nrCpus; j++) {
			if (j != cpuId && gcHalt[j]) return true;
		}
		return false;
	}

	/** Ihlu's `halted`: waiting for a lock, or stopped by another core's GC. */
	boolean halted() {
		return lockWait || (gcHaltFromOthers() && !isLockOwner());
	}

	/** Ihlu's othersHalted, from this core's side. */
	boolean othersHalted() {
		for (int j = 0; j < JopSim.nrCpus; j++) {
			if (j == cpuId) continue;
			IOSimMin o = JopSim.js[j].io;
			if (!JopSim.started(j)) continue;	// not yet running: nothing to stop
			if (!(o.halted() && o.stopped)) return false;
		}
		return true;
	}

	/** One cycle of Ihlu's haltViolated, counted by runSimulation. */
	static void countHaltViolation() {
		boolean any = false, running = false;
		for (int j = 0; j < JopSim.nrCpus; j++) {
			if (gcHalt[j]) any = true;
			IOSimMin o = JopSim.js[j].io;
			if (JopSim.started(j) && !gcHalt[j] && !o.halted()) running = true;
		}
		if (any && running && gcMutatorCnt != -1) gcMutatorCnt++;
	}

	int rootData() {
		int tgt = (rootSel >>> 8) & 15;
		int what = (rootSel >>> 12) & 3;
		int idx = (((rootSel >>> 14) & 0xff) << 8) | (rootSel & 0xff);
		if (tgt >= JopSim.nrCpus) return 0;
		JopSim t = JopSim.js[tgt];
		switch (what) {
		case 0:  return t.stack[idx];
		case 1:  return t.sp - 2;
		case 2:  return t.stack[t.sp];
		default: return t.stack[t.sp - 1];
		}
	}

	// ------------------------------------------------------------------
	// CLOCKS AND INTERRUPTS, as jop.io.Sys has them (status item 189).
	//
	// - IO_US_CNT counts SIMULATED cycles as Sys's rational accumulator does:
	//   floor(cycles * inc / mod), inc/mod = 1e6/clkFreq reduced by the gcd
	//   (Sys.usTickRatio) -- exact at any clock since item 187; at a whole
	//   number of MHz, a tick every MHz cycles, as before. It was the host's
	//   wall clock until item 189, so no run that read time repeated.
	// - The timer is a ONE-SHOT armed by each IO_TIMER write, firing once the
	//   counter has reached the deadline (usCnt - timer >= 0, signed), so a
	//   deadline already gone fires at once (item 188; the RTL compared for
	//   equality and waited for the 32-bit wrap until then).
	// - The HIGHEST pending index wins (Sys's encoder); JopSim took the lowest.
	// - IO_SWINT takes the WHOLE number; one past the sources raises nothing
	//   (item 188; the RTL aliased it until then).
	// - Taking an interrupt OR an exception clears the enable (ackIrq, ackExc).
	// JopSim's cycle count is an estimate (bcTiming), so times still differ
	// from the RTL's; what the hardware DECIDES does not.
	//
	// -Dclkfreq=<Hz>: default 100 MHz, JopCoreConfig's default and so the
	// Verilator harness's.

	static final long clkFreq = Long.getLong("clkfreq", 100000000L);
	static final long hz = clkFreq;
	static final long usGcd = java.math.BigInteger.valueOf(hz).gcd(java.math.BigInteger.valueOf(1000000)).longValue();
	static final long usInc = 1000000 / usGcd, usMod = hz / usGcd;	// Sys.usTickRatio
	static final int NUM_INT = Const.NUM_INTERRUPTS;

	int timerReg;
	boolean timerArmed;			// Sys: armed by a write, disarmed when it fires

	public int usCnt() {
		return (int) (js.clkCnt * usInc / usMod);
	}

	/** Sys's timerInt: armed, and the deadline reached or passed. */
	void tickTimer() {
		if (timerArmed && usCnt() - timerReg >= 0) {
			interrupt |= 1;
			timerArmed = false;
		}
	}

	void writeTimer(int val) {
		timerReg = val;
		timerArmed = true;
	}

	/** Called at every bytecode fetch, as bcfetch samples Sys's irq. */
	boolean intPending() {
		tickTimer();
		int val = interrupt & mask;
		if (val != 0 && intEna && !monHold && !excHold) {
			int i = 31 - Integer.numberOfLeadingZeros(val);	// highest index wins
			intNr = i;
			interrupt &= ~(1 << i);		// ack clears the taken source
			intEna = false;
			return true;
		}
		return false;
	}

}
