// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.io.InputStream;
import java.io.PrintStream;

import com.jopdesign.io.JOPInputStream;
import com.jopdesign.io.JOPOutputStream;
import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;
import com.jopdesign.sys.Startup;

import java.util.Properties;

public class System {
	
	// Java has these final too, and changes them behind the compiler's back.
	public static InputStream in = new JOPInputStream();
	public static PrintStream out = new PrintStream(new JOPOutputStream());
	public static PrintStream err = out;

	private System() {
	}

	public static void setIn(InputStream in) {
		System.in = in;
	}

	public static void setOut(PrintStream out) {
		System.out = out;
	}

	public static void setErr(PrintStream err) {
		System.err = err;
	}
	
	// The handle's length word, from the one definition (jop.memory.HandleLayout
	// via Const). This was a DISCONNECTED copy, `= 1`, read below as
	// `/*GC.*/OFF_MTAB_ALEN`: change the layout and arraycopy took the wrong
	// word as its length -- a silent overrun (status item 119).
	public static final int OFF_MTAB_ALEN = com.jopdesign.sys.Const.HANDLE_MTAB_ALEN;
	
	public static void exit(int i) {
		Startup.exit();
	}

	public static void arraycopy(Object src, int srcOffset, Object dst, int dstOffset, int length) {

		long srcEnd, dstEnd;

		if ((src == null) || (dst == null)) {
			throw new NullPointerException();
		}

		srcEnd = length + srcOffset;
		dstEnd = length + dstOffset;

		int srcHandle = Native.toInt(src);
		int dstHandle = Native.toInt(dst);

		// the type field from the handle - see GC.java
//		int src_type = Native.rdMem(srcHandle + GC.OFF_TYPE);
//		int dst_type = Native.rdMem(dstHandle + GC.OFF_TYPE);
//
//		// 0 means it's a plain object
//		if (src_type == 0 || dst_type == 0) {
//			throw new ArrayStoreException();
//		}
//		// should be the same, right?
//		if (src_type != dst_type) {
//			throw new ArrayStoreException();
//		}
		// TODO: should we check the object types?

		// The length lives in the handle, and handles never move.
		int srcLen = Native.rdMem(srcHandle + /*GC.*/OFF_MTAB_ALEN);
		int dstLen = Native.rdMem(dstHandle + /*GC.*/OFF_MTAB_ALEN);
		if ((srcOffset < 0) || (dstOffset < 0) || (length < 0) || (srcEnd > srcLen) || (dstEnd > dstLen))
			throw new IndexOutOfBoundsException();

		// A long[] or double[] element is TWO words (GC.newArray), but the
		// handle's length, and so the bounds above, count elements. Everything
		// below works in WORDS: scale the offsets and the length -- status item
		// 194; it used to copy half the words from the wrong place.
		// Both handles must say so. A string constant's char[] handle
		// (JOPizer's StringInfo) has its first character where OFF_TYPE is, so
		// one handle alone could read as 7 or 11; a legal long/double copy has
		// the same type at both ends.
		// Two types that differ may still fit: status item 224. A constant's char[]
		// never comes here, String copies from it by itself.
		int from = Native.rdMem(srcHandle + GC.OFF_ELEM), to = Native.rdMem(dstHandle + GC.OFF_ELEM);
		int fit = from == to && from != 0 ? length : storable(src, srcOffset, length, from, to);
		if (fit < length) {
			if (fit > 0) arraycopy(src, srcOffset, dst, dstOffset, fit);
			throw new ArrayStoreException();
		}
		int srcType = Native.rdMem(srcHandle + GC.OFF_TYPE);
		if (srcType == Native.rdMem(dstHandle + GC.OFF_TYPE)
				&& (srcType == T_LONG || srcType == T_DOUBLE)) {
			srcOffset <<= 1;
			dstOffset <<= 1;
			length <<= 1;
		}

		copyWords(srcHandle, srcOffset, dstHandle, dstOffset, length, src == dst && srcOffset < dstOffset);
	}

	private static void copyWords(int srcHandle, int srcOffset, int dstHandle, int dstOffset, int length, boolean backward) {
		// THE DATA DOES MOVE -- status item 182. A collection promotes or
		// compacts arrays, and a core halts for one at any bytecode boundary
		// (another core's collection, or another thread's after a preemption).
		// Reading the data pointers once and copying across many bytecodes
		// left the rest of the copy reading and writing the DEAD copy.
		//
		// So copy in chunks, each under GC.mutex with the pointers re-read:
		// every collector runs holding the mutex, and holding it also keeps
		// interrupts (so preemption) off on this core. Chunked so a long copy
		// neither stalls other cores' allocations nor holds interrupts off for
		// its whole length. Before GC.init there is no mutex and nothing runs
		// concurrently.
		Object mutex = GC.getMutex();
		int done = 0;
		// In words: an even length and an even COPY_CHUNK put every chunk
		// boundary, either direction, between two elements, not inside one.
		while (done < length) {
			int n = length - done;
			if (n > COPY_CHUNK) n = COPY_CHUNK;
			// Backward copies take chunks from the top down, so an overlapping
			// move never reads an element it has already overwritten.
			int at = backward ? length - done - n : done;
			if (mutex != null) {
				synchronized (mutex) {
					copyChunk(srcHandle, srcOffset + at, dstHandle, dstOffset + at, n, backward);
				}
			} else {
				copyChunk(srcHandle, srcOffset + at, dstHandle, dstOffset + at, n, backward);
			}
			done += n;
		}
		// Invalidate array cache (A$): wrMem bypasses A$, so any
		// cached entries for the destination array are now stale.
		Native.invalidate();
	}

