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

package com.jopdesign.sys;

import com.jopdesign.io.IOFactory;
import com.jopdesign.io.SysDevice;


//
//	I don't like to make JVMHelp public, but I need it in java.io.PrintStream
//
// class JVMHelp {
public class JVMHelp {

	// don't use static initializers <clinit> in this class as some
	// methods depend on the order.
	static Runnable ih[][];
	static Runnable dh;
	
	// Cannot be used here as <clinit> of the factory depends on this
	// class for the helper method. Would result in a cyclic dependency
	// of <clinit>.
//	static SysDevice sys = IOFactory.getFactory().getSysDevice();
	static SysDevice sys;
	
	static StackOverflowError SOError;
	static NullPointerException NPExc;
	static ArrayIndexOutOfBoundsException ABExc;
	static ArithmeticException ArithExc;
	static ClassCastException CCExc;
	static ArrayStoreException ASExc;

	/**
	 * Class-info addresses of the two interfaces every array implements.
	 *
	 * Arrays have no class struct and therefore no interface table, so
	 * `(Cloneable) someArray` cannot be answered by the ordinary bit-table
	 * check. JOPizer emits these into the special-pointer block at link time;
	 * 0 means the interface was not linked into the image, in which case no
	 * cast to it can appear either. This is what HotSpot expresses by having
	 * ArrayKlass declare Cloneable and Serializable as its interfaces.
	 */
	static int cloneableAddr;
	static int serializableAddr;
	static IllegalMonitorStateException IMSExc;
	
	static RetryException RetryExc;

	//
	// DON'T change order of first functions!!!
	//	interrupt gets called from jvm.asm
	//

	/**
	 * Dispatch an interrupt to the handler according to the core
	 * and the interrupt number. Interrupt 0 is the scheduler.
	 */
	static void interrupt() {
		
		// the clean way
		// ih[sys.cpuId][sys.intNr].run();
		// a little bit faster
		ih[Native.rd(Const.IO_CPU_ID)][Native.rd(Const.IO_INTNR)].run();
		// Enable interrupts again - we could have invoked a dummy handler
		Native.wr(1, Const.IO_INT_ENA);
//		wr('!');
//		wr('0'+nr);
	}


	public static void nullPoint() {

		throw again(NPExc);
	}

	// this is used for arrays of longs
	public static void arrayBound() {

		throw again(ABExc);
	}

	public static void monitorState() {

		throw again(IMSExc);
	}
	
	static int saved_sp;
	/**
	 * Invoked on a hardware generated exception.
	 */
	/** The StackOverflowError handler's depth above the overflow point, in
	 *  words: measured 2026-12-07 at 47 (status item 198); StackDepthTest
	 *  holds every default margin to it. */
	static final int SPOV_HANDLER_WORDS = 47;

	/**
	 * The BOOT frame's base: the frame Startup.boot() was invoked into, which
	 * holds the microcode's boot context, not a Java caller's. A frame walk
	 * (f_athrow, trace) stops above it. Written by Startup.boot() first thing.
	 *
	 * It was the constant STACK_OFF + 5, right only while the Java stack
	 * started at STACK_OFF. It starts two words higher -- A and B hold the top
	 * two words, so the microcode's `stsp` of STACK_OFF leaves the Java SP at
	 * STACK_OFF + 2 -- and the boot frame sat at 70, ABOVE the bound: an
	 * exception unwound to the bottom read the boot context as a method and
	 * its exception table, and in JopSim "found" a handler there and jumped
	 * wild (status item 198).
	 */
	static int stackBottomFp;

	/** f_athrow's uncaught report, kept in statics so it can run after SP has
	 *  moved to the bottom of the stack (status item 198). */
	static Throwable uncaught;
	static int uncaughtSp;


