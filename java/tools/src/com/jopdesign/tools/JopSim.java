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

import java.io.FileReader;
import java.io.IOException;
import java.io.StreamTokenizer;

public class JopSim {

	public class JopSimRtsException extends RuntimeException {

		private static final long serialVersionUID = 1L;
		private int errCode;

		public JopSimRtsException(String message, int reason) {
			super(message);
			this.errCode = reason;
		}
		public int getReason() {
			return errCode;
		}
	}
	public class JopSimFatalError extends RuntimeException {

		private static final long serialVersionUID = 1L;
		public JopSimFatalError(String message) {
			super(message);
		}
	}

	enum Access {
		CLINFO, MTAB, CONST, IFTAB, HANDLE, ALEN, MVB, FIELD, STATIC, ARRAY, INTERN;

		private int rdCnt;
		private int wrCnt;

		void incrRd() { rdCnt++; }
		void incrWr() { wrCnt++; }
		int getRdCnt() { return rdCnt; }
		int getWrCnt() { return wrCnt; }
		void reset() { rdCnt = wrCnt = 0; }
	};

	// Main memory in words, and what IO_MEM_SIZE answers. -Dmemwords for
	// another size; the default, 1 MB, is what jop.system.JopGenGcAppSim
	// gives the RTL, so the JopSim differential compares like with like
	// (status item 189). The card table's geometry is derived from it.
	static final int MAX_MEM = Integer.getInteger("memwords", 1024*1024/4);
	// The design's stack, all of it here: there is no stack cache to spill from.
	static final int MAX_STACK = Math.max(64*1024, Const.STACK_SIZE);
	static final int MEM_TEST_OFF = 256;
	static final int MAX_SCRATCHPAD = 256;

	/** The lowest I/O address the build has: the wide window's in a build that
	 *  decodes it, else the block of an absent wide device (status item 220,
	 *  step 3.4). Anything below stops JopSim as a wild address. */
	static final int MIN_IO_ADDRESS = Const.IO_ADDR_BITS == 16 ? -32768 : Const.IO_ABSENT_WIDE;

	// The pseudo-bytecodes the RTL's jump table dispatches for an interrupt
	// and an exception, by name from JopInstr's table (status item 192).
	static final int SYS_INT = JopInstr.get("sys_int");
	static final int SYS_EXC = JopInstr.get("sys_exc");

	static boolean log = false;
	static int nrCpus = 1;

	static JopSim js[];

	static int[] mem_load = new int[MAX_MEM];
	static int[] mem = new int[MAX_MEM];
	static int heap;
	static int empty_heap;

	int[] stack = new int[MAX_STACK];
	int[] scratchMem = new int[MAX_SCRATCHPAD];
	Cache cache;
	IOSimMin io;

	int pc, cp, vp, sp, mp;
	int jjp;
	int jjhp;

	boolean intExcept;
	int exceptReason;
	boolean spOvLevel;		// sp >= STACK_LIMIT at the last fetch

	static volatile boolean exit = false;
	static boolean stopped = false;

	static int[] bcTiming = new int[256];
	int[] bcStat = new int[256];

	// -Dcallstat=true: every call counted by site and target -- the caller's
	// method struct, the pc after the invoke, its kind, and the callee's --
	// printed by stat() as "CALL ..." lines (status item 179: which calls an
	// inliner could remove). `invokeKind` is set by each invoke bytecode just
	// before invoke(); a call made any other way (boot, the JVM's own) is "sys".
	static final boolean callStat = Boolean.getBoolean("callstat");
	/** The program's own output alone, with no image sizes before it and no
	 *  statistics after: a platform's `jop sim` (status item 223). */
	private static final boolean quiet = Boolean.getBoolean("jopsim.quiet");
	java.util.HashMap<String, long[]> callSites = new java.util.HashMap<String, long[]>();
	String invokeKind = "sys";
	int rdMemCnt;
	int wrMemCnt;
	int maxInstr;
	int instrCnt;
	long clkCnt;
	int localCnt;
	int maxSp;
	int cacheCost;

	// trace level: 0=off, 1=method entry/exit, 2=+fields+null warnings, 3=full bytecode
	static int traceLevel = 0;
	JopSymbols symbols;

	public static final int OBJECT_CACHE_ASSOC = 16;
	public static final int OBJECT_CACHE_FIELDS = 32;
	ObjectCacheSim objectCacheSim;

	public JopSim(String binaryFile, IOSimMin ioSim, int maxInstructions) {

		ioSim.setJopSimRef(this);
		maxInstr = maxInstructions;

		if (ioSim.cpuId==0) {
			heap = 0;

			try {
				StreamTokenizer in = new StreamTokenizer(new FileReader(binaryFile));

				in.wordChars( '_', '_' );
				in.wordChars( ':', ':' );
				in.eolIsSignificant(true);
				in.slashStarComments(true);
				in.slashSlashComments(true);
				in.lowerCaseMode(true);

				while (in.nextToken()!=StreamTokenizer.TT_EOF) {
					if (in.ttype == StreamTokenizer.TT_NUMBER) {
						mem_load[heap++] = (int) in.nval;
					}
				}

			} catch (IOException e) {
				System.out.println(e.getMessage());
				System.exit(-1);
			}

			int instr = mem_load[0];
			if (!quiet) {
				System.out.println("Program: "+binaryFile);
				System.out.println(instr + " instruction word ("+(instr*4/1024)+" KB)");
				System.out.println(heap + " words mem read ("+(heap*4/1024)+" KB)");
			}
			empty_heap = heap;

			// Use JopInstr cycle counts instead of WCETInstruction
			for (int i=0; i<256; ++i) {
				int j = JopInstr.cnt(i);
				if (j<=0) j = 80; // rough estimate for Java-implemented bytecodes
				bcTiming[i] = j;
			}
		}

		cache = new Cache(mem, this);

		int ocAssoc;
		if(System.getenv("OC_ASSOC") != null) {
			ocAssoc = Integer.parseInt(System.getenv("OC_ASSOC"));
		} else {
			ocAssoc = OBJECT_CACHE_ASSOC;
		}
		objectCacheSim = new ObjectCacheSim(ocAssoc, OBJECT_CACHE_FIELDS);
		io = ioSim;
	}

	JopSim(String fn, IOSimMin ioSim) {
		this(fn, ioSim, 0);
	}

	public void start() {

		rdMemCnt = 0;
		wrMemCnt = 0;
		instrCnt = 0;
		clkCnt = 0;
		localCnt = 0;
		maxSp = 0;
		cacheCost = 0;
		for (int i=0; i<256; ++i) bcStat[i] = 0;

		if (io.cpuId==0) {
			heap = empty_heap;
			for (int i=0; i<heap; ++i) mem[i] = mem_load[i];
		}

		pc = vp = 0;
		// The microcode boots with `ldi stack_init; stsp`: the SP REGISTER is
		// STACK_OFF and the top two stack words live in registers A and B, so
		// the Java-level SP that Native.getSP() returns starts two higher. JopSim
		// started at STACK_OFF and every getSP() read 2 below the board's
		// (StackLimitTest's differential, status item 189).
		sp = Const.STACK_OFF + 2;
		// The image header and the special-pointer block, by name (status item 138).
		int ptr = readMem(Const.IMAGE_SPECIAL, Access.INTERN);
		jjp = readMem(ptr+Const.SPECIAL_JVM, Access.INTERN);
		jjhp = readMem(ptr+Const.SPECIAL_JVMHELP, Access.INTERN);

		invokestatic(ptr+Const.SPECIAL_BOOT);
	}

