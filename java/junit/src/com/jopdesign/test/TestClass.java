// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.test;

/** A class of tests, as jop test writes it: what Run calls, since there is no reflection. */
public abstract class TestClass {
	/** Its own number, and those of the tests that are to run. */
	final int id;
	final int[] tests;
	/** Inner classes with tests, which run between its first and its last. */
	final TestClass[] nested;

	protected TestClass(int id, int[] tests, TestClass... nested) {
		this.id = id;
		this.tests = tests;
		this.nested = nested;
	}

	protected void beforeAll() throws Throwable {
	}

	/** How many there are after each and after all, for each is called whatever the others do. */
	protected int afters() {
		return 0;
	}

	protected int aftersAll() {
		return 0;
	}

	protected void afterAll(int n) throws Throwable {
	}

	/** A new object of it, for one test. */
	protected void make() throws Throwable {
	}

	protected void before() throws Throwable {
	}

	protected void test(int id) throws Throwable {
	}

	protected void after(int n) throws Throwable {
	}
}