	static void except() {
		saved_sp = Native.getSP();
		// STACK OVERFLOW -- status items 185, 198. The handler (this method,
		// handleException, f_athrow's frame walk) needs SPOV_HANDLER_WORDS above
		// the overflow point, and the overflow can be taken one invoke's jump
		// (31 locals + 5 frame words) past the threshold. Where the margin above
		// the threshold holds both -- the stack cache's headroom, and since item
		// 198 the 96 words a 512-word or larger stack keeps -- the handler runs
		// on top of the overflowed stack and the error is caught like any other.
		// Where it does not (stack=256's 16 words, a stated stack=512/16), SP
		// drops to STACK_OFF so the "Uncaught exception: StackOverflowError"
		// report can run, and the program ends there: the drop overwrites the
		// oldest frames, so f_athrow's unwind cannot reach a handler.
		if (Const.STACK_CACHE == 0
				&& Const.STACK_SIZE - 1 - Const.STACK_LIMIT < SPOV_HANDLER_WORDS + 36 + 2
				&& Native.rdMem(Const.IO_EXCPT)==Const.EXC_SPOV) {
			Native.setSP(Const.STACK_OFF);
		}
		handleException();
	}
	
	static void noim() {

		int i;
		wr('n');
		wr('i');
		wr(' ');
		i = Native.getSP();					// sp of noim();
		int sp = Native.rdIntMem(i-4);		// sp of calling function
		int pc = Native.rdIntMem(sp-3)-1;	// one to high
		i = Native.rdIntMem(sp);			// mp
wrSmall(i);
wr(' ');
		int start = Native.rdMem(i)>>>10;
wrSmall(start);
wr(' ');
wrByte(pc);
wr(' ');

		int val = Native.rdMem(start+(pc>>2));
		for (i=(pc&0x03); i<3; ++i) val >>= 8;
		val &= 0xff;
		wrByte(val);

		// Report and park WITHOUT holding a lock.
		//
		// This used to be `Object o = new Object(); synchronized (o) { ...
		// trace(sp); for (;;); }`. On one core that is only a clumsy way to
		// disable interrupts. On SMP it is fatal, for exactly the reason
		// Startup.exit() was: `synchronized` takes the GLOBAL lock under
		// CmpSync, CmpSync halts every non-owner for as long as it is held
		// (CmpSync.scala:141-147), and this block never releases — so one core
		// hitting an unimplemented bytecode freezes the entire cluster. It is
		// worse than exit() was, because it allocates first: `new Object()` on
		// a machine that has just executed a wild bytecode can re-enter the
		// collector, and the printing that follows runs for a long time with
		// every other core stopped.
		//
		// Disabling interrupts directly is all the monitor was buying.
		Native.wr(0, Const.IO_INT_ENA);

		System.out.println();
		System.out.print("JOP: bytecode ");
		System.out.print(val);
		System.out.println(" not implemented");

		trace(sp);

		for (;;);
	}

	static void handleException() {
		
		if (Const.USE_RTTM) {
			// abort transaction to avoid invoking f_athrow() twice
			Native.wrMem(Const.TM_ABORTED, Const.MEM_TM_MAGIC);
		}
		
		int i;
		i = Native.rdMem(Const.IO_EXCPT);
		if (i==Const.EXC_SPOV) {
			throw SOError;		// not renewed: there is hardly any stack left
		} else if (i==Const.EXC_NP) {
			throw again(NPExc);
		} else if (i==Const.EXC_AB) {
			throw again(ABExc);
		} else if (i==Const.EXC_MON) {
			throw again(IMSExc);
		}

		// A code nothing defines (status item 192): this used to park in a
		// silent for (;;). Say which, then park as noim does.
		Native.wr(0, Const.IO_INT_ENA);
		System.out.println();
		System.out.print("JOP: unknown exception code ");
		System.out.println(i);
		for (;;);
	}

