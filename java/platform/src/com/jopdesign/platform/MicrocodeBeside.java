// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * The microcode of a program that a Java debugger has: from a halt of Java's into it, and
 * back (status item 243). To Microcode's commands, for a program that connects, it adds
 *   in <core>    from Java's halt: once the debugger lets the core go, it stops at the first
 *                microinstruction of its next bytecode
 *   out          the bytecode is finished, and the next is Java's to look at: `java asks`,
 *                when the debugger may ask for the halt that there is; or `java itself`,
 *                when Java has stopped by itself, at a breakpoint of its own, and hears of it
 *
 * TWO CANNOT LOOK AT ONCE. While the design's clock stands still, nothing that the Java
 * debugger asks is answered. So for it the core runs, all the time that it is here.
 *
 * THE DESIGN HALTS AT THE END OF EACH BYTECODE, by the debugger's part of the hardware, and is
 * let go again from here. So back in Java is exactly the bytecode after the last one seen.
 * The microcode of that halt, `sys_gcstop`, is not shown. Only after `c`, on to a breakpoint, the
 * core runs freely; from there it can be a few bytecodes later.
 *
 * A BREAKPOINT IN THE MICROCODE CAN BE MET BY ITSELF, while Java's program runs, or in the
 * middle of a step of Java's. Then this is a visit: `c` and Java has it again, as it was.
 */
final class MicrocodeBeside extends Microcode implements Debugger.Stepper {

	private enum Then { NEXT, FREE, JAVA }

	private final Debugger java;
	private final ServerSocket door;
	private final int halt;

	/** The core is ours, by `in` or by a visit. */
	private boolean ours, visit;
	/** It runs on from bytecode to bytecode; and what is to be when it has halted after one. */
	private boolean free;
	private Then then = Then.FREE;
	private volatile boolean stands;
	/** Steps still to do, of which only the last is told. */
	private boolean silent;

	MicrocodeBeside(Path map, Path sources, Debugger java, ServerSocket door) throws IOException {
		super(map, sources, true, InputStream.nullInputStream(), new PrintStream(OutputStream.nullOutputStream()));
		this.java = java;
		this.door = door;
		halt = names.get("sys_gcstop");
		java.beside(this);
	}

	void begin(Socket design) throws IOException {
		connect(design);
		Thread looks = new Thread(() -> {
			try {
				while (true) {
					Socket s = door.accept();
					s.setTcpNoDelay(true);
					out = new PrintStream(s.getOutputStream(), true, StandardCharsets.UTF_8);
					var in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
					for (String l; (l = in.readLine()) != null;) typed.add(l);
					typed.add(OVER);
				}
			} catch (IOException e) {
				typed.add(OVER);
			}
		}, "who looks");
		looks.setDaemon(true);
		looks.start();
		Thread t = new Thread(() -> {
			try {
				said.take();  // the first microinstruction: the program has only begun
				ask("go");
				while (true) {
					running = true;
					untilStopped(null);
					running = false;
					if (now == null) return;
					asked();
					if (now == null) return;
				}
			} catch (IOException | InterruptedException e) {
				// It has ended.
			}
		}, "microcode");
		t.setDaemon(true);
		t.start();
	}

	// ---- from the Java debugger ----

	@Override
	public void released(int core) {
		said.add("java released");
	}

	@Override
	public void halted(int core, int why) {
		said.add("java halted " + why);
	}

	@Override
	public void giveBack() {
		typed.add("out");
	}

	@Override
	public boolean stands() {
		return stands;
	}

	// ---- while it runs ----

	@Override
	void meanwhile(String t) throws IOException, InterruptedException {
		String[] c = t.split(" ");
		if (t == OVER || c[0].equals("out")) {
			typed.take();
			if (ours) back(); else if (t != OVER) no("Java has it");
		} else if (c[0].equals("in")) {
			typed.take();
			int n = c.length > 1 ? Integer.parseInt(c[1]) : 0;
			if (ours) no("it is in the microcode");
			else if (!java.enter(n)) no("Java has not halted core " + n);
			else {
				if (n != core) ask("core " + Integer.toHexString(n));
				core = n;
				ours = true;
				visit = false;
				done();
			}
		} else if (c[0].equals("b") || c[0].equals("d") || c[0].equals("halt") || t.isEmpty()) super.meanwhile(t);
		else {
			typed.take();
			no("it runs");
		}
	}

	/** Java is to have it after this bytecode. */
	private void back() throws InterruptedException {
		then = Then.JAVA;
		// Its own halt is not on the way if it runs freely, or Java has let it go.
		if (free || visit) java.halt(core);
		visit = false;
	}

	@Override
	boolean passes(String l) throws IOException, InterruptedException {
		if (l == OVER || l.equals("end")) return false;
		if (l.equals("java released")) {
			then = Then.NEXT;
			go(false);
			return true;
		}
		if (l.startsWith("java halted")) {
			int why = Integer.parseInt(l.substring(12));
			if (visit || then == Then.JAVA || why == Target.AT_BREAKPOINT) {
				boolean itself = visit || why == Target.AT_BREAKPOINT;
				ask("go");  // and stops at no next one
				ours = visit = false;
				java.leave(core, itself ? why : -1);
				row("java", "java", itself ? "itself" : "asks");
			} else go(then == Then.FREE);
			return true;
		}
		if (numbers(l)[0] == halt && ours) {
			ask(then == Then.NEXT && !visit ? "next" : "go");
			return true;
		}
		stands = true;
		if (!ours) {
			java.visit(core);
			ours = visit = free = true;
		}
		return silent && !l.startsWith("s break") && !l.startsWith("s halt") && again();
	}

	/** Lets the core go: to the first microinstruction of the bytecode, or freely. */
	private void go(boolean freely) throws IOException, InterruptedException {
		free = freely;
		ask(freely ? "go" : "next");
		java.let(core, freely);
	}

	// ---- while it stands still ----

	private int left;
	private boolean traced;

	private boolean again() throws IOException, InterruptedException {
		if (--left <= 0) {
			silent = false;
			return false;
		}
		if (traced) {
			tell("state");
			trace(numbers(said.take()));
		}
		stands = false;
		ask("step 1");
		return true;
	}

	@Override
	boolean command(String[] c) throws IOException, InterruptedException {
		switch (c[0]) {
		case "s", "t" -> {
			left = c.length > 1 ? Integer.parseInt(c[1]) : 1;
			traced = c[0].equals("t");
			silent = left > 1;
			then = Then.NEXT;
			runs("step 1");
			silent = false;
			return true;
		}
		case "n" -> {
			then = Then.NEXT;
			runs("next");
			return true;
		}
		case "c" -> {
			then = Then.FREE;
			if (visit) {
				ours = visit = false;
				java.unvisit(core);
			}
			runs("go");
			return true;
		}
		case "out" -> {
			back();
			runs("go");
			return true;
		}
		case "in" -> {
			no("it is in the microcode");
			return true;
		}
		default -> {
			return super.command(c);
		}
		}
	}

	@Override
	void runs(String how) throws IOException, InterruptedException {
		stands = false;
		super.runs(how);
	}
}
