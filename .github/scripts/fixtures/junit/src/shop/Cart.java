// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package shop;

import java.util.ArrayList;
import java.util.List;

/** What the tests beside it test. */
public class Cart {
	private final List<Integer> prices = new ArrayList<>();

	public void add(int price) {
		if (price < 0) throw new IllegalArgumentException("a price below 0: " + price);
		prices.add(price);
	}

	public int total() {
		int sum = 0;
		for (int p : prices) sum += p;
		return sum;
	}

	public int average() {
		return total() / prices.size();
	}

	public int[] sorted() {
		int[] all = new int[prices.size()];
		for (int i = 0; i < all.length; ++i) all[i] = prices.get(i);
		java.util.Arrays.sort(all);
		return all;
	}
}