	/**
	 * Create interrupt handler and preallocated exceptions 
	 * in a static method instead of <clinit>.
	 * Jikes puts <clinit> as first methods into the table (instead of
	 * interrupt()), javac as last method. 
	 * 
	 * We could use HWO here.
	 */
	static void init() {
		ih = new Runnable[Native.rdMem(Const.IO_CPUCNT)][Const.NUM_INTERRUPTS];
		dh = new DummyHandler();
		for (int core=0; core<Native.rdMem(Const.IO_CPUCNT); ++core) {
			for (int var=0; var<Const.NUM_INTERRUPTS; ++var) {
				JVMHelp.addInterruptHandler(core, var, dh);
			}								
		}	
		
		sys = IOFactory.getFactory().getSysDevice();

		SOError = new StackOverflowError();
		NPExc = new NullPointerException();
		ABExc = new ArrayIndexOutOfBoundsException();
		ArithExc = new ArithmeticException("/ by zero");
		CCExc = new ClassCastException();
		ASExc = new ArrayStoreException();

		// The special-pointer block's slots are Const.SPECIAL_* (status item 138).
		int special = Native.rdMem(Const.IMAGE_SPECIAL);
		cloneableAddr = Native.rdMem(special + Const.SPECIAL_CLONEABLE);
		serializableAddr = Native.rdMem(special + Const.SPECIAL_SERIALIZABLE);
		IMSExc = new IllegalMonitorStateException();

		RetryExc = RetryException.instance;

	}


	/** Deepest stack trace printed. A real JOP stack is nowhere near this. */
	static final int MAX_TRACE_FRAMES = 64;

	static void trace(int sp) {

		int fp, mp, vp, pc, addr, loc, args;
		int val;

//		for (int i=0; i<1024; ++i) {
//			wrSmall(i);
//			wrSmall(Native.rdIntMem(i));
//			wr('\n');
//		}
		wr("saved sp=");
		wrSmall(sp);
		wr('\n');

		fp = sp-4;		// first frame point is easy, since last sp points to the end of the frame

		wr("  mp     pc     fp");
		wr('\n');
		

		// BOUNDED. This walk is only ever reached when something has already
		// gone wrong, so `sp` and every frame it chains through are exactly the
		// values least worth trusting. `fp = vp+args+loc` is derived from memory
		// the fault may have corrupted, and nothing here forced it to decrease:
		// a garbage frame that computes an fp above the threshold, or one that
		// simply repeats, spun this loop forever. On SMP that is fatal, because
		// the caller reaches this after an unimplemented bytecode and the whole
		// cluster is waiting on it.
		//
		// Two guards, both cheap: a frame cap, and the invariant a real stack
		// already has — frames go DOWN. Either one firing says the trace is
		// untrustworthy from that point, so say so rather than print more.
		int frames = 0;
		while (fp>stackBottomFp && frames<MAX_TRACE_FRAMES) {
			++frames;
			mp = Native.rdIntMem(fp+4);
			vp = Native.rdIntMem(fp+2);
			pc = Native.rdIntMem(fp+1);
			val = Native.rdMem(mp);
			addr = val>>>10;			// address of callee

			wrSmall(mp);
//			wrSmall(addr);
			wrSmall(pc);
			wrSmall(fp);
			wr('\n');

			val = Native.rdMem(mp+1);	// cp, locals, args
			args = val & 0x1f;
			loc = (val>>>5) & 0x1f;
			int next = vp+args+loc;		// new fp can be calc. with vp and count of local vars
			if (next>=fp) {				// not a stack any more
				wr("  (frame chain does not descend - trace truncated)");
				wr('\n');
				break;
			}
			fp = next;
		}
		if (frames>=MAX_TRACE_FRAMES) {
			wr("  (frame limit reached - trace truncated)");
			wr('\n');
		}
		wr('\n');
	}

