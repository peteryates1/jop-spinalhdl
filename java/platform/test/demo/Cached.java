// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package demo;

/** Has a field and an array's elements in JOP's caches when a debugger changes them
 *  (status item 224, step 5.6). */
public class Cached {

	int field = 1;

	public static void main(String[] args) {
		Cached object = new Cached();
		int[] array = { 1, 2, 3, 4 };
		int sum = 0;
		for (int i = 0; i < 4; ++i) sum += object.field + array[i] + array[1];
		int field = object.field, element = array[1];	// @before
		System.out.println("sum " + sum);
		System.out.println("field " + field + ", element " + element);
	}
}
