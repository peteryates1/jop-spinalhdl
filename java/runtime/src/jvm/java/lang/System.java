// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.io.InputStream;
import java.io.PrintStream;

import com.jopdesign.io.JOPInputStream;
import com.jopdesign.io.JOPOutputStream;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.Native;
import com.jopdesign.sys.Startup;

public class System {
	
	public static final InputStream in = new JOPInputStream();
	public static final PrintStream out = new PrintStream(new JOPOutputStream());
	public static final PrintStream err = out;
	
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
		int srcType = Native.rdMem(srcHandle + GC.OFF_TYPE);
		if (srcType == Native.rdMem(dstHandle + GC.OFF_TYPE)
				&& (srcType == T_LONG || srcType == T_DOUBLE)) {
			srcOffset <<= 1;
			dstOffset <<= 1;
			length <<= 1;
		}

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
		boolean backward = src == dst && srcOffset < dstOffset;
		int done = 0;
		// In words: an even length and an even COPY_CHUNK put every chunk
		// boundary, either direction, between two elements, not inside one.
		while (done < length) {
			int n = length - done;
			if (n > COPY_CHUNK) n = COPY_CHUNK;
			// Backward copies take chunks from the top down, so an overlapping
			// move never reads an element it has already overwritten.
			int from = backward ? length - done - n : done;
			if (mutex != null) {
				synchronized (mutex) {
					copyChunk(srcHandle, srcOffset + from, dstHandle, dstOffset + from, n, backward);
				}
			} else {
				copyChunk(srcHandle, srcOffset + from, dstHandle, dstOffset + from, n, backward);
			}
			done += n;
		}
		// Invalidate array cache (A$): wrMem bypasses A$, so any
		// cached entries for the destination array are now stale.
		Native.invalidate();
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