	/**
	 * Install a handle in two static fields for a hardware object
	 * @param o a 'real' instance of the HW object for the class reference
	 * @param address IO address of the hardware device
	 * @param idx index of the static fields
	 * @param cp address of constant pool of the factory class
	 * @return reference to the HW object
	 */
	// A hardware object's handle is a whole handle, Const.HANDLE_SIZE words,
	// in the static int fields of the class whose constant pool is cp, the
	// idx-th of them -- the class reserves idx+1 handles as its FIRST static
	// ints (status item 212). Every word is written here: the type word is read
	// by checkcast, and the others by the GC. Before, only the address and the
	// method table were, two words apart, so a handle's other six words were
	// whatever statics followed -- correct only while those happened to be 0.
	public static Object makeHWObject(Object o, int address, int idx, int cp) {
		int ref = Native.toInt(o);
		int pcl = Native.rdMem(ref+Const.HANDLE_MTAB_ALEN);
		int p = hwHandle(idx, cp);
		Native.wrMem(address, p+Const.HANDLE_PTR);
		Native.wrMem(pcl, p+Const.HANDLE_MTAB_ALEN);
		Native.wrMem(GC.IS_OBJ, p+Const.HANDLE_TYPE);
		return Native.toObject(p);
	}

	public static int[] makeHWArray(int len, int address, int idx, int cp) {
		int p = hwHandle(idx, cp);
		Native.wrMem(address, p+Const.HANDLE_PTR);
		Native.wrMem(len, p+Const.HANDLE_MTAB_ALEN);
		Native.wrMem(10, p+Const.HANDLE_TYPE);		// T_INT, as GC.newArray writes it
		return Native.toIntArray(p);
	}

	/** The idx-th handle in the statics of cp's class, every word cleared. */
	private static int hwHandle(int idx, int cp) {
		int p = Native.rdMem(cp+Const.CP_CLASS);		// the factory's class struct
		p = Native.rdMem(p+Const.CLASS_STATICS);		// its static primitive fields
		p += idx*Const.HANDLE_SIZE;
		for (int i = 0; i < Const.HANDLE_SIZE; ++i) {
			Native.wrMem(0, p+i);
		}
		return p;
	}
	
	/**
	 * Add a Runnable as a first level interrupt handler.
	 * Use the current core.
	 * @param nr interrupt number
	 * @param r Runnable the represents the interrupt handler
	 */
	public static void addInterruptHandler(int nr, Runnable r) {
		addInterruptHandler(Native.rdMem(Const.IO_CPU_ID), nr, r);
	}
	/**
	 * Add a Runnable as first level interrupt handler for an individual core.
	 * @param core
	 * @param nr
	 * @param r
	 */
	public static void addInterruptHandler(int core, int nr, Runnable r) {
		if (nr>=0 && nr<ih[core].length) {
			ih[core][nr] = r;
		}
	}
	/**
	 * Remove the interrupt handler
	 * @param nr interrupt number
	 */
	public static void removeInterruptHandler(int nr) {
		removeInterruptHandler(Native.rdMem(Const.IO_CPU_ID), nr);

	}
	
	/**
	 * Remove the interrupt handler
	 * @param nr interrupt number
	 */
	public static void removeInterruptHandler(int core, int nr) {
		if (nr>=0 && nr<ih[core].length) {
			ih[core][nr] = dh;
		}
	}

	static void wrByte(int i) {

		wr('0'+i/100);
		wr('0'+i/10%10);
		wr('0'+i%10);
		wr(' ');
	}

	static void wrSmall(int i) {

		wr('0'+i/100000%10);
		wr('0'+i/10000%10);
		wr('0'+i/1000%10);
		wr('0'+i/100%10);
		wr('0'+i/10%10);
		wr('0'+i%10);
		wr(' ');
	}


	public static void wr(int c) {
		// busy wait on free tx buffer
		while ((Native.rd(Const.IO_UART_STATUS) & 1) == 0) {
		}
		Native.wr(c, Const.IO_UART_DATA);
	}
	
	public static void wr(String s) {
		int i = s.length();
		for (int j = 0; j < i; ++j) {
			wr(s.charAt(j));
		}
	}

	private static final int MAX_TMP = 32;
	private static int[] tmp;			// a generic buffer

