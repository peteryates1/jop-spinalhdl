// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package test;

import com.jopdesign.sys.*;

/**
 * Does the main memory keep what is written to it, all of it? For a new board,
 * a memory whose electrical settings changed, or a change to an address path.
 *
 * Fills most of the heap with a pattern that depends on every word's place,
 * then reads it all back, so a word is read long after the caches have lost
 * it, and two places that are one are seen: the later write is read at both.
 * Three passes: a mixed pattern, its complement, and the plain index. Prints
 * the words checked, the words wrong and WHICH BITS were ever wrong: one bit
 * set is a bad line, a whole byte a bad strobe, most of them a wrong address.
 *
 * Found on its first day that every DDR3 board used half its memory (status
 * item 236): it overwrote itself on reaching the middle.
 *
 * Ends with "MEM OK" or "MEM BAD".
 */
public class MemSoak {

	static final int BLOCK = 1 << 16;	// words

	public static void main(String[] args) {
		int free = GC.freeMemory();
		int blocks = (free - (free >> 4)) / (BLOCK * 4) - 2;	// room for the strings below
		if (blocks < 1) blocks = 1;
		System.out.println("MemSoak: " + blocks + " blocks of " + BLOCK + " words, of " + GC.totalMemory() + " bytes");
		int[][] mem = new int[blocks][];
		for (int b = 0; b < blocks; ++b) mem[b] = new int[BLOCK];
		System.out.println("allocated");

		int badWords = 0;
		for (int pass = 0; pass < 3; ++pass) {
			int invert = pass == 1 ? -1 : 0;
			boolean mixed = pass < 2;
			int i = 0;
			for (int b = 0; b < blocks; ++b) {
				int[] a = mem[b];
				for (int k = 0; k < BLOCK; ++k) {
					int v = i++;
					if (mixed) { v ^= v << 13; v ^= v >>> 17; v ^= v << 5; v ^= invert; }
					a[k] = v;
				}
			}
			int wrong = 0, bits = 0;
			i = 0;
			for (int b = 0; b < blocks; ++b) {
				int[] a = mem[b];
				for (int k = 0; k < BLOCK; ++k) {
					int v = i++;
					if (mixed) { v ^= v << 13; v ^= v >>> 17; v ^= v << 5; v ^= invert; }
					v ^= a[k];
					if (v != 0) { ++wrong; bits |= v; }
				}
			}
			badWords += wrong;
			System.out.println("pass " + pass + ": words " + blocks * BLOCK + " wrong " + wrong
				+ " bits " + Integer.toHexString(bits));
		}
		System.out.println(badWords == 0 ? "MEM OK" : "MEM BAD");
	}
}
