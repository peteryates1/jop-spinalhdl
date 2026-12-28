// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.GC;
import com.jopdesign.sys.Native;

/**
 * An old object that refers to a young one, wherever the old ones end (status item 233).
 * A young collection learns of such references from the cards, 32 to a word, up to the
 * last card with an old object in it. When that card was the first of its word, the word
 * was not read, and what the objects in it referred to was freed.
 *
 * So the end is moved on card by card, through every place in a word. Every number here
 * is the same in JopSim and on the RTL.
 */
public class CardEdgeTest {

	static final class Holder {
		int[] young;
		final int id;

		Holder(int id) {
			this.id = id;
		}
	}

	/** Every place comes up in so many, with 4-word cards and with 32-word ones. */
	static final int ROUNDS = 160;
	static int[] pad, few;
	static int sink;

	public static void main(String[] args) {
		int shift = Native.rd(Const.IO_CARD_SHIFT), cardWords = 1 << shift;
		int[] places = new int[32];
		int lost = 0, rounds = 0;
		// A holder's data is two words: enough of them to fill the last cards.
		Holder[] all = new Holder[cardWords + 8];
		for (int i = 0; i < all.length; ++i) all[i] = new Holder(i);
		for (int n = 0; n < ROUNDS; ++n) {
			pad = null;
			pad = new int[1 + n * cardWords];
			// What lives is moved together, and the old objects end at copyPtr. Inside a card:
			// at its beginning there is nothing old in it.
			int nudge = 0;
			do {
				few = new int[++nudge];
				GC.gc();
			} while ((GC.copyPtr & (cardWords - 1)) == 0);
			places[(GC.copyPtr >>> shift) & 31]++;
			for (int i = 0; i < all.length; ++i) {
				all[i].young = new int[3];
				all[i].young[1] = n * 1000 + i;
			}
			int before = GC.gcMinorCount;
			while (GC.gcMinorCount == before) sink += new int[100].length;
			// What was freed is handed out again.
			for (int i = 0; i < 100; ++i) sink += new int[3].length;
			for (int i = 0; i < all.length; ++i) {
				int[] y = all[i].young;
				if (all[i].id != i || y.length != 3 || y[1] != n * 1000 + i) ++lost;
			}
			++rounds;
		}
		int met = 0;
		for (int i = 0; i < 32; ++i) if (places[i] > 0) ++met;
		System.out.println("rounds " + rounds + ", places in a word " + met + ", lost " + lost);
		// The one that matters is among them, or this shows nothing.
		System.out.println(lost == 0 && places[0] > 0 && met == 32 ? "CARDEDGE OK" : "CARDEDGE FAIL");
	}
}