	static void intVal(int val) {

		// tmp is used before clazzinit runs
		if (tmp==null) tmp = new int[MAX_TMP];
		int i;
		if (val<0) {
			wr('-');
			val = -val;
		}
		for (i=0; i<MAX_TMP-1; ++i) {
			tmp[i] = (val%10)+'0';
			val /= 10;
			if (val==0) break;
		}
		for (val=i; val>=0; --val) {
			wr(tmp[val]);
		}
		wr(' ');
	}
	
//	public static void scopeCheck(int ref, int val) {		
//
//		/** val has to be in a longer lived memory region than ref. This means that val can be in: 
//		 * 
//		 *   1. Immortal or Mission memory.
//		 *   2. A scope with a level smaller than the level of ref. (i.e. ref is in a deeper nested
//		 *   	scope than val).
//		 * 
//		 */
//
//		int ref_level; 
//		int val_level; 
//	
//		if (Config.ADD_REF_INFO) {
//			ref_level = (ref & 0x3E000000) >>> 25;
//			val_level = (val & 0x3E000000) >>> 25;
//			
//		} else {
//			ref_level = Native.rdMem(ref + GC.OFF_SCOPE_LEVEL);
//			val_level = Native.rdMem(val + GC.OFF_SCOPE_LEVEL);
//		}
//			
//		if (val_level == 0){
//			if (ref_level != 0) { // ref is in scoped memory
//				GC.log("Illegal Assignment Exception: Shorter lived object references longer lived object!");
//			}
//		} else { //val is in scope
//			if (ref_level != 0){ // ref is in scope
//				if (ref_level > val_level) { // ref is deeper nested than val
//					GC.log("Illegal Assignment Exception: Scope level missmatch");
//				}
//			}
//		}
//	}

	/**
	 * Largest `multianewarray` dimension count accepted.
	 *
	 * The JVM spec allows 255. {@link #multiNew} recurses once per level, and a
	 * runaway nest would overflow JOP's stack part-way through allocating —
	 * leaving a partially built structure behind, which is a far worse failure
	 * than a clean refusal. Real code does not go past 3 or 4.
	 */
	static final int MAX_ARRAY_DIM = 8;

	/** Array descriptor layout: (dim << 24) | elem. See GC.OFF_ELEM. */
	static final int ARRAY_DIM_SHIFT = 24;
	static final int ARRAY_ELEM_MASK = 0x00ffffff;

	/** Primitive element codes occupy 4..11; class addresses are always >= 16. */
	static boolean isPrimElem(int elem) {
		return elem >= 4 && elem <= 11;
	}

	/**
	 * Allocate an array and record its descriptor.
	 *
	 * The descriptor is written after `GC.newArray` rather than threaded
	 * through it: nothing allocates in between, so no collection can observe
	 * the half-initialised handle, and the GC's allocation paths (three
	 * branches for scopes, generational and classic) stay untouched.
	 */
	static int newArrayDesc(int count, int gcType, int desc) {
		int ref = GC.newArray(count, gcType);
		Native.wrMem(desc, ref + GC.OFF_ELEM);
		return ref;
	}

	/**
	 * Build one level of a `multianewarray` nest, recursing into the rest.
	 *
	 * Levels are numbered from the outside. A level's own dimensionality is
	 * `descDim - level`, which is NOT the same as how many levels are being
	 * allocated: `new int[a][b][]` is `multianewarray [[[I 2`, so the type is
	 * 3-D but only two levels get built and the innermost allocated level is
	 * still a reference array.
	 *
	 * Only a level whose own dimensionality is 1 carries the element type;
	 * every level above it is a reference array. Getting that wrong at two
	 * levels was `78cc968` — inner arrays typed `IS_OBJ`, so the collector
	 * could neither size them nor scan their elements.
	 *
	 * `Native.rdMem(arr)` is re-read on every iteration on purpose: allocating
	 * the inner array can trigger a GC, which relocates `arr`'s data. The handle
	 * itself does not move, so holding `arr` across the call is safe, and the
	 * conservative stack scan finds both it and the partially built nest.
	 *
	 * Lives here rather than in JVM.java because that class's method order is
	 * the bytecode dispatch table — see `arrayCastOk`.
	 *
	 * @param level     0 for the outermost dimension
	 * @param allocDims how many levels to actually allocate
	 * @param descDim   dimensionality of the whole array type
	 * @param elem      innermost element: primitive code or class address
	 * @param sp        stack pointer such that counts are at sp+1 .. sp+allocDims
	 */
	static int multiNew(int level, int allocDims, int descDim, int elem, int sp) {
		int cnt = Native.rdIntMem(sp + 1 + level);
		int dimHere = descDim - level;
		int desc = (dimHere << ARRAY_DIM_SHIFT) | elem;
		// A level is only "the element level" when its own dimensionality is 1.
		int gcType = GC.IS_REFARR;
		if (dimHere == 1 && isPrimElem(elem)) {
			gcType = elem;
		}
		if (level == allocDims - 1) {
			return newArrayDesc(cnt, gcType, desc);
		}
		int arr = newArrayDesc(cnt, GC.IS_REFARR, desc);
		for (int i = 0; i < cnt; ++i) {
			int inner = multiNew(level + 1, allocDims, descDim, elem, sp);
			synchronized (GC.mutex) {
				Native.wrMem(inner, Native.rdMem(arr) + i);
			}
		}
		return arr;
	}