	void noim(int instr) {
		invoke(jjp+(instr<<1));
	}

	void jjvmConst(int instr) {
		int idx = readOpd16u();
		int val = readMem(cp+idx, Access.CONST);
		stack[++sp] = val;
		invoke(jjp+(instr<<1));
	}

	void jjvmIdx(int instr) {
		int idx = readOpd16u();
		stack[++sp] = idx;
		invoke(jjp+(instr<<1));
	}

	void dump() {
		System.out.print("cp="+cp+" vp="+vp+" sp="+sp+" pc="+pc);
		try {
			System.out.println(" Stack=[..., "+stack[sp-2]+", "+stack[sp-1]+", "+stack[sp]+"]");
		} catch(ArrayIndexOutOfBoundsException ex) {
			System.out.println(" Stack="+stack);
		}
	}

	int readInstrMem(int addr) {
		if (addr>MAX_MEM || addr<0) throw new JopSimFatalError("readInstrMem: wrong address: "+addr);
		return mem[addr];
	}

	int copy_src = 0;
	int copy_dest = 0;
	int copy_pos = 0;

	/** Where the stacks in main memory begin, and the heap ends, with a stack cache. */
	static int stacksBegin() {
		return Const.STACK_SPILL_BASE - (nrCpus - 1) * Const.STACK_SPILL_WORDS;
	}

	int readMem(int addr, Access type) {

		rdMemCnt++;
		type.incrRd();

		// translate addresses
		if (addr >= copy_src && addr < copy_src+copy_pos) {
			addr = addr - copy_src + copy_pos;
		}

		if (addr >= Const.SCRATCHPAD_ADDRESS && addr <= Const.SCRATCHPAD_ADDRESS+MEM_TEST_OFF) {
			return scratchMem[addr%MAX_SCRATCHPAD];
		}
		if (addr == Const.IO_EXCPT) {
			return exceptReason;
		}
		// Behind a stack cache a core's stack is in main memory, above the heap, where the
		// collector reads the stacks of the other cores. Here each is an array.
		if (Const.STACK_CACHE != 0 && addr >= stacksBegin() && addr < Const.STACK_SPILL_BASE + Const.STACK_SPILL_WORDS) {
			int core = (Const.STACK_SPILL_BASE + Const.STACK_SPILL_WORDS - 1 - addr) / Const.STACK_SPILL_WORDS;
			return js[core].stack[addr - (Const.STACK_SPILL_BASE - core * Const.STACK_SPILL_WORDS) + Const.STACK_OFF];
		}

		if (addr>MAX_MEM+MEM_TEST_OFF || addr<MIN_IO_ADDRESS) {
			throw new JopSimFatalError("readMem: wrong address: "+addr);
		}
		if (addr<0) {
			return io.read(addr);
		}

		return mem[addr%MAX_MEM];
	}
	void writeMem(int addr, int data, Access type) {

		wrMemCnt++;
		type.incrWr();

		if (addr >= Const.SCRATCHPAD_ADDRESS && addr <= Const.SCRATCHPAD_ADDRESS+MEM_TEST_OFF) {
			scratchMem[addr%MAX_SCRATCHPAD] = data;
			return;
		}
		if (addr>MAX_MEM+MEM_TEST_OFF || addr<MIN_IO_ADDRESS) {
			throw new JopSimFatalError("writeMem: wrong address: "+addr);
		}

		if (addr<0) {
			io.write(addr, data);
			return;
		}
		// The card-marking barrier: every write that reaches the memory bus
		// marks, whatever it stores (IOSimMin.markCard, status item 189).
		IOSimMin.markCard(addr);
		mem[addr%MAX_MEM] = data;
	}

	void invalCache() {
	}

	int readOpd16u() {
		int idx = ((cache.bc(pc)<<8) | (cache.bc(pc+1)&0x0ff)) & 0x0ffff;
		pc += 2;
		return idx;
	}

	int readOpd16s() {
		int i = readOpd16u();
		if ((i&0x8000) != 0) {
			i |= 0xffff0000;
		}
		return i;
	}

	int readOpd8s() {
		return cache.bc(pc++);
	}

	int readOpd8u() {
		return cache.bc(pc++)&0x0ff;
	}

	// invokespecial (private methods and <init>) null-checks its receiver, as
	// jvm_call.inc's invokespecial does: the receiver sits `args` words down
	// (args from the method struct, including `this`). JopSim treated it as
	// invokestatic and ran a private method on null (NullPointer T3, status
	// item 189).
	void invokespecial() throws JopSimRtsException {
		int idx = readOpd16u();
		int new_mp = readMem(cp+idx, Access.CONST);
		int args = readMem(new_mp+1, Access.MTAB) & 0x1f;
		checkNullPointer(stack[sp-args+1]);
		invoke(new_mp);
	}

	void checkNullPointer(int addr) throws JopSimRtsException {
		if(addr == 0) throw new JopSimRtsException("Null-Pointer Exception",Const.EXC_NP);
	}

	void invokesuper() throws JopSimRtsException {
		int idx = readOpd16u();
		int off = readMem(cp+idx, Access.CONST);
		int args = off & 0xff;
		off >>>= 8;
		int ref = stack[sp-args];

		checkNullPointer(ref);

		int vt = readMem(cp+Const.CP_CLASS, Access.CLINFO);		// this class's struct
		int sup = readMem(vt+Const.CLASS_SUPER, Access.CLINFO);	// its super class
		vt = sup+Const.CLASS_HEADR;								// whose method table follows its header

		invoke(vt+off);
	}