	/** Another object of the same class with the same fields: Object.clone. */
	static Object copy(Object o) {
		int struct = JVMHelp.structOf(o), to = GC.newObject(struct);
		copyWords(Native.toInt(o), 0, to, 0, Native.rdMem(struct + Const.CLASS_SIZE), false);
		return Native.toObject(to);
	}

	/**
	 * How many of these elements an array of another type can hold, up to the first that it
	 * cannot. By the arrays' descriptors: (dimensions << 24) | element, where an element
	 * below 16 is a primitive one and 0 is of an object that is no array.
	 */
	private static int storable(Object src, int from, int n, int srcDesc, int dstDesc) {
		boolean references = dstDesc >>> 25 != 0 || dstDesc >>> 24 == 1 && (dstDesc & 0xffffff) >= 16;
		if (!references || !(src instanceof Object[])) throw new ArrayStoreException();
		int element = dstDesc - (1 << 24);
		// An Object[] holds anything.
		if (element >>> 24 == 0 && Native.rdMem(element + Const.CLASS_SUPER) == 0) return n;
		Object[] s = (Object[]) src;
		for (int i = 0; i < n; ++i) {
			if (s[from + i] != null && !JVMHelp.instanceOf(s[from + i], element)) return i;
		}
		return n;
	}

	private static int lastMicros, wraps;

	/** The board counts microseconds in 32 bits, which last 71 minutes: a program that
	 *  asks less often than that loses some. */
	private static synchronized long micros() {
		int now = Native.rd(Const.IO_US_CNT);
		if (now + 0x80000000 < lastMicros + 0x80000000) ++wraps;
		lastMicros = now;
		return (long) wraps << 32 | now & 0xffffffffL;
	}

	public static long nanoTime() {
		return micros() * 1000;
	}

	/** Since the board began: it does not know the date. */
	public static long currentTimeMillis() {
		return micros() / 1000;
	}

	public static int identityHashCode(Object x) {
		return x == null ? 0 : Native.toInt(x);
	}

	public static String lineSeparator() {
		return "\n";
	}

	/** Once a program has asked for all, or changed one. */
	private static Properties properties;

	private static final String[] KEYS = { "java.version", "java.specification.version", "java.vm.name", "os.name", "os.arch",
		"line.separator", "file.separator", "path.separator", "file.encoding" };

	public static synchronized Properties getProperties() {
		if (properties == null) {
			Properties p = new Properties();
			for (String k : KEYS) p.setProperty(k, given(k));
			properties = p;
		}
		return properties;
	}

	/** Those that say something of JOP too, and what the program has set. */
	public static String getProperty(String key) {
		if (key.isEmpty()) throw new IllegalArgumentException("key can't be empty");
		return properties != null ? properties.getProperty(key) : given(key);
	}

	public static String setProperty(String key, String value) {
		if (key.isEmpty()) throw new IllegalArgumentException("key can't be empty");
		return (String) getProperties().setProperty(key, value);
	}

	public static String clearProperty(String key) {
		if (key.isEmpty()) throw new IllegalArgumentException("key can't be empty");
		return (String) getProperties().remove(key);
	}

	private static String given(String key) {
		switch (key) {
			case "java.version": return "1.8.0";
			case "java.specification.version": return "1.8";
			case "java.vm.name": return "JOP";
			case "os.name": return "JOP";
			case "os.arch": return "jop";
			case "line.separator": return "\n";
			case "file.separator": return "/";
			case "path.separator": return ":";
			case "file.encoding": return "UTF-8";
			default: return null;
		}
	}

	public static String getProperty(String key, String def) {
		String s = getProperty(key);
		return s == null ? def : s;
	}

	/** JOP has no environment. */
	public static String getenv(String name) {
		if (name == null) throw new NullPointerException();
		return null;
	}

	public static void gc() {
		GC.gc();
	}

	/** Words per locked chunk of an arraycopy (item 182); even (item 194). */
	static final int COPY_CHUNK = 64;

	/** `newarray` atype codes, stored as the handle's OFF_TYPE (item 194). */
	private static final int T_DOUBLE = 7;
	private static final int T_LONG = 11;

	/** Caller holds GC.mutex (or runs before GC.init): the data cannot move. Positions and n in words. */
	private static void copyChunk(int srcHandle, int srcPos, int dstHandle, int dstPos, int n, boolean backward) {
		int s = Native.rdMem(srcHandle) + srcPos;
		int d = Native.rdMem(dstHandle) + dstPos;
		if (backward) {
			for (int i = n - 1; i >= 0; --i) Native.wrMem(Native.rdMem(s + i), d + i);
		} else {
			for (int i = 0; i < n; i++) Native.wrMem(Native.rdMem(s + i), d + i);
		}
	}
}