	// NOTE: this lives here and NOT in JVM.java. JOPizer emits JVM's method
	// table as the bytecode dispatch table ("pointer to first non Object method
	// struct of class JVM"), so handlers are indexed by POSITION. Adding a
	// helper anywhere in that class shifts every bytecode after it; the symptom
	// is a bogus "bytecode NNN not implemented" at boot, which is how this was
	// found.
	/**
	 * checkcast/instanceof where either side is an array.
	 *
	 * Arrays have no method table — `OFF_MTAB_ALEN` holds the array LENGTH — so
	 * the superclass walk in `f_checkcast`/`f_instanceof` would compute
	 * `length - CLASS_HEADR` and chase pointers through arbitrary memory. This
	 * screens both directions first.
	 *
	 * Both sides now carry a full array descriptor, `(dim << 24) | elem`: the
	 * target from the constant pool, the source from `GC.OFF_ELEM`. That is the
	 * same information HotSpot keeps in an `ObjArrayKlass` (`_element_klass`
	 * plus `_dimension`), so the check is the ordinary one, arrayAssignable.
	 *
	 * Remaining imprecision, deliberate:
	 * <ul>
	 * <li>A source descriptor of 0 means none was recorded. Hardware objects
	 *     from `makeHWArray` are two-word fake handles that never had one, so a
	 *     0 is treated as "undecidable" and accepted rather than rejected —
	 *     rejecting would break working code for a case we cannot see.</li>
	 * <li>An element class that did not get linked into the image resolves to
	 *     0, and no instance of it can exist, so a 0 target element only
	 *     matches a 0 source element.</li>
	 * </ul>
	 *
	 * @param objref the source handle
	 * @param type   its OFF_TYPE
	 * @param cons   the constant-pool value for the target type
	 */
	static boolean arrayCastOk(int objref, int type, int cons) {

		int tDim = cons >>> ARRAY_DIM_SHIFT;

		if (tDim == 0) {
			// Target is a class or interface, source is an array (the caller
			// only sends us objects when the target is an array).
			if (type == GC.IS_OBJ) {
				return false;
			}
			if (cons == 0) {
				return false;          // unresolvable target
			}
			int sup = Native.rdMem(cons + Const.CLASS_SUPER);
			if (sup == 0) {
				return true;           // java.lang.Object
			}
			if (sup < 0) {
				// An interface. Arrays implement exactly Cloneable and
				// Serializable; their addresses come from the special-pointer
				// block because an array has no interface table of its own.
				return cons == cloneableAddr || cons == serializableAddr;
			}
			return false;              // any other class
		}

		// Target is an array type.
		if (type == GC.IS_OBJ) {
			return false;              // a plain object is never an array
		}
		int srcDesc = Native.rdMem(objref + GC.OFF_ELEM);
		if (srcDesc == 0) {
			return true;               // undecidable — see above
		}
		return arrayAssignable(srcDesc, cons);
	}

