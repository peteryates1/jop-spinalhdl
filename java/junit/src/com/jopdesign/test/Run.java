// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.test;

import java.io.PrintStream;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;
import com.jopdesign.sys.Trace;

import org.opentest4j.TestAbortedException;

/**
 * Runs the tests that jop test found, and says what became of each on the console, in lines
 * that begin with a character no program prints (status item 244). jop reads them: a number
 * for each test, and of a failure what was thrown, and the addresses it came by.
 */
public final class Run {
	private static final char MARK = '\u0001';

	/** The console, wherever a test turns System.out to. */
	private static PrintStream out;
	private static Throwable first;
	private static final int[] from = new int[24];
	private static int depth;

	private Run() {
	}

	public static void begin() {
		out = System.out;
		Trace.frames = new int[24];
		out.print(MARK + "begin\n");
	}

	public static void end() {
		out.print(MARK + "end\n");
	}

	/** The first is what counts; what comes after it is told with it. */
	private static void thrown(Throwable t) {
		if (first != null) {
			if (t != first) first.addSuppressed(t);
			return;
		}
		first = t;
		depth = Trace.last == Native.toInt(t) ? Trace.depth : 0;
		for (int i = 0; i < depth; ++i) from[i] = Trace.frames[i];
	}

	private static void clear() {
		first = null;
		Trace.last = 0;
	}

	private static void start(int id) {
		out.print(MARK + "start\t" + id + "\n");
	}

	public static void all(TestClass c) {
		start(c.id);
		clear();
		try {
			c.beforeAll();
		} catch (Throwable t) {
			thrown(t);
		}
		boolean ready = first == null;
		if (ready) {
			for (int i = 0; i < c.tests.length; ++i) one(c, c.tests[i]);
			for (int i = 0; i < c.nested.length; ++i) all(c.nested[i]);
			start(c.id);
			clear();
		}
		for (int i = 0; i < c.aftersAll(); ++i) {
			try {
				c.afterAll(i);
			} catch (Throwable t) {
				thrown(t);
			}
		}
		if (first != null) told(c.id, 0);
	}

	private static void one(TestClass c, int id) {
		start(id);
		clear();
		int began = Native.rd(Const.IO_US_CNT);
		boolean made = false;
		try {
			c.make();
			made = true;
			c.before();
			c.test(id);
		} catch (Throwable t) {
			thrown(t);
		}
		if (made) {
			for (int i = 0; i < c.afters(); ++i) {
				try {
					c.after(i);
				} catch (Throwable t) {
					thrown(t);
				}
			}
		}
		told(id, Native.rd(Const.IO_US_CNT) - began);
	}

	private static void told(int id, int us) {
		Throwable t = first;
		StringBuilder s = new StringBuilder();
		s.append(MARK).append("ended\t").append(id).append('\t').append(us).append('\t');
		if (t == null) s.append("passed");
		else if (t instanceof TestAbortedException) escape(s.append("skipped\t"), t.getMessage());
		else {
			escape(s.append(t instanceof AssertionError ? "failed" : "error").append('\t'), t.toString());
			s.append('\t');
			for (int i = 0; i < depth; ++i) s.append(i == 0 ? "" : " ").append(Integer.toHexString(from[i]));
			int more = 0;
			for (Throwable cause = t.getCause(); cause != null && more < 5; cause = cause.getCause(), ++more) escape(s.append("\tCaused by: "), cause.toString());
			for (Throwable other : t.getSuppressed()) escape(s.append("\tSuppressed: "), other.toString());
		}
		out.print(s.append('\n').toString());
	}

	private static StringBuilder escape(StringBuilder s, String text) {
		if (text == null) return s.append("null");
		for (int i = 0; i < text.length(); ++i) {
			char c = text.charAt(i);
			if (c == '\\') s.append("\\\\");
			else if (c == '\n') s.append("\\n");
			else if (c == '\t') s.append("\\t");
			else if (c == '\r') s.append("\\r");
			else if (c >= ' ') s.append(c);
			else s.append('?');
		}
		return s;
	}
}