	void invokevirtual() throws JopSimRtsException {
		int idx = readOpd16u();
		int off = readMem(cp+idx, Access.CONST);
		int args = off & 0xff;
		off >>>= 8;
		int ref = stack[sp-args];
		checkNullPointer(ref);

		int vt = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.MVB);
		invoke(vt+off);
	}

	void invokeinterface() throws JopSimRtsException {
		int idx = readOpd16u();
		readOpd16u();

		int off = readMem(cp+idx, Access.CONST);
		int args = off & 0xff;
		off >>>= 8;
		int ref = stack[sp-args];
		checkNullPointer(ref);

		int vt = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.MVB);
		int it = readMem(vt+Const.MTAB2IFTAB, Access.CLINFO);

		int mp = readMem(it+off, Access.IFTAB);
		invoke(mp);
	}

	void invokestatic() {
		int idx = readOpd16u();
		invokestatic(cp+idx);
	}

	void invokestatic(int ptr) {
		invoke(readMem(ptr, Access.CONST));
	}

	void invoke(int new_mp) {

		if (log) {
			System.out.println("addr. of meth.struct="+new_mp);
		}
		int old_vp = vp;
		int old_cp = cp;
		int old_mp = mp;

		mp = new_mp;

		int start = readMem(mp, Access.MTAB);
		int len = start & 0x03ff;
		start >>>= 10;
		cp = readMem(mp+1, Access.MTAB);
		int locals = (cp>>>5) & 0x01f;
		int args = cp & 0x01f;
		cp >>>= 10;

		int old_sp = sp-args;
		vp = old_sp+1;
		sp += locals;

		if (callStat) {
			String key = invokeKind+" "+old_mp+" "+cache.corrPc(pc)+" "+new_mp+" "+len+" "+args+" "+locals;
			long[] n = callSites.get(key);
			if (n == null) callSites.put(key, n = new long[1]);
			n[0]++;
			invokeKind = "sys";
		}

		stack[++sp] = old_sp;
		stack[++sp] = cache.corrPc(pc);
		stack[++sp] = old_vp;
		stack[++sp] = old_cp;
		stack[++sp] = old_mp;

		pc = cache.invoke(start, len);

		// trace method entry
		if (traceLevel >= 1 && symbols != null) {
			String mName = symbols.methodContaining(new_mp);
			if (mName != null) {
				System.out.println("[TRACE] >> ENTER " + mName);
			}
		}
	}

	void vreturn() {

		// trace method exit
		if (traceLevel >= 1 && symbols != null) {
			String mName = symbols.methodContaining(mp);
			if (mName != null) {
				System.out.println("[TRACE] << EXIT  " + mName);
			}
		}

		mp = stack[sp--];
		cp = stack[sp--];
		vp = stack[sp--];
		pc = stack[sp--];
		sp = stack[sp--];

		int start = readMem(mp, Access.MTAB);
		int len = start & 0x03ff;
		start >>>= 10;

		pc = cache.ret(start, len, pc);
	}

	void ireturn() {
		int val = stack[sp--];
		vreturn();
		stack[++sp] = val;
	}

	void lreturn() {
		int val1 = stack[sp--];
		int val2 = stack[sp--];
		vreturn();
		stack[++sp] = val2;
		stack[++sp] = val1;
	}

	void waitCache(int hiddenCycles) {
		// no-op: timing not needed for debug simulator
	}

	void putstatic() {
		int addr = readOpd16u();
		if (traceLevel >= 2 && symbols != null) {
			String name = symbols.staticFieldName(addr);
			if (name != null) {
				System.out.println("[TRACE]   putstatic " + name + " = " + stack[sp]);
			}
		}
		writeMem(addr, stack[sp--], Access.STATIC);
	}

	void getstatic() {
		int addr = readOpd16u();
		int val = readMem(addr, Access.STATIC);
		if (traceLevel >= 2 && symbols != null) {
			String name = symbols.staticFieldName(addr);
			if (name != null) {
				System.out.println("[TRACE]   getstatic " + name + " -> " + val);
			}
		}
		stack[++sp] = val;
	}

	void putstatic_long() {
		int addr = readOpd16u();
		writeMem(addr+1, stack[sp--], Access.STATIC);
		writeMem(addr, stack[sp--], Access.STATIC);
	}

	void getstatic_long() {
		int addr = readOpd16u();
		stack[++sp] = readMem(addr, Access.STATIC);
		stack[++sp] = readMem(addr+1, Access.STATIC);
	}

	void putfield() {
		int off = readOpd16u();
		int val = stack[sp--];
		int ref = stack[sp--];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		writeMem(ref+off, val, Access.FIELD);
	}

	void getfield() {
		int off = readOpd16u();
		int ref = stack[sp];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		objectCacheSim.accessField(ref,off);
		stack[sp] = readMem(ref+off, Access.FIELD);
	}

	void jopsys_putfield() {
		int val = stack[sp--];
		int off = stack[sp--];
		int ref = stack[sp--];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		writeMem(ref+off, val, Access.FIELD);
	}

	void jopsys_getfield() {
		int off = stack[sp--];
		int ref = stack[sp];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		stack[sp] = readMem(ref+off, Access.FIELD);
	}

	void putfield_long() {
		int off = readOpd16u();
		int val_l = stack[sp--];
		int val_h = stack[sp--];
		int ref = stack[sp--];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		writeMem(ref+off, val_h, Access.FIELD);
		writeMem(ref+off+1, val_l, Access.FIELD);
	}

	void getfield_long() {
		int off = readOpd16u();
		int ref = stack[sp];
		checkNullPointer(ref);
		ref = readMem(ref, Access.HANDLE);
		stack[sp] = readMem(ref+off, Access.FIELD);
		stack[++sp] = readMem(ref+off+1, Access.FIELD);
	}

	void checkNullHandle(int ref, String op) {
		if (traceLevel >= 2 && symbols != null && ref == 0) {
			String mName = symbols.methodContaining(mp);
			System.out.println("*** NULL HANDLE *** " + op + " in " +
				(mName != null ? mName : "mp=" + mp));
		}
	}

	/** An access by address past the stack behind a stack cache reaches no memory
	 *  and is a stack overflow (StackStage's arFault; jvm.StackArFault). */
	private boolean pastStack(int addr) {
		if (Const.STACK_CACHE == 0 || addr < Const.STACK_SIZE) return false;
		intExcept = true;
		exceptReason = Const.EXC_SPOV;
		return true;
	}

	void interpret() {

		int new_pc;
		int ref, val, idx, val2;
		int a, b, c, d;
		long la, lb;

		if (localCnt>0) {
			--localCnt;
			return;
		}
		if (maxInstr!=0 && instrCnt>=maxInstr) {
			exit=true;
		}

		++instrCnt;
		if (sp > maxSp) maxSp = sp;

		int instr = cache.bc(pc++) & 0x0ff;

		// STACK OVERFLOW, as StackStage and Sys raise it (status item 189):
		// a LEVEL whose rising edge raises EXC_SPOV (item 185: it re-arms once
		// SP falls). StackStage compares its SP REGISTER, which is two below the
		// Java-level SP (A and B hold the top two words), with STACK_LIMIT.
		// JopSim had no limit at all and ran into the end of its own 64K array.
		boolean ov = sp - 2 >= Const.STACK_LIMIT;
		if (ov && !spOvLevel && !intExcept) {
			intExcept = true;
			exceptReason = Const.EXC_SPOV;
		}
		spOvLevel = ov;

		// At EVERY bytecode fetch, as bcfetch samples Sys's irq; JopSim
		// looked only every 16th. Taking an exception clears the interrupt
		// enable as Sys's ackExc did (status item 189); since item 196 it HOLDS
		// interrupts instead, leaving the program's enable as it was.
		if (intExcept) {
			instr = SYS_EXC;
			intExcept = false;
			io.excHold = true;		// Sys: an exception HOLDS (item 196)
		} else if (io.intPending()) {
			instr = SYS_INT;
		}

		bcStat[instr]++;
		localCnt = bcTiming[instr];
		clkCnt += localCnt;
		--localCnt;

		if (log) {
			String spc = (pc-1)+" ";
			while (spc.length()<4) spc = " "+spc;
			String s = spc+JopInstr.name(instr);
			System.out.print(s+"\t");
			dump();
		}

		if (traceLevel >= 3 && symbols != null) {
			String mName = symbols.methodContaining(mp);
			System.out.println("[TRACE]   " +
				(mName != null ? mName : "mp=" + mp) +
				" pc=" + (pc-1) + " " + JopInstr.name(instr));
		}

		try {
			switch (instr) {

				case 0 :		// nop
					break;
				case 1 :		// aconst_null
					stack[++sp] = 0;
					break;
				case 2 :		// iconst_m1
					stack[++sp] = -1;
					break;
				case 3 :		// iconst_0
					stack[++sp] = 0;
					break;
				case 4 :		// iconst_1
					stack[++sp] = 1;
					break;
				case 5 :		// iconst_2
					stack[++sp] = 2;
					break;
				case 6 :		// iconst_3
					stack[++sp] = 3;
					break;
				case 7 :		// iconst_4
					stack[++sp] = 4;
					break;
				case 8 :		// iconst_5
					stack[++sp] = 5;
					break;
				case 9 :		// lconst_0
					stack[++sp] = 0;
					stack[++sp] = 0;
					break;
				case 10 :		// lconst_1
					stack[++sp] = 0;
					stack[++sp] = 1;
					break;
				case 11 :		// fconst_0
					stack[++sp] = 0;
					break;
				case 12 :		// fconst_1
					noim(12);
					break;
				case 13 :		// fconst_2
					noim(13);
					break;
				case 14 :		// dconst_0
					stack[++sp] = 0;
					stack[++sp] = 0;
					break;
				case 15 :		// dconst_1
					noim(15);
					break;
				case 16 :		// bipush
					stack[++sp] = readOpd8s();
					break;
				case 17 :		// sipush
					stack[++sp] = readOpd16s();
					break;
				case 18 :		// ldc
					stack[++sp] = readMem(cp+readOpd8u(), Access.CONST);
					break;
				case 19 :		// ldc_w
					stack[++sp] = readMem(cp+readOpd16u(), Access.CONST);
					break;
				case 20 :		// ldc2_w
					idx = readOpd16u();
					stack[++sp] = readMem(cp+idx, Access.CONST);
					stack[++sp] = readMem(cp+idx+1, Access.CONST);
					break;
				case 21 :		// iload
				case 23 :		// fload
				case 25 :		// aload
					idx = readOpd8u();
					stack[++sp] = stack[vp+idx];
					break;
				case 22 :		// lload
					idx = readOpd8u();
					stack[++sp] = stack[vp+idx];
					stack[++sp] = stack[vp+idx+1];
					break;
				case 24 :		// dload
					idx = readOpd8u();
					stack[++sp] = stack[vp+idx];
					stack[++sp] = stack[vp+idx+1];
					break;
				case 42 :		// aload_0
				case 34 :		// fload_0
				case 26 :		// iload_0
					stack[++sp] = stack[vp];
					break;
				case 43 :		// aload_1
				case 35 :		// fload_1
				case 27 :		// iload_1
					stack[++sp] = stack[vp+1];
					break;
				case 44 :		// aload_2
				case 36 :		// fload_2
				case 28 :		// iload_2
					stack[++sp] = stack[vp+2];
					break;
				case 45 :		// aload_3
				case 37 :		// fload_3
				case 29 :		// iload_3
					stack[++sp] = stack[vp+3];
					break;
				case 30 :		// lload_0
				case 38 :		// dload_0
					stack[++sp] = stack[vp];
					stack[++sp] = stack[vp+1];
					break;
				case 31 :		// lload_1
				case 39 :		// dload_1
					stack[++sp] = stack[vp+1];
					stack[++sp] = stack[vp+2];
					break;
				case 32 :		// lload_2
				case 40 :		// dload_2
					stack[++sp] = stack[vp+2];
					stack[++sp] = stack[vp+3];
					break;
				case 33 :		// lload_3
				case 41 :		// dload_3
					stack[++sp] = stack[vp+3];
					stack[++sp] = stack[vp+4];
					break;
				case 50 :		// aaload
				case 51 :		// baload
				case 52 :		// caload
				case 48 :		// faload
				case 46 :		// iaload
				case 53 :		// saload
					idx = stack[sp--];	// index
					ref = stack[sp--];	// ref
					checkNullHandle(ref, "iaload");
					checkNullPointer(ref);
					a = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.ALEN);
					if (idx<0 || idx>=a) throw new JopSimRtsException("saload: index out of bounds",Const.EXC_AB);
					ref = readMem(ref, Access.HANDLE);
					stack[++sp] = readMem(ref+idx, Access.ARRAY);
					break;
				case 47 :		// laload
				case 49 :		// daload
					idx = stack[sp--];	// index
					ref = stack[sp--];	// ref
					checkNullHandle(ref, "laload");
					checkNullPointer(ref);
					a = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.ALEN);
					if (idx<0 || idx>=a) throw new JopSimRtsException("laload: index out of bounds",Const.EXC_AB);
					ref = readMem(ref, Access.HANDLE);
					stack[++sp] = readMem(ref+idx*2, Access.ARRAY);
					stack[++sp] = readMem(ref+idx*2+1, Access.ARRAY);
					break;
				case 58 :		// astore
				case 56 :		// fstore
				case 54 :		// istore
					idx = readOpd8u();
					stack[vp+idx] = stack[sp--];
					break;
				case 55 :		// lstore
					idx = readOpd8u();
					stack[vp+idx+1] = stack[sp--];
					stack[vp+idx] = stack[sp--];
					break;
				case 57 :		// dstore
					idx = readOpd8u();
					stack[vp+idx+1] = stack[sp--];
					stack[vp+idx] = stack[sp--];
					break;
				case 75 :		// astore_0
				case 67 :		// fstore_0
				case 59 :		// istore_0
					stack[vp] = stack[sp--];
					break;
				case 76 :		// astore_1
				case 68 :		// fstore_1
				case 60 :		// istore_1
					stack[vp+1] = stack[sp--];
					break;
				case 77 :		// astore_2
				case 69 :		// fstore_2
				case 61 :		// istore_2
					stack[vp+2] = stack[sp--];
					break;
				case 78 :		// astore_3
				case 70 :		// fstore_3
				case 62 :		// istore_3
					stack[vp+3] = stack[sp--];
					break;
				case 63 :		// lstore_0
				case 71 :		// dstore_0
					stack[vp+1] = stack[sp--];
					stack[vp] = stack[sp--];
					break;
				case 64 :		// lstore_1
				case 72 :		// dstore_1
					stack[vp+2] = stack[sp--];
					stack[vp+1] = stack[sp--];
					break;
				case 65 :		// lstore_2
				case 73 :		// dstore_2
					stack[vp+3] = stack[sp--];
					stack[vp+2] = stack[sp--];
					break;
				case 66 :		// lstore_3
				case 74 :		// dstore_3
					stack[vp+4] = stack[sp--];
					stack[vp+3] = stack[sp--];
					break;
				case 83 :		// aastore
					noim(83);
					break;
				case 84 :		// bastore
				case 85 :		// castore
				case 81 :		// fastore
				case 79 :		// iastore
				case 86 :		// sastore
					val = stack[sp--];	// value
					idx = stack[sp--];	// index
					ref = stack[sp--];	// ref
					checkNullHandle(ref, "iastore");
					checkNullPointer(ref);
					a = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.ALEN);
					if (idx<0 || idx>=a) throw new JopSimRtsException("sastore: index out of bounds",Const.EXC_AB);
					ref = readMem(ref, Access.HANDLE);
					writeMem(ref+idx, val, Access.ARRAY);
					break;
				case 80 :		// lastore
				case 82 :		// dastore
					val = stack[sp--];	// value
					val2 = stack[sp--];	// value
					idx = stack[sp--];	// index
					ref = stack[sp--];	// ref
					checkNullHandle(ref, "lastore");
					checkNullPointer(ref);
					a = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.ALEN);
					if (idx<0 || idx>=a) throw new JopSimRtsException("lastore: index out of bounds",Const.EXC_AB);
					ref = readMem(ref, Access.HANDLE);
					writeMem(ref+idx*2, val2, Access.ARRAY);
					writeMem(ref+idx*2+1, val, Access.ARRAY);
					break;
				case 87 :		// pop
					sp--;
					break;
				case 88 :		// pop2
					sp--;
					sp--;
					break;
				case 89 :		// dup
					val = stack[sp];
					stack[++sp] = val;
					break;
				case 90 :		// dup_x1
					a = stack[sp--];
					b = stack[sp--];
					stack[++sp] = a;
					stack[++sp] = b;
					stack[++sp] = a;
					break;
				case 91 :		// dup_x2
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					stack[++sp] = a;
					stack[++sp] = c;
					stack[++sp] = b;
					stack[++sp] = a;
					break;
				case 92 :		// dup2
					a = stack[sp--];
					b = stack[sp--];
					stack[++sp] = b;
					stack[++sp] = a;
					stack[++sp] = b;
					stack[++sp] = a;
					break;
				case 93 :		// dup2_x1
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					stack[++sp] = b;
					stack[++sp] = a;
					stack[++sp] = c;
					stack[++sp] = b;
					stack[++sp] = a;
					break;
				case 94 :		// dup2_x2
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					d = stack[sp--];
					stack[++sp] = b;
					stack[++sp] = a;
					stack[++sp] = d;
					stack[++sp] = c;
					stack[++sp] = b;
					stack[++sp] = a;
					break;
				case 95 :		// swap
					a = stack[sp--];
					b = stack[sp--];
					stack[++sp] = a;
					stack[++sp] = b;
					break;
				case 96 :		// iadd
					val = stack[sp-1] + stack[sp];
					stack[--sp] = val;
					break;
				case 97 :		// ladd
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					la += lb;
					stack[sp-3] = (int)(la >>> 32);
					stack[sp-2] = (int)la;
					sp-=2;
					break;
				case 98 :		// fadd
					noim(98);
					break;
				case 99 :		// dadd
					noim(99);
					break;
				case 100 :		// isub
					val = stack[sp-1] - stack[sp];
					stack[--sp] = val;
					break;
				case 101 :		// lsub
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					la = lb - la;
					stack[sp-3] = (int)(la >>> 32);
					stack[sp-2] = (int)la;
					sp-=2;
					break;
				case 102 :		// fsub
					noim(102);
					break;
				case 103 :		// dsub
					noim(103);
					break;
				case 104 :		// imul
					val = stack[sp-1] * stack[sp];
					stack[--sp] = val;
					break;
				case 105 :		// lmul
					noim(105);
					break;
				case 106 :		// fmul
					noim(106);
					break;
				case 107 :		// dmul
					noim(107);
					break;
				case 108 :		// idiv
					// A zero divisor goes to Java's f_idiv, which throws
					// ArithmeticException, as jvm.asm's idiv does
					// (`jmp sys_noim_entry`). Dividing here crashed JopSim
					// itself with a host exception (status item 189).
					if (stack[sp] == 0) {
						noim(108);
						break;
					}
					val = stack[sp-1] / stack[sp];
					stack[--sp] = val;
					break;
				case 109 :		// ldiv
					noim(109);
					break;
				case 110 :		// fdiv
					noim(110);
					break;
				case 111 :		// ddiv
					noim(111);
					break;
				case 112 :		// irem
					if (stack[sp] == 0) {	// to f_irem, as idiv above
						noim(112);
						break;
					}
					val = stack[sp-1] % stack[sp];
					stack[--sp] = val;
					break;
				case 113 :		// lrem
					noim(113);
					break;
				case 114 :		// frem
					noim(114);
					break;
				case 115 :		// drem
					noim(115);
					break;
				case 116 :		// ineg
					stack[sp] = -stack[sp];
					break;
				case 117 :		// lneg
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					la = -la;
					stack[sp-1] = (int)(la >>> 32);
					stack[sp] = (int)la;
					break;
				case 118 :		// fneg
					noim(118);
					break;
				case 119 :		// dneg
					noim(119);
					break;
				case 120 :		// ishl
					val = stack[sp-1] << stack[sp];
					stack[--sp] = val;
					break;
				case 121 :		// lshl
					la = ((long)stack[sp-2] << 32) | ((long)stack[sp-1] & 0xffffffffL);
					la <<= stack[sp];
					stack[sp-2] = (int)(la >>> 32);
					stack[sp-1] = (int)la;
					sp--;
					break;
				case 122 :		// ishr
					val = stack[sp-1] >> stack[sp];
					stack[--sp] = val;
					break;
				case 123 :		// lshr
					la = ((long)stack[sp-2] << 32) | ((long)stack[sp-1] & 0xffffffffL);
					la >>= stack[sp];
					stack[sp-2] = (int)(la >>> 32);
					stack[sp-1] = (int)la;
					sp--;
					break;
				case 124 :		// iushr
					val = stack[sp-1] >>> stack[sp];
					stack[--sp] = val;
					break;
				case 125 :		// lushr
					la = ((long)stack[sp-2] << 32) | ((long)stack[sp-1] & 0xffffffffL);
					la >>>= stack[sp];
					stack[sp-2] = (int)(la >>> 32);
					stack[sp-1] = (int)la;
					sp--;
					break;
				case 126 :		// iand
					val = stack[sp-1] & stack[sp];
					stack[--sp] = val;
					break;
				case 127 :		// land
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					la &= lb;
					stack[sp-3] = (int)(la >>> 32);
					stack[sp-2] = (int)la;
					sp-=2;
					break;
				case 128 :		// ior
					val = stack[sp-1] | stack[sp];
					stack[--sp] = val;
					break;
				case 129 :		// lor
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					la |= lb;
					stack[sp-3] = (int)(la >>> 32);
					stack[sp-2] = (int)la;
					sp-=2;
					break;
				case 130 :		// ixor
					val = stack[sp-1] ^ stack[sp];
					stack[--sp] = val;
					break;
				case 131 :		// lxor
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					la ^= lb;
					stack[sp-3] = (int)(la >>> 32);
					stack[sp-2] = (int)la;
					sp-=2;
					break;
				case 132 :		// iinc
					idx = readOpd8u();
					stack[vp+idx] = stack[vp+idx]+readOpd8s();
					break;
				case 133 :		// i2l
					val = stack[sp];
					stack[sp] = (val >> 16) >> 16;
					stack[sp+1] = val;
					sp++;
					break;
				case 134 :		// i2f
					noim(134);
					break;
				case 135 :		// i2d
					noim(135);
					break;
				case 136 :		// l2i
					val = stack[sp];
					--sp;
					stack[sp] = val;
					break;
				case 137 :		// l2f
					noim(137);
					break;
				case 138 :		// l2d
					noim(138);
					break;
				case 139 :		// f2i
					noim(139);
					break;
				case 140 :		// f2l
					noim(140);
					break;
				case 141 :		// f2d
					noim(141);
					break;
				case 142 :		// d2i
					noim(142);
					break;
				case 143 :		// d2l
					noim(143);
					break;
				case 144 :		// d2f
					noim(144);
					break;
				case 145 :		// i2b
					noim(145);
					break;
				case 146 :		// i2c
					stack[sp] = stack[sp] & 0x0ffff;
					break;
				case 147 :		// i2s
					noim(147);
					break;
				case 148 :		// lcmp
					la = ((long)stack[sp-1] << 32) | ((long)stack[sp] & 0xffffffffL);
					lb = ((long)stack[sp-3] << 32) | ((long)stack[sp-2] & 0xffffffffL);
					stack[sp-3] = la > lb ? -1 : la < lb ? 1 : 0;
					sp-=3;
					break;
				case 149 :		// fcmpl
					noim(149);
					break;
				case 150 :		// fcmpg
					noim(150);
					break;
				case 151 :		// dcmpl
					noim(151);
					break;
				case 152 :		// dcmpg
					noim(152);
					break;
				case 153 :		// ifeq
				case 198 :		// ifnull
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] == 0) pc = new_pc;
					break;
				case 154 :		// ifne
				case 199 :		// ifnonnull
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] != 0) pc = new_pc;
					break;
				case 155 :		// iflt
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] < 0) pc = new_pc;
					break;
				case 156 :		// ifge
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] >= 0) pc = new_pc;
					break;
				case 157 :		// ifgt
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] > 0) pc = new_pc;
					break;
				case 158 :		// ifle
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp--;
					if (stack[sp+1] <= 0) pc = new_pc;
					break;
				case 159 :		// if_icmpeq
				case 165 :		// if_acmpeq
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] == stack[sp+2]) pc = new_pc;
					break;
				case 160 :		// if_icmpne
				case 166 :		// if_acmpne
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] != stack[sp+2]) pc = new_pc;
					break;
				case 161 :		// if_icmplt
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] < stack[sp+2]) pc = new_pc;
					break;
				case 162 :		// if_icmpge
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] >= stack[sp+2]) pc = new_pc;
					break;
				case 163 :		// if_icmpgt
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] > stack[sp+2]) pc = new_pc;
					break;
				case 164 :		// if_icmple
					new_pc = pc-1;
					new_pc += readOpd16s();
					sp -= 2;
					if (stack[sp+1] <= stack[sp+2]) pc = new_pc;
					break;
				case 167 :		// goto
					new_pc = pc-1;
					new_pc += readOpd16s();
					pc = new_pc;
					break;
				case 168 :		// jsr
					noim(168);
					break;
				case 169 :		// ret
					noim(169);
					break;
				case 170 :		// tableswitch
					noim(170);
					break;
				case 171 :		// lookupswitch
					noim(171);
					break;
				case 176 :		// areturn
				case 172 :		// ireturn
				case 174 :		// freturn
					ireturn();
					break;
				case 173 :		// lreturn
					lreturn();
					break;
				case 175 :		// dreturn
					lreturn();
					break;
				case 177 :		// return
					vreturn();
					break;
				case 178 :		// getstatic
					getstatic();
					break;
				case 179 :		// putstatic
					putstatic();
					break;
				case 180 :		// getfield
					getfield();
					break;
				case 181 :		// putfield
					putfield();
					break;
				case 182 :		// invokevirtual
					invokeKind = "virtual";
					invokevirtual();
					break;
				case 183 :		// invokespecial
					invokeKind = "special";
					invokespecial();
					break;
				case 184 :		// invokestatic
					invokeKind = "static";
					invokestatic();
					break;
				case 185 :		// invokeinterface
					invokeKind = "interface";
					invokeinterface();
					break;
				case 186 :		// unused_ba
					noim(186);
					break;
				case 187 :		// new
					jjvmConst(187);
					break;
				case 188 :		// newarray
					stack[++sp]=readOpd8u();
					invoke(jjp+(188<<1));
					break;
				case 189 :		// anewarray
					jjvmConst(189);
					break;
				case 190 :		// arraylength
					ref = stack[sp--];
					checkNullHandle(ref, "arraylength");
					checkNullPointer(ref);
					stack[++sp] = readMem(ref+Const.HANDLE_MTAB_ALEN, Access.ALEN);
					break;
				case 191 :		// athrow
					noim(191);
					break;
				case 192 :		// checkcast
					jjvmConst(192);
					break;
				case 193 :		// instanceof
					jjvmConst(193);
					break;
				case 194 :		// monitorenter
					// The microcode requests the object's lock from the lock
					// unit and stalls until it is granted (status item 189).
					// Refused: undo the pop and the fetch, so the core retries
					// at its next fetch -- and is "halted" meanwhile, as the
					// RTL's lockWait is. The retries are not counted as
					// executed bytecodes.
					if (!io.monEnter(stack[sp])) {
						pc--;
						bcStat[194]--;
						instrCnt--;
					} else {
						sp--;
					}
					break;
				case 195 :		// monitorexit
					io.monExit(stack[sp]);
					sp--;
					break;
				case 196 :		// wide
					noim(196);
					break;
				case 197 :		// multianewarray
					noim(197);
					break;
				case 200 :		// goto_w
					noim(200);
					break;
				case 201 :		// jsr_w
					noim(201);
					break;
				case 202 :		// breakpoint
					noim(202);
					break;
				case 203 :		// resCB
					noim(203);
					break;
				case 204 :		// jopsys_inval
					invalCache();
					break;
				case 205 :		// resCD
					noim(205);
					break;
				case 206 :		// jopsys_lock
					break;
				case 207 :		// jopsys_unlock
					break;
				case 208 :		// jopsys_null
					noim(208);
					break;
				case 209 :		// jopsys_rd
					ref = stack[sp--];
					stack[++sp] = readMem(ref, Access.INTERN);
					break;
				case 210 :		// jopsys_wr
					ref = stack[sp--];
					val = stack[sp--];
					writeMem(ref, val, Access.INTERN);
					break;
				case 211 :		// jopsys_rdmem
					ref = stack[sp--];
					stack[++sp] = readMem(ref, Access.INTERN);
					break;
				case 212 :		// jopsys_wrmem
					ref = stack[sp--];
					val = stack[sp--];
					writeMem(ref, val, Access.INTERN);
					break;
				case 213 :		// jopsys_rdint
					ref = stack[sp--];
					if (ref==0) {
						val = mp;
					} else if (ref==1) {
						val = cp;
					} else if (ref==2) {
						val = heap;
					} else if (ref==3) {
						val = jjp;
					} else if (ref==4) {
						val = jjhp;
					} else if (ref==5) {
						val = io.moncnt;
					} else {
						val = pastStack(ref) ? 0 : stack[ref];
					}
					stack[++sp] = val;
					break;
				case 214 :		// jopsys_wrint
					ref = stack[sp--];
					val = stack[sp--];
					if (ref==0) {
						mp = val;
					} else if (ref==1) {
						cp = val;
					} else if (ref==2) {
						heap = val;
					} else if (ref==3) {
						jjp = val;
					} else if (ref==4) {
						jjhp = val;
					} else if (ref==5) {
						io.moncnt = val;
					} else if (!pastStack(ref)) {
						stack[ref] = val;
					}
					break;
				case 215 :		// jopsys_getsp
					val = sp;
					stack[++sp] = val;
					break;
				case 216 :		// jopsys_setsp
					val = stack[sp--];
					sp = val;
					break;
				case 217 :		// jopsys_getvp
					stack[++sp] = vp;
					break;
				case 218 :		// jopsys_setvp
					vp = stack[sp--];
					break;
				case 219 :		// jopsys_int2ext
					a = stack[sp--];
					b = stack[sp--];
					b = readMem(b, Access.HANDLE);
					c = stack[sp--];
					for(; a>=0; --a) {
						writeMem(b+a, stack[c+a], Access.ARRAY);
					}
					break;
				case 220 :		// jopsys_ext2int
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					c = readMem(c, Access.HANDLE);
					for(; a>=0; --a) {
						stack[b+a] = readMem(c+a, Access.ARRAY);
					}
					break;
				case 221 :		// jopsys_nop
					break;
				case 222 :		// jopsys_invoke
					a = stack[sp--];
					invoke(a);
					break;
				case 223 :		// jopsys_cond_move
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					stack[++sp] = a!=0 ? c : b;
					break;
				case 224 :		// resE0 - getstatic_ref
					getstatic();
					break;
				case 225 :		// resE1 - putstatic_ref
					jjvmIdx(225);
					break;
				case 226 :		// resE2 - getfield_ref
					getfield();
					break;
				case 227 :		// resE3 - putfield_ref
					jjvmIdx(227);
					break;
				case 228 :		// resE4 - getstatic_long
					getstatic_long();
					break;
				case 229 :		// resE5 - putstatic_long
					putstatic_long();
					break;
				case 230 :		// resE6 - getfield_long
					getfield_long();
					break;
				case 231 :		// resE7 - putfield_long
					putfield_long();
					break;
				case 232 :		// resE8 - jopsys_memcpy
					a = stack[sp--];
					b = stack[sp--];
					c = stack[sp--];
					if (a >= 0) {
						writeMem(c+a, readMem(b+a, Access.INTERN), Access.INTERN);
						copy_src = b;
						copy_dest = c;
						copy_pos = a+1;
					} else {
						copy_src = b;
						copy_dest = c;
						copy_pos = 0;
					}
					break;
				case 233 :		// resE9 - jopsys_getfield
					jopsys_getfield();
					break;
				case 234 :		// resEA - jopsys_putfield
					jopsys_putfield();
					break;
				case 235 :		// resEB
					noim(235);
					break;
				case 236 :		// invokesuper
					invokesuper();
					break;
				case 237 :		// resED
					noim(237);
					break;
				case 238 :		// resEE - jopsys_getstatic
					stack[sp] = readMem(stack[sp], Access.STATIC);
					break;
				case 239 :		// resEF - jopsys_putstatic
					writeMem(stack[sp], stack[sp-1], Access.STATIC);
					sp -= 2;
					break;
				case 240 :		// sys_int
					--pc;
					invoke(jjhp);
					break;
				case 241 :		// sys_exc exception handling
					// JVMHelp.except(), the 5th method after jjhp (4 * 2 words),
					// as jvm.asm's sys_exc does (`ldi 8`). This said jjhp+6 --
					// monitorState(), so every exception became
					// IllegalMonitorStateException -- from 031c1d60
					// (2026-02-24) until status item 189.
					--pc;
					invoke(jjhp+8);
					break;
				case 242 :		// sys_gcstop: dispatched by the RTL, never in a class file
					noim(242);
					break;
				case 243 :		// resF3
					noim(243);
					break;
				case 244 :		// resF4
					noim(244);
					break;
				case 245 :		// resF5
					noim(245);
					break;
				case 246 :		// resF6
					noim(246);
					break;
				case 247 :		// resF7
					noim(247);
					break;
				case 248 :		// resF8
					noim(248);
					break;
				case 249 :		// resF9
					noim(249);
					break;
				case 250 :		// resFA
					noim(250);
					break;
				case 251 :		// resFB
					noim(251);
					break;
				case 252 :		// resFC
					noim(252);
					break;
				case 253 :		// resFD
					noim(253);
					break;
				case 254 :		// sys_noim
					noim(254);
					break;
				case 255 :		// sys_init
					noim(255);
					break;

				default:
					noim(instr);
			}
		} catch(JopSimRtsException rtsEx) {
			this.intExcept = true;
			this.exceptReason = rtsEx.getReason();
		}
	}

	void resetStat() {
		for (Access a : Access.values()) {
			a.reset();
		}
		for (int i=0; i<bcStat.length; ++i) {
			bcStat[i] = 0;
		}
		instrCnt = 0;
		rdMemCnt = 0;
		wrMemCnt = 0;
		cache.resetCnt();
	}

	void stat() {
		System.out.println();
		System.out.println("CPU "+io.cpuId+":");
		int sum = 0;
		int sumcnt = 0;
		for (int i=0; i<256; ++i) {
			if (bcStat[i] > 0) {
				int cnt = JopInstr.cnt(i);
				if (cnt <= 0) cnt = 80;
				sum += bcStat[i];
				sumcnt += bcStat[i]*cnt;
			}
		}
		// -Dbcstat=true: the per-opcode execution counts, one "BC <name> <n>"
		// line each. The performance outlook's section 2 (items 179, 54, 55)
		// was counted from these with a scratch copy of JopSim that printed
		// them; this makes the count reproducible from the repo (item 189).
		if (Boolean.getBoolean("bcstat")) {
			for (int i=0; i<256; ++i) {
				if (bcStat[i] > 0) {
					System.out.println("BC "+JopInstr.name(i)+" "+bcStat[i]);
				}
			}
		}
		if (callStat) {
			// CALL <kind> <count> <caller>@<pc> -> <callee> len=<words> args=<n> locals=<n>
			for (java.util.Map.Entry<String, long[]> e : callSites.entrySet()) {
				String[] f = e.getKey().split(" ");
				String caller = symbols != null ? symbols.methodContaining(Integer.parseInt(f[1])) : null;
				String callee = symbols != null ? symbols.methodContaining(Integer.parseInt(f[3])) : null;
				System.out.println("CALL "+f[0]+" "+e.getValue()[0]+" "+
					(caller != null ? caller : "mp"+f[1])+"@"+f[2]+" -> "+
					(callee != null ? callee : "mp"+f[3])+" len="+f[4]+" args="+f[5]+" locals="+f[6]);
			}
		}
		System.out.println();
		System.out.println(sum+" instructions, "+sumcnt+" cycles (no M$ cycles)");
		System.out.println("CPI: "+ ((float) sumcnt/sum));

		System.out.println(maxSp+" maximum sp");
		System.out.println(instrCnt+" Instructions executed");
		int insByte = cache.instrBytes();
		System.out.println(insByte+" Instructions bytes");
		System.out.println(((float) insByte/instrCnt)+" average Instruction length");

		System.out.println();
		System.out.println("\tType \t&       Load &        &      Store &        \\\\");
		int ld = 0, st=0;
		for (Access a : Access.values()) {
			ld += a.rdCnt; st += a.wrCnt;
			int rdPerc = (rdMemCnt + wrMemCnt) > 0 ? (int) ((double) a.rdCnt/(rdMemCnt + wrMemCnt)*1000) : 0;
			int wrPerc = (rdMemCnt + wrMemCnt) > 0 ? (int) ((double) a.wrCnt/(rdMemCnt + wrMemCnt)*1000) : 0;
			System.out.printf("\t%s\t& %10d & %2d.%1d\\%% & %10d & %2d.%1d\\%% \\\\%n",
					a.name(), a.rdCnt, rdPerc/10, rdPerc%10,
					a.wrCnt, wrPerc/10, wrPerc%10);
		}
		System.out.println("\t\\midrule");
		System.out.printf("\tSum\t& %10d &        & %10d &        \\\\%n", ld, st);

		System.out.println();
		System.out.println("memory word: "+rdMemCnt+" load "+wrMemCnt+" store");
		if (instrCnt > 0) {
			System.out.println("memory word per instruction: "+
				((float) rdMemCnt/instrCnt)+" load "+
				((float) wrMemCnt/instrCnt)+" store");
		}
		System.out.println("total method cache load cycles: "+this.cacheCost);
		System.out.println();
	}

	public static void cancel() {
		exit = true;
		stopped = true;
	}

	public static void exit() {
		exit = true;
	}

	public static int getArgs(String args[]) {
		log = System.getProperty("log", "false").equals("true");
		nrCpus = Integer.parseInt(System.getProperty("cpucnt", "1"));
		traceLevel = Integer.parseInt(System.getProperty("trace", "0"));
		js = new JopSim[nrCpus];

		return 0;
	}

	public void runSim() {
		cache.use(0);
		start();
		while(! exit) { interpret(); }
		if (stopped) {
			System.out.println();
			System.out.println("JopSim stopped");
		}
		System.out.println();
		stat();
		cache.stat();
	}

	/** Core 0 runs from reset; the others once core 0 writes IO_SIGNAL. */
	static boolean started(int j) {
		return j == 0 || IOSimMin.startCMP;
	}

	/**
	 * One cycle of this core (status item 189). A core the lock unit holds
	 * HALTED freezes at its next bytecode boundary -- "stopped", which is what
	 * IO_GC_HALTED waits for -- while its clock keeps running; mid-bytecode
	 * it finishes the bytecode first, as the RTL's core reaches its next
	 * stop point. A core waiting for a lock keeps retrying its monitorenter
	 * at each fetch instead, and counts as stopped meanwhile: its microcode
	 * sits in a wait with nothing in flight.
	 */
	void step() {
		if (debug != null && localCnt == 0 && debug.halted(io.cpuId)) return;
		boolean h = io.halted();
		if (h && localCnt == 0 && !io.lockWait) {
			io.stopped = true;
			clkCnt++;
			return;
		}
		io.stopped = io.lockWait;
		if (debug != null && localCnt == 0 && debug.stopsAt(io.cpuId)) return;
		interpret();
	}

	/** Who is debugging the program, or null (status item 224). */
	private static DebugPort debug;

	public static void runSimulation() {
		for (int i=0; i<js[0].cache.cnt(); ++i) {
			for (int j=0; j<nrCpus; ++j) {
				js[j].cache.use(i);
				js[j].start();
			}
			while (!exit) {
				if (debug != null) debug.serve();
				for (int j = 0; j < nrCpus; ++j) {
					if (started(j)) js[j].step();
				}
				if (nrCpus != 1) IOSimMin.countHaltViolation();
			}
			if (stopped) {
				System.out.println();
				System.out.println("JopSim stopped");
			}
			System.out.println();
			if (quiet) return;
			for (int j=0; j<nrCpus; ++j) {
				if (i==0) js[j].stat();
				js[j].cache.stat();
			}
		}
	}

	public static void main(String args[]) {

		IOSimMin io;

		getArgs(args);

		// Parse arguments
		String binaryFile = null;
		String linkFile = null;
		int maxInstr = 0;

		for (int i = 0; i < args.length; i++) {
			if ("-link".equals(args[i]) && i + 1 < args.length) {
				linkFile = args[++i];
			} else if (binaryFile == null) {
				binaryFile = args[i];
			} else {
				maxInstr = Integer.parseInt(args[i]);
			}
		}

		if (binaryFile == null) {
			System.out.println("usage: java JopSim [-link file.link.txt] file.jop [max instr]");
			System.exit(-1);
		}

		// Load symbols if link file provided
		JopSymbols symbols = null;
		if (linkFile != null) {
			symbols = new JopSymbols();
			symbols.load(linkFile);
		}

		String ioDevice = System.getProperty("ioclass");

		for (int i=0; i<nrCpus; ++i) {
			if (ioDevice!=null) {
				try {
					io = (IOSimMin) Class.forName("com.jopdesign.tools."+ioDevice).getDeclaredConstructor().newInstance();
				} catch (Exception e) {
					e.printStackTrace();
					io = new IOSimMin();
				}
			} else {
				io = new IOSimMin();
			}
			io.setCpuId(i);
			js[i] = new JopSim(binaryFile, io, maxInstr);
			js[i].symbols = symbols;
		}

		Integer port = Integer.getInteger("jopsim.debug");
		if (port != null) {
			try {
				debug = new DebugPort(port, js);
			} catch (IOException e) {
				System.err.println("JopSim: no debugger on port " + port + ": " + e.getMessage());
				System.exit(1);
			}
		}

		runSimulation();
	}

	// --- Debug accessor methods ---

	public int getPC() { return pc; }
	public int getSP() { return sp; }
	public int getVP() { return vp; }
	public int getMP() { return mp; }
	public int getCP() { return cp; }
	public int getJJP() { return jjp; }

	public int getStackValue(int index) { return stack[index]; }
	void setStackValue(int index, int val) { stack[index] = val; }
	public int getMemValue(int addr) { return mem[addr]; }
	public void setMemValue(int addr, int val) { mem[addr] = val; }
	public static int getHeap() { return heap; }

	public int corrPc(int rawPc) { return cache.corrPc(rawPc); }
	public int readMemPublic(int addr) { return readMem(addr, Access.INTERN); }
	public void initCache() { cache.use(0); }
	public int readBytecode(int pcAddr) { return cache.bc(pcAddr) & 0xff; }

	public boolean interpretOne() {
		if (exit) return false;
		interpret();
		return !exit;
	}

	public int getLocalCnt() { return localCnt; }
	public int getInstrCnt() { return instrCnt; }

	public static boolean isExited() { return exit; }
	public static void setExit(boolean val) { exit = val; }

	public void setPC(int val) { pc = val; }
	public void setSP(int val) { sp = val; }
	public void setVP(int val) { vp = val; }

	public long getClkCnt() {
		return clkCnt;
	}

	public int getExceptReason() {
		return this.exceptReason;
	}

	public void setException(int val) {
		intExcept = true;
		exceptReason = val;
	}

	public Cache getCache() {
		return cache;
	}

	public int getCacheCost() {
		return this.cacheCost;
	}
}