	/**
	 * May `value` be stored into reference array `ref`?
	 *
	 * The JVM spec requires `aastore` to throw `ArrayStoreException` when the
	 * value is not assignable to the array's element type — array covariance
	 * means `Object[] o = new Foo[1]; o[0] = new Bar();` type-checks at compile
	 * time and must fail at run time. JOP could not check it at all until the
	 * element class was recorded (item 26).
	 *
	 * The caller handles the common case inline; this is the slow path, so it
	 * is written for clarity rather than to avoid its own call.
	 */
	static boolean arrayStoreOk(int ref, int value) {
		int desc = Native.rdMem(ref + GC.OFF_ELEM);
		if (desc == 0) {
			return true;               // no descriptor recorded — undecidable
		}
		int dim = desc >>> ARRAY_DIM_SHIFT;
		int elem = desc & ARRAY_ELEM_MASK;
		if (elem == 0 || dim == 0) {
			return true;               // element class not linked in
		}
		int vType = Native.rdMem(value + GC.OFF_TYPE);

		if (dim == 1) {
			if (isPrimElem(elem)) {
				return false;          // a primitive array cannot hold refs
			}
			// Storing into Object[] always succeeds — including storing an
			// array, which is why this is checked before the IS_OBJ test.
			// Object is the one class whose CLASS_SUPER is 0.
			int sup = Native.rdMem(elem + Const.CLASS_SUPER);
			if (sup == 0) {
				return true;
			}
			if (vType != GC.IS_OBJ) {
				// An array is not a Foo, but of these two interfaces.
				return elem == cloneableAddr || elem == serializableAddr;
			}
			return classAssignable(
				Native.rdMem(value + GC.OFF_MTAB_ALEN) - Const.CLASS_HEADR, elem);
		}

		// Element type is itself an array, of (dim-1, elem).
		if (vType == GC.IS_OBJ) {
			return false;
		}
		int vDesc = Native.rdMem(value + GC.OFF_ELEM);
		if (vDesc == 0) {
			return true;               // undecidable
		}
		return arrayAssignable(vDesc, desc - (1 << ARRAY_DIM_SHIFT));
	}

	/**
	 * Is an instance of class `sub` assignable to `target`?
	 *
	 * Both are class-info addresses (`classRefAddress`, which is the same thing
	 * `f_checkcast` computes as `mtab - CLASS_HEADR`). Mirrors that method: a
	 * negative `CLASS_SUPER` marks an interface and is tested through the
	 * interface bit table, otherwise walk the superclass chain.
	 */
	public static boolean classAssignable(int sub, int target) {
		int ifidx = Native.rdMem(target + Const.CLASS_SUPER);
		if (ifidx < 0) {
			int iftab = Native.rdMem(sub + Const.CLASS_IFTAB);
			if (iftab == 0) {
				return false;
			}
			int i = Native.rdMem(iftab - ((-ifidx + 31) >>> 5));
			return ((i >>> (~ifidx & 0x1f)) & 1) != 0;
		}
		int p = sub;
		for (;;) {
			// always check this bound with TypeGraphTool!
			if (p == target) { // @WCA loop <= 5
				return true;
			}
			p = Native.rdMem(p + Const.CLASS_SUPER);
			if (p <= 0) {
				return false;          // 0 = past Object, negative = interface
			}
		}
	}

	// f_athrow's uncaught report (status item 198). AT THE END OF THE CLASS ON
	// PURPOSE: sys_int and sys_exc invoke JVMHelp's methods by POSITION
	// (interrupt() at jjhp+0, except() at jjhp+8), so a method added above
	// them moves the target -- exceptions landed here when it was.
	static void reportUncaught() {
		reportUncaught(uncaught, uncaughtSp);
	}

	static void reportUncaught(Throwable t, int sp) {
		wr("Uncaught exception: ");
		// Its name straight from the image, for there may be no memory left for a String.
		int text = Native.rdMem(structOf(t) + Const.CLASS_TEXT), n = Native.rdMem(text);
		for (int i = 0; i < n; ++i) wr((char) (Native.rdMem(text + 1 + (i >> 1)) >>> ((i & 1) << 4)));
		String s = t.getMessage();
		if (s!=null) {
			wr(": ");
			wr(s);
		}
		wr("\n");
		trace(sp);
		System.exit(1);
	}

	/**
	 * A new array of n elements, of the same type as this one: what Java's library asks
	 * reflection for. For Object.clone and Arrays.copyOf (status item 224). At the end of
	 * the class for the reason above.
	 */
	public static Object newArrayLike(Object array, int n) {
		int ref = Native.toInt(array);
		return Native.toObject(newArrayDesc(n, Native.rdMem(ref + GC.OFF_TYPE), Native.rdMem(ref + GC.OFF_ELEM)));
	}

	/** The Class object of a class struct, which must be one that has it. */
	public static Object classObject(int struct) {
		return Native.toObject(struct + Const.CLASS_OBJECT);
	}

	/**
	 * The Class object of an object that is no array: getClass(). If the program calls
	 * this, the linker gives EVERY class a Class object (FindUsedConstants), some 30 words
	 * each, so nothing but ArrayCalls.getClass may. The inliner takes nothing from this
	 * package, so the call is there to be seen.
	 */
	public static Object classOf(Object o) {
		return classObject(structOf(o));
	}

	/** One of the machine's own exceptions, to be thrown once more: see LangAccess. */
	static <T extends Throwable> T again(T t) {
		if (LangAccess.access != null) LangAccess.access.renew(t);
		return t;
	}

	/** The same of a Throwable: only the classes of exceptions get an object for it. */
	public static Object classOfThrowable(Throwable t) {
		return classObject(structOf(t));
	}

	/** The class struct of an object that is no array. */
	public static int structOf(Object o) {
		return Native.rdMem(Native.toInt(o) + GC.OFF_MTAB_ALEN) - Const.CLASS_HEADR;
	}

	/** The body of a method that the linker found unreachable, with -Djop.unused=trap. */
	static void unreached() {
		wr("UNREACHED METHOD CALLED\n");
		trace(Native.getSP());
		System.exit(1);
	}

	/** instanceof, for a class struct or an array descriptor known only at run time. */
	public static boolean instanceOf(Object o, int type) {
		return JVM.f_instanceof(Native.toInt(o), type) != 0;
	}

	/** A new array of n elements of this class, for java.lang.reflect.Array. */
	public static Object newArrayOf(Class<?> element, int n) {
		int d = LangAccess.access.descriptor(element);
		return Native.toObject(d < 16 ? JVM.f_newarray(n, d) : JVM.f_anewarray(n, d));
	}

	/**
	 * Whether an array type is assignable to another, by their descriptors. One with more
	 * dimensions is an array of arrays, and those are Objects, Cloneable and Serializable:
	 * int[][] is an Object[] (status item 224; the dimensions had to be equal until then).
	 */
	static boolean arrayAssignable(int from, int to) {
		if (from == to) return true;
		int more = (from >>> ARRAY_DIM_SHIFT) - (to >>> ARRAY_DIM_SHIFT);
		int fromElem = from & ARRAY_ELEM_MASK, toElem = to & ARRAY_ELEM_MASK;
		// Primitive element types must match exactly; there is no widening.
		if (more < 0 || toElem == 0 || isPrimElem(toElem)) return false;
		boolean object = Native.rdMem(toElem + Const.CLASS_SUPER) == 0;
		if (more > 0) return object || toElem == cloneableAddr || toElem == serializableAddr;
		// An interface has no superclass, but what is of it is an Object.
		return fromElem != 0 && !isPrimElem(fromElem) && (object || classAssignable(fromElem, toElem));
	}

	/** Whether two arrays are of one type, as their getClass() would tell. */
	public static boolean alike(Object a, Object b) {
		return Native.rdMem(Native.toInt(a) + GC.OFF_ELEM) == Native.rdMem(Native.toInt(b) + GC.OFF_ELEM);
	}
}

class DummyHandler implements Runnable {

	public void run() {
		// do nothing
	}
	

}