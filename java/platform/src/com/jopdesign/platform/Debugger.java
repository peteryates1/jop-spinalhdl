// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Lets a Java debugger, jdb or an IDE, debug a program on JOP (status item 224, step
 * 5.5). To the debugger it is a Java virtual machine that waits at its start for one to
 * attach, as <code>java -agentlib:jdwp=transport=dt_socket,server=y,suspend=y</code> does;
 * to JOP it is what halts it and looks into its memory (Target). JOP itself knows
 * nothing of classes and lines: they are in Symbols.
 *
 * WHAT IS WHAT. A thread is a core. An object is known by the address of its handle, which
 * stays when the collector moves the object; a frame by its VP. The methods of
 * com.jopdesign.sys, which carry out bytecodes and start the program, are not shown: in
 * a frame that waits for one, the program is still at the bytecode it was called for.
 *
 * ONE THING AT A TIME: requests, and what JOP says when it halts, wait in one queue.
 */
final class Debugger implements Target.Listener {

	// kinds of events, and what they can be asked for with
	private static final int SINGLE_STEP = 1, BREAKPOINT = 2, EXCEPTION = 4, THREAD_START = 6, VM_START = 90, VM_DEATH = 99;
	private static final int NONE = 0, THREAD = 1;						// what an event stops
	private static final int INTO = 0, OVER = 1, OUT = 2;
	private static final long THREADS = 0xf000_0000L, GROUP = 0xf100_0000L, CLASS_OBJECTS = 0x1_0000_0000L;
	private static final int ARRAYS = 0x4000_0000;
	private static final int REFERENCES = 1;							// an array's type in its handle, if of objects
	private static final String PRIMITIVES = "    ZCFDBSIJ";			// by the same number, if not

	private interface Task {
		void run() throws IOException;
	}

	/** An event the debugger has asked for. */
	private static final class Wish {
		int id, kind, policy;
		int count;														// 0: as often as it happens
		long thread;
		int address = -1;												// of a breakpoint's bytecode
		Symbols.Type inClass, exception;
		boolean caught, uncaught;
		final List<Pattern> matching = new ArrayList<>(), excluded = new ArrayList<>();
	}

	/** A step on its way: from this line of this method's frame. */
	private static final class Step {
		Wish wish;
		boolean byLine;
		int depth, vp, line;
		Symbols.Method method;
		/** Where in memory, in words, the methods are that it can stop in. Others can lie
		 *  between them; it comes to a halt there too, and goes on. */
		int from = Integer.MAX_VALUE, to;

		void from(Frame f) {
			vp = f.vp;
			method = f.method;
			line = f.method.line(f.pc());
		}
	}

	private record Frame(Symbols.Method method, int address, int vp) {
		int pc() {
			return address - method.address();
		}
	}

	private static final class Core {
		int number, held;
		boolean announced;												// the debugger knows of it
		Target.State state;												// null while it runs
		volatile boolean inMicrocode;									// it is the Stepper's
		List<Frame> frames;
		Step step;
	}

	private record Location(Symbols.Method method, int pc) {
	}

	private final Symbols symbols;
	private final LinkedBlockingQueue<Task> tasks = new LinkedBlockingQueue<>();
	private final Map<Integer, Wish> wishes = new LinkedHashMap<>();
	private int lastWish;
	/** Breakpoints in JOP: how many want each, and the slots it has. */
	private final Map<Integer, Integer> wanted = new HashMap<>();
	private final Map<Integer, int[]> slots = new HashMap<>();
	private final List<String> arrays = new ArrayList<>();
	private final int thrower;
	private Target jop;
	private Core[] cores;
	private Jdwp peer;
	private boolean gone;

	Debugger(Symbols symbols) {
		this.symbols = symbols;
		thrower = symbols.method("com.jopdesign.sys.JVM", "f_athrow").address();
	}

	// ---- beside it, whoever steps the microcode ----

	/**
	 * It has a core while the debugger takes that for running (status item 243). The core is
	 * let go by it, one bytecode at a time or freely, and its halts are told to it. What is
	 * here is called on this debugger's own thread, but `stands`.
	 */
	interface Stepper {
		/** The debugger has let the core go, that is the stepper's: now it is. */
		void released(int core);

		void halted(int core, int why);

		/** The debugger wants its cores back. */
		void giveBack();

		/** The design's clock stands still. */
		boolean stands();
	}

	private Stepper stepper;

	void beside(Stepper s) {
		stepper = s;
	}

	boolean stands() {
		return stepper != null && stepper.stands();
	}

	/** Gives a core that is halted to the stepper, for when it is let go; false for one that runs. */
	boolean enter(int core) throws InterruptedException {
		CompletableFuture<Boolean> can = new CompletableFuture<>();
		tasks.add(() -> {
			boolean held = core < cores.length && cores[core].held > 0;
			if (held) {
				look(cores[core]);
				held = cores[core].state != null;
				cores[core].inMicrocode = held;
			}
			can.complete(held);
		});
		try {
			return can.get(20, TimeUnit.SECONDS);
		} catch (ExecutionException | TimeoutException e) {
			return false;
		}
	}

	/** One that runs is the stepper's from now on: a breakpoint in the microcode has stopped it. */
	void visit(int core) {
		cores[core].inMicrocode = true;
	}

	/** The visit is over: whatever Java was about goes on. */
	void unvisit(int core) {
		cores[core].inMicrocode = false;
	}

	/** Lets the stepper's core do one bytecode, or go on freely. */
	void let(int core, boolean free) {
		tasks.add(() -> {
			if (free) jop.resumeQuietly(core); else jop.stepQuietly(core);
		});
	}

	/** Has it halt at the end of its bytecode, or a few later. While the design's clock stands
	 *  still it returns when that is on its way, so that how far the core still gets is not
	 *  a matter of how busy this computer is; but this debugger can be waiting for an answer
	 *  that comes only once the clock runs, and then it is not waited for. */
	void halt(int core) throws InterruptedException {
		CompletableFuture<Boolean> sent = new CompletableFuture<>();
		tasks.add(() -> {
			jop.haltQuietly(core);
			sent.complete(true);
		});
		try {
			if (stands()) sent.get(500, TimeUnit.MILLISECONDS);
		} catch (ExecutionException | TimeoutException e) {
			// It comes later.
		}
	}

	/** It is the debugger's again. `why` is not less than 0 for a halt that is the debugger's own business. */
	void leave(int core, int why) {
		tasks.add(() -> {
			cores[core].inMicrocode = false;
			if (why >= 0) stopped(cores[core], why);
		});
	}

	// ---- from start to end ----

	@Override
	public void halted(int core, int why) {
		if (cores != null && cores[core].inMicrocode) tasks.add(() -> stepper.halted(core, why));
		else if (why == Target.AT_BREAKPOINT || why == Target.STEPPED) tasks.add(() -> stopped(cores[core], why));
	}

	@Override
	public void gone() {
		tasks.add(() -> gone = true);
	}

	/** Waits for a debugger, serves it until the program has ended, or, once the debugger
	 *  has gone, for the next one. */
	void serve(Target target, ServerSocket server) throws IOException {
		jop = target;
		cores = new Core[jop.cores];
		for (int i = 0; i < cores.length; ++i) {
			cores[i] = new Core();
			cores[i].number = i;
			cores[i].held = 1;
		}
		Thread door = new Thread(() -> {
			while (!server.isClosed()) {
				try {
					Socket socket = server.accept();
					socket.setTcpNoDelay(true);
					Jdwp j = new Jdwp(socket);
					tasks.add(() -> attached(j));
					for (;;) {
						Jdwp.Request r = j.request();
						tasks.add(() -> answer(r));
					}
				} catch (IOException e) {
					tasks.add(this::detached);
				}
			}
		}, "door");
		door.setDaemon(true);
		door.start();
		try {
			while (!gone) {
				try {
					tasks.take().run();
				} catch (Target.Refusal e) {
					if (!jop.ended()) System.err.println("jop: " + e.getMessage());
				}
			}
		} catch (InterruptedException e) {
			return;
		}
		if (peer != null) {
			try {
				Jdwp.Data d = new Jdwp.Data().u1(NONE);
				peer.event(d.i4(1).u1(VM_DEATH).i4(0));
			} catch (IOException e) {
				return;				// it went first
			}
		}
	}

	private void attached(Jdwp j) throws IOException {
		peer = j;
		for (Core c : cores) c.announced = c.number == 0;
		boolean fresh = cores[0].held > 0;
		if (!fresh) holdAll();
		peer.event(new Jdwp.Data().u1(2).i4(1).u1(VM_START).i4(0).id(THREADS));
	}

	/** The program goes on without a debugger. */
	private void detached() throws IOException {
		if (peer == null) return;
		peer = null;
		for (Wish w : new ArrayList<>(wishes.values())) forget(w);
		for (Core c : cores) {
			end(c);
			if (c.held > 0) {
				c.held = 0;
				go(c);
			}
		}
	}

	// ---- halting and going on ----

	private void holdAll() throws IOException {
		wantBack();
		jop.haltAll();
		for (Core c : cores) {
			++c.held;
			look(c);
		}
	}

	private void wantBack() {
		for (Core c : cores) if (c.inMicrocode && c.held == 0) stepper.giveBack();
	}

	private void look(Core c) throws IOException {
		if (c.state == null && jop.started(c.number)) {
			c.state = jop.state(c.number);
			c.frames = null;
		}
	}

	private void release(Core c) throws IOException {
		if (c.held > 0 && --c.held == 0) go(c);
	}

	/** Lets a core run, a step it is in the middle of included. */
	private void go(Core c) throws IOException {
		if (c.inMicrocode) {
			c.state = null;
			c.frames = null;
			stepper.released(c.number);
			return;
		}
		if (c.step != null && c.state != null) {
			advance(c);
			return;
		}
		c.state = null;
		c.frames = null;
		jop.resume(c.number);
	}

	private void want(int address) throws IOException {
		if (wanted.containsKey(address)) {
			wanted.merge(address, 1, Integer::sum);
			return;
		}
		slots.put(address, jop.setBreakpoint(address));
		wanted.put(address, 1);
	}

	private void unwant(int address) throws IOException {
		if (wanted.merge(address, -1, Integer::sum) == 0) {
			wanted.remove(address);
			jop.clearBreakpoint(slots.remove(address));
		}
	}

	/** A core has halted by itself: is that anything the debugger asked for? */
	private void stopped(Core c, int why) throws IOException {
		c.state = jop.state(c.number);
		c.frames = null;
		if (peer == null) {
			go(c);
			return;
		}
		List<Wish> met = new ArrayList<>();
		List<Jdwp.Data> events = new ArrayList<>();
		Frame top = frames(c).isEmpty() ? null : frames(c).get(0);
		if (c.state.address() == thrower) {
			exception(c, met, events);
		} else if (top != null && top.address == c.state.address()) {
			if (c.step != null && arrived(c, top)) {
				// The next one begins here, unless this was the last that is wanted.
				Wish w = c.step.wish;
				c.step.from(top);
				if (counted(w)) {
					met.add(w);
					events.add(at(new Jdwp.Data().u1(SINGLE_STEP).i4(w.id).id(THREADS + c.number), top));
				}
			}
			for (Wish w : new ArrayList<>(wishes.values())) {
				if (w.kind == BREAKPOINT && w.address == top.address && (w.thread == 0 || w.thread == THREADS + c.number) && counted(w)) {
					met.add(w);
					events.add(at(new Jdwp.Data().u1(BREAKPOINT).i4(w.id).id(THREADS + c.number), top));
				}
			}
		}
		if (met.isEmpty()) {
			go(c);
			return;
		}
		int policy = met.stream().mapToInt(w -> w.policy).max().getAsInt();
		if (policy == THREAD) ++c.held; else if (policy != NONE) holdAll();
		// First, since the debugger may ask for all threads in the instant it hears of the
		// halt; and one that keeps its own list, as jdb does, would answer without a new one.
		if (policy != NONE) announce();
		Jdwp.Data d = new Jdwp.Data().u1(policy).i4(events.size());
		for (Jdwp.Data e : events) d.add(e);
		peer.event(d);
		if (policy == NONE) go(c);
	}

	/** Core 0 has started others since the last halt: threads the debugger has to hear of. */
	private void announce() throws IOException {
		for (Core c : cores) {
			if (c.announced || !jop.started(c.number)) continue;
			c.announced = true;
			for (Wish w : new ArrayList<>(wishes.values())) {
				if (w.kind != THREAD_START) continue;
				if (w.policy == THREAD) ++c.held; else if (w.policy != NONE) holdAll();
				peer.event(new Jdwp.Data().u1(w.policy).i4(1).u1(THREAD_START).i4(w.id).id(THREADS + c.number));
			}
		}
	}

	/** One more time: is it one the debugger wants to hear of? */
	private boolean counted(Wish w) throws IOException {
		if (w.count == 0) return true;
		if (--w.count > 0) return false;
		forget(w);
		return true;
	}

	private void forget(Wish w) throws IOException {
		if (wishes.remove(w.id) == null) return;
		if (w.kind == BREAKPOINT) unwant(w.address);
		if (w.kind == EXCEPTION) unwant(thrower);
		for (Core c : cores) if (c.step != null && c.step.wish == w) end(c);
	}

	// ---- stepping ----

	private void end(Core c) throws IOException {
		if (c.step == null) return;
		c.step = null;
	}

	/** Can a step stop in it? Not where there are no lines to step by, or where the
	 *  debugger said it does not want to. */
	private static boolean stoppable(Wish w, Symbols.Method m) {
		return !m.owner.hidden() && !m.lines.isEmpty() && fits(w, m.owner);
	}

	private static boolean fits(Wish w, Symbols.Type t) {
		return w.excluded.stream().noneMatch(p -> p.matcher(t.name).matches()) && w.matching.stream().allMatch(p -> p.matcher(t.name).matches());
	}

	/** Has the step come to its end here? */
	private boolean arrived(Core c, Frame top) {
		Step s = c.step;
		if (!stoppable(s.wish, top.method)) return false;
		if (top.vp > s.vp) return s.depth == INTO;
		if (top.vp < s.vp || top.method != s.method) return true;
		return s.depth != OUT && (!s.byLine || top.method.line(top.pc()) != s.line);
	}

	/** The step's next move. A call is not followed bytecode by bytecode, but until it is
	 *  back; an exception that leaves the frame comes out further up, and that counts. */
	private void advance(Core c) throws IOException {
		Step s = c.step;
		Symbols.Method m = symbols.at(c.state.address());
		int vp = c.state.vp();
		if (vp > s.vp) {
			// The library's, say: that can call the program's own, and there it stops.
			if (s.depth == INTO && s.to > 0 && m != null && !m.owner.hidden()) {
				c.state = null;
				c.frames = null;
				jop.runToFrameOrInto(c.number, s.vp, s.from, s.to);
			} else run(c, s.vp);
		} else if (s.depth == OUT || vp < s.vp) {
			// Out of this frame: to the one that called it.
			int up = m == null ? -1 : jop.stack(c.number, c.state, vp + m.args + m.locals + 2, 1)[0];
			run(c, Math.min(up, vp - 1));
		} else {
			c.state = null;
			c.frames = null;
			jop.step(c.number);
		}
	}

	private void run(Core c, int vp) throws IOException {
		c.state = null;
		c.frames = null;
		jop.runToFrame(c.number, vp);
	}

	// ---- exceptions ----

	/** At JVM.f_athrow, which every exception goes through, with the exception as its
	 *  argument. Where it will be caught is found as f_athrow will find it. */
	private void exception(Core c, List<Wish> met, List<Jdwp.Data> events) throws IOException {
		int thrown = jop.stack(c.number, c.state, c.state.vp(), 1)[0];
		if (thrown == 0 || frames(c).isEmpty()) return;
		Symbols.Type type = typeOf(c.number, thrown);
		Frame from = frames(c).get(0), to = null;
		Location handler = null;
		for (Frame f : frames(c)) {
			int pc = handler(c.number, f, type);
			if (pc >= 0) {
				to = f;
				handler = new Location(f.method, pc);
				break;
			}
		}
		for (Wish w : new ArrayList<>(wishes.values())) {
			if (w.kind != EXCEPTION || w.exception != null && !symbols.isA(type, w.exception.name)) continue;
			if (!(to == null ? w.uncaught : w.caught) || !fits(w, from.method.owner)) continue;
			if (w.thread != 0 && w.thread != THREADS + c.number || w.inClass != null && w.inClass != from.method.owner || !counted(w)) continue;
			met.add(w);
			Jdwp.Data d = at(new Jdwp.Data().u1(EXCEPTION).i4(w.id).id(THREADS + c.number), from).u1('L').id(thrown);
			events.add(handler == null ? d.u1(0).id(0).id(0).id(0) : at(d, handler));
		}
	}

	/** Where this frame's method goes on after such an exception, or -1: its exception
	 *  table lies behind its code, two words an entry. */
	private int handler(int core, Frame f, Symbols.Type thrown) throws IOException {
		Symbols.Method m = f.method;
		int table = m.code + (m.bytes + 3) / 4;
		int n = jop.memory(core, table, 1)[0] & 0xffff;
		if (n == 0) return -1;
		int[] t = jop.memory(core, table + 1, 2 * n);
		for (int i = 0; i < 2 * n; i += 2) {
			if (f.pc() < t[i] >>> 16 || f.pc() >= (t[i] & 0xffff)) continue;
			int type = t[i + 1] & 0xffff;
			// The class's constants begin a word after its structure's address is held.
			if (type == 0 || symbols.isA(thrown, typeAt(core, constants(core, m) + type))) return t[i + 1] >>> 16;
		}
		return -1;
	}

	private String typeAt(int core, int address) throws IOException {
		Symbols.Type t = symbols.byStruct.get(jop.memory(core, address, 1)[0]);
		return t == null ? "" : t.name;
	}

	/** Any of the method's structures says where its class's constants are. */
	private int constants(int core, Symbols.Method m) throws IOException {
		int table = m.owner.struct + symbols.layout("header");
		for (int at = table;; at += 2) {
			int[] w = jop.memory(core, at, 2);
			if (w[0] >>> 10 == m.code && (w[0] & 0x3ff) != 0) return w[1] >>> 10;
		}
	}

	// ---- looking ----

	private Core core(long thread) throws Jdwp.Error, IOException {
		long n = thread - THREADS;
		if (n < 0 || n >= cores.length) throw new Jdwp.Error(Jdwp.INVALID_THREAD);
		return cores[(int) n];
	}

	private Core heldCore(long thread) throws Jdwp.Error, IOException {
		Core c = core(thread);
		if (c.held == 0) throw new Jdwp.Error(Jdwp.THREAD_NOT_SUSPENDED);
		look(c);
		return c;
	}

	/** A core to look through: any that is held. */
	private int viewer() throws Jdwp.Error, IOException {
		for (Core c : cores) if (c.held > 0 && c.state != null) return c.number;
		if (cores[0].held == 0) throw new Jdwp.Error(Jdwp.THREAD_NOT_SUSPENDED);
		look(cores[0]);
		return 0;
	}

	/** The program's frames, the innermost first. A frame's own words end with what the
	 *  call saved: the caller's SP, position, VP, constants and method. */
	private List<Frame> frames(Core c) throws IOException {
		if (c.frames != null) return c.frames;
		List<Frame> all = new ArrayList<>();
		if (c.state != null) {
			int address = c.state.address(), vp = c.state.vp();
			for (Symbols.Method m; (m = symbols.at(address)) != null;) {
				if (!m.owner.hidden()) all.add(new Frame(m, address, vp));
				int[] saved = jop.stack(c.number, c.state, vp + m.args + m.locals, 5);
				if (saved[4] == 0 || saved[2] >= vp) break;
				// The position saved is behind the call: one back is inside it.
				address = (jop.memory(c.number, saved[4], 1)[0] >>> 10) * 4 + saved[1] - 1;
				vp = saved[2];
			}
		}
		return c.frames = all;
	}

	private Frame frame(Core c, long id) throws Jdwp.Error, IOException {
		for (Frame f : frames(c)) if (f.vp == id) return f;
		throw new Jdwp.Error(Jdwp.INVALID_FRAMEID);
	}

	private static Jdwp.Data at(Jdwp.Data d, Location l) throws IOException {
		return d.u1(l.method.owner.isInterface() ? 2 : 1).id(l.method.owner.struct).id(l.method.id).id(l.pc);
	}

	private static Jdwp.Data at(Jdwp.Data d, Frame f) throws IOException {
		return at(d, new Location(f.method, f.pc()));
	}

	private int[] handle(int core, long object) throws Jdwp.Error, IOException {
		if (object <= 0 || object >= ARRAYS) throw new Jdwp.Error(Jdwp.INVALID_OBJECT);
		// As far as the type: a constant's handle has no more.
		int[] h = jop.memory(core, (int) object, symbols.layout("type") + 1);
		if (h[symbols.layout("pointer")] == 0) throw new Jdwp.Error(Jdwp.INVALID_OBJECT);
		// The characters of a constant string (StringInfo in the linker): their handle ends
		// after the length, one more word follows, and then they do.
		if (h[symbols.layout("pointer")] == object + 3) h[symbols.layout("type")] = PRIMITIVES.indexOf('C');
		return h;
	}

	/** An object's class, or null for an array. */
	private Symbols.Type typeOf(int core, long object) throws IOException {
		try {
			int[] h = handle(core, object);
			return h[symbols.layout("type")] != 0 ? null : symbols.byStruct.get(h[symbols.layout("table")] - symbols.layout("header"));
		} catch (Jdwp.Error e) {
			return null;
		}
	}

	private String signatureOf(int core, long object) throws Jdwp.Error, IOException {
		int kind = handle(core, object)[symbols.layout("type")];
		if (kind == 0) {
			Symbols.Type t = typeOf(core, object);
			if (t == null) throw new Jdwp.Error(Jdwp.INVALID_OBJECT);
			return t.signature();
		}
		if (kind != REFERENCES) return "[" + PRIMITIVES.charAt(kind);
		// How many dimensions, and of what: a primitive type's number, or a class.
		int element = jop.memory(core, (int) object + symbols.layout("element"), 1)[0], of = element & 0xffffff;
		Symbols.Type t = symbols.byStruct.get(of);
		return "[".repeat(Math.max(1, element >>> 24))
			+ (of > 3 && of < PRIMITIVES.length() ? PRIMITIVES.substring(of, of + 1) : t == null ? "Ljava/lang/Object;" : t.signature());
	}

	private char tagOf(int core, long object) throws IOException {
		if (object == 0) return 'L';
		try {
			String s = signatureOf(core, object);
			return s.startsWith("[") ? '[' : s.equals("Ljava/lang/String;") ? 's' : s.equals("Ljava/lang/Class;") ? 'c' : 'L';
		} catch (Jdwp.Error e) {
			return 'L';
		}
	}

	/** A value with its tag. An object's tag is what it is, not what it was declared as. */
	private void tagged(Jdwp.Data d, int core, char type, int high, int low) throws IOException {
		d.u1(type == 'L' || type == '[' ? tagOf(core, high) : type).value(type, high, low);
	}

	private static boolean wide(char type) {
		return type == 'J' || type == 'D';
	}

	private long idOf(String signature) {
		if (!signature.startsWith("[")) {
			Symbols.Type t = signature.endsWith(";") ? symbols.byName.get(signature.substring(1, signature.length() - 1).replace('/', '.')) : null;
			return t == null ? 0 : t.struct;
		}
		if (!arrays.contains(signature)) arrays.add(signature);
		return ARRAYS + arrays.indexOf(signature);
	}

	private static int kindOf(Symbols.Type t) {
		return t.isInterface() ? 2 : 1;
	}

	private String signature(long type) throws Jdwp.Error {
		if (type >= ARRAYS && type < ARRAYS + arrays.size()) return arrays.get((int) type - ARRAYS);
		return type(type).signature();
	}

	private Symbols.Type type(long id) throws Jdwp.Error {
		Symbols.Type t = symbols.byStruct.get((int) id);
		if (t == null) throw new Jdwp.Error(Jdwp.INVALID_CLASS);
		return t;
	}

	private Symbols.Method method(Jdwp.Request r) throws Jdwp.Error {
		type(r.id());
		return method(r.id());
	}

	private Symbols.Method method(long id) throws Jdwp.Error {
		if (id < 1 || id > symbols.methods.size()) throw new Jdwp.Error(Jdwp.INVALID_METHODID);
		return symbols.methods.get((int) id - 1);
	}

	private Symbols.Field field(long id) throws Jdwp.Error {
		if (id < 1 || id > symbols.fields.size()) throw new Jdwp.Error(Jdwp.INVALID_FIELDID);
		return symbols.fields.get((int) id - 1);
	}

	/** A field's value, of the object whose fields begin at this address, or of the statics. */
	private void fields(Jdwp.Request r, Jdwp.Data d, int core, int base, boolean statics) throws Jdwp.Error, IOException {
		int n = r.i4();
		d.i4(n);
		for (; n > 0; --n) {
			Symbols.Field f = field(r.id());
			if (statics && !f.isStatic()) throw new Jdwp.Error(Jdwp.INVALID_FIELDID);
			char t = f.type.charAt(0);
			int[] w = jop.memory(core, (f.isStatic() ? 0 : base) + f.at, wide(t) ? 2 : 1);
			tagged(d, core, t, w[0], wide(t) ? w[1] : 0);
		}
	}

	private void setFields(Jdwp.Request r, int core, int base) throws Jdwp.Error, IOException {
		for (int n = r.i4(); n > 0; --n) {
			Symbols.Field f = field(r.id());
			int[] w = r.value(f.type.charAt(0));
			for (int i = 0; i < w.length; ++i) jop.writeMemory(core, (f.isStatic() ? 0 : base) + f.at + i, w[i]);
		}
	}

	private String text(int core, long string) throws Jdwp.Error, IOException {
		if (tagOf(core, string) != 's') throw new Jdwp.Error(Jdwp.INVALID_STRING);
		int at = handle(core, string)[symbols.layout("pointer")] + symbols.field("java.lang.String", "value").at;
		int[] value = handle(core, jop.memory(core, at, 1)[0]);
		int n = value[symbols.layout("table")];
		StringBuilder b = new StringBuilder(n);
		if (n > 0) for (int c : jop.memory(core, value[symbols.layout("pointer")], n)) b.append((char) c);
		return b.toString();
	}

	// ---- what the debugger asks ----

	private void answer(Jdwp.Request r) throws IOException {
		if (peer == null) return;
		int error = 0;
		Jdwp.Data d = new Jdwp.Data();
		Task after = null;
		try {
			after = answer(r, d);
		} catch (Jdwp.Error e) {
			error = e.code;
		} catch (Target.Refusal e) {
			// A program can be over as soon as it is let go, before the last of its cores is.
			error = jop.ended() ? Jdwp.VM_DEAD : Jdwp.INTERNAL;
			if (error == Jdwp.INTERNAL) System.err.println("jop: " + e.getMessage());
		} catch (RuntimeException e) {
			// A fault here costs the debugger this answer, not its session.
			error = Jdwp.INTERNAL;
			System.err.println("jop: no answer to " + r.set + "." + r.command + ": " + e);
		}
		peer.answer(r, error, d);
		if (after != null) after.run();
	}

	private Task answer(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		switch (r.set) {
		case 1: return machine(r, d);
		case 2: referenceType(r, d); return null;
		case 3: classType(r, d); return null;
		case 6: method(r, d); return null;
		case 9: object(r, d); return null;
		case 10:
			if (r.command != 1) throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
			d.string(text(viewer(), r.id()));
			return null;
		case 11: thread(r, d); return null;
		case 12: threadGroup(r, d); return null;
		case 13: array(r, d); return null;
		case 15: wish(r, d); return null;
		case 16: stackFrame(r, d); return null;
		case 17:
			if (r.command != 1) throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
			d.u1(1).id(r.id() - CLASS_OBJECTS);
			return null;
		default: throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private static final int VERIFIED_PREPARED_INITIALIZED = 7;

	private Task machine(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		switch (r.command) {
		case 1:		// Version
			d.string("Java 8 on JOP, the Java Optimized Processor").i4(1).i4(8).string("1.8.0").string("JOP");
			break;
		case 2: {	// ClassesBySignature
			String s = r.string();
			long id = s.startsWith("[") ? arrays.contains(s) ? idOf(s) : 0 : idOf(s);
			d.i4(id == 0 ? 0 : 1);
			if (id != 0) d.u1(s.startsWith("[") ? 3 : kindOf(type(id))).id(id).i4(VERIFIED_PREPARED_INITIALIZED);
			break;
		}
		case 3: case 20:	// AllClasses, with generic signatures
			d.i4(symbols.byName.size() + arrays.size());
			for (Symbols.Type t : symbols.byName.values()) {
				d.u1(kindOf(t)).id(t.struct).string(t.signature());
				if (r.command == 20) d.string("");
				d.i4(VERIFIED_PREPARED_INITIALIZED);
			}
			for (String s : arrays) {
				d.u1(3).id(idOf(s)).string(s);
				if (r.command == 20) d.string("");
				d.i4(VERIFIED_PREPARED_INITIALIZED);
			}
			break;
		case 4: {	// AllThreads
			List<Core> on = started();
			d.i4(on.size());
			for (Core c : on) d.id(THREADS + c.number);
			break;
		}
		case 5:		// TopLevelThreadGroups
			d.i4(1).id(GROUP);
			break;
		case 6:		// Dispose
			return this::detached;
		case 7:		// IDSizes
			for (int i = 0; i < 5; ++i) d.i4(8);
			break;
		case 8:		// Suspend
			holdAll();
			break;
		case 9:		// Resume
			for (Core c : cores) release(c);
			break;
		case 10:	// Exit
			return () -> gone = true;
		case 12:	// Capabilities
			for (int i = 0; i < 7; ++i) d.yes(false);
			break;
		case 13:	// ClassPaths
			d.string("").i4(0).i4(0);
			break;
		case 14: case 15: case 16:	// DisposeObjects, HoldEvents, ReleaseEvents
			break;
		case 17:	// CapabilitiesNew: none of the 32
			for (int i = 0; i < 32; ++i) d.yes(false);
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
		return null;
	}

	private List<Core> started() throws IOException {
		List<Core> on = new ArrayList<>();
		for (Core c : cores) if (jop.started(c.number)) on.add(c);
		return on;
	}

	private void referenceType(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		long id = r.id();
		if (id >= ARRAYS) {
			switch (r.command) {
			case 1: d.string(signature(id)); return;
			case 2: d.id(0); return;
			case 3: d.i4(0x411); return;		// public, final, abstract
			case 9: d.i4(VERIFIED_PREPARED_INITIALIZED); return;
			case 11: d.id(CLASS_OBJECTS + id); return;
			case 13: d.string(signature(id)).string(""); return;
			case 4: case 5: case 10: case 14: case 15: d.i4(0); return;
			default: throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
			}
		}
		Symbols.Type t = type(id);
		switch (r.command) {
		case 1:
			d.string(t.signature());
			break;
		case 2:		// ClassLoader: the one that has no number
			d.id(0);
			break;
		case 3:
			d.i4(t.flags);
			break;
		case 4: case 14:	// Fields
			d.i4(t.fields.size());
			for (Symbols.Field f : t.fields) {
				d.id(f.id).string(f.name).string(f.type);
				if (r.command == 14) d.string("");
				d.i4(f.flags);
			}
			break;
		case 5: case 15:	// Methods
			d.i4(t.methods.size());
			for (Symbols.Method m : t.methods) {
				d.id(m.id).string(m.name).string(m.type);
				if (r.command == 15) d.string("");
				d.i4(m.flags);
			}
			break;
		case 6:		// GetValues
			fields(r, d, viewer(), 0, true);
			break;
		case 7:		// SourceFile
			if (t.source == null) throw new Jdwp.Error(Jdwp.ABSENT_INFORMATION);
			d.string(t.source);
			break;
		case 9:		// Status
			d.i4(VERIFIED_PREPARED_INITIALIZED);
			break;
		case 10: {	// Interfaces
			List<Symbols.Type> all = new ArrayList<>();
			for (String i : t.interfaces) if (symbols.byName.containsKey(i)) all.add(symbols.byName.get(i));
			d.i4(all.size());
			for (Symbols.Type i : all) d.id(i.struct);
			break;
		}
		case 11:	// ClassObject
			d.id(CLASS_OBJECTS + t.struct);
			break;
		case 13:	// SignatureWithGeneric
			d.string(t.signature()).string("");
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void classType(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		Symbols.Type t = type(r.id());
		if (r.command == 1) {
			Symbols.Type up = symbols.byName.get(t.up);
			d.id(up == null ? 0 : up.struct);
		} else if (r.command == 2) {
			setFields(r, viewer(), 0);
		} else {
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void method(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		Symbols.Method m = method(r);
		switch (r.command) {
		case 1:		// LineTable
			// An empty table where there are no lines: a debugger takes no error for one.
			d.id(0).id(m.bytes - 1).i4(m.lines.size());
			for (Symbols.Line l : m.lines) d.id(l.from()).i4(l.number());
			break;
		case 2: case 5:		// VariableTable
			if (m.variables.isEmpty()) throw new Jdwp.Error(Jdwp.ABSENT_INFORMATION);
			d.i4(m.args).i4(m.variables.size());
			for (Symbols.Variable v : m.variables) {
				d.id(v.from()).string(v.name()).string(v.type());
				if (r.command == 5) d.string("");
				d.i4(v.length()).i4(v.slot());
			}
			break;
		case 4:		// IsObsolete
			d.yes(false);
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void object(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		long id = r.id();
		if (id >= CLASS_OBJECTS || id >= THREADS) {
			// A class, a thread or a group: objects to the debugger, and none here.
			if (r.command != 1) throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
			d.u1(1).id(idOf(id >= CLASS_OBJECTS ? "Ljava/lang/Class;" : "Ljava/lang/Object;"));
			return;
		}
		int core = viewer();
		switch (r.command) {
		case 1: {	// ReferenceType
			String s = signatureOf(core, id);
			long t = idOf(s);
			d.u1(s.startsWith("[") ? 3 : kindOf(type(t))).id(t);
			break;
		}
		case 2:		// GetValues
			fields(r, d, core, handle(core, id)[symbols.layout("pointer")], false);
			break;
		case 3:		// SetValues
			setFields(r, core, handle(core, id)[symbols.layout("pointer")]);
			break;
		case 7: case 8:		// DisableCollection, EnableCollection: it cannot be, and nothing runs while one looks
			break;
		case 9:		// IsCollected
			d.yes(jop.memory(core, (int) id + symbols.layout("pointer"), 1)[0] == 0);
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void array(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		int core = viewer();
		long id = r.id();
		int[] h = handle(core, id);
		if (h[symbols.layout("type")] == 0) throw new Jdwp.Error(Jdwp.INVALID_ARRAY);
		int length = h[symbols.layout("table")];
		if (r.command == 1) {
			d.i4(length);
			return;
		}
		char t = signatureOf(core, id).charAt(1);
		int first = r.i4(), n = r.i4(), words = wide(t) ? 2 : 1, base = h[symbols.layout("pointer")];
		if (first < 0 || first > length) throw new Jdwp.Error(Jdwp.INVALID_INDEX);
		if (n < 0 || first + n > length) throw new Jdwp.Error(Jdwp.INVALID_LENGTH);
		if (r.command == 2) {		// GetValues: primitive ones without a tag each
			int[] w = n == 0 ? new int[0] : jop.memory(core, base + first * words, n * words);
			boolean objects = t == 'L' || t == '[';
			d.u1(t).i4(n);
			for (int i = 0; i < n; ++i) {
				if (objects) tagged(d, core, t, w[i], 0); else d.value(t, w[i * words], words == 2 ? w[i * words + 1] : 0);
			}
		} else if (r.command == 3) {		// SetValues
			for (int i = 0; i < n; ++i) {
				int[] w = r.value(t);
				for (int j = 0; j < words; ++j) jop.writeMemory(core, base + (first + i) * words + j, w[j]);
			}
		} else {
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void thread(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		long id = r.id();
		Core c = core(id);
		switch (r.command) {
		case 1:
			d.string(c.number == 0 ? "main" : "core " + c.number);
			break;
		case 2:		// Suspend. The others go on, if they did.
			if (c.held == 0) {
				wantBack();
				jop.haltAll();
				for (Core o : cores) if (o != c && o.held == 0) jop.resume(o.number);
			}
			++c.held;
			look(c);
			break;
		case 3:
			release(c);
			break;
		case 4:		// Status: running, and suspended or not
			d.i4(1).i4(c.held > 0 ? 1 : 0);
			break;
		case 5:
			d.id(GROUP);
			break;
		case 6: {	// Frames
			List<Frame> all = frames(heldCore(id));
			int first = r.i4(), n = r.i4();
			if (n < 0) n = all.size() - first;
			if (first < 0 || first > all.size() || first + n > all.size()) throw new Jdwp.Error(Jdwp.INVALID_INDEX);
			d.i4(n);
			for (Frame f : all.subList(first, first + n)) at(d.id(f.vp), f);
			break;
		}
		case 7:
			d.i4(frames(heldCore(id)).size());
			break;
		case 12:	// SuspendCount
			d.i4(c.held);
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void threadGroup(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		switch (r.command) {
		case 1:
			d.string("cores");
			break;
		case 2:		// Parent
			d.id(0);
			break;
		case 3: {	// Children
			List<Core> on = started();
			d.i4(on.size());
			for (Core c : on) d.id(THREADS + c.number);
			d.i4(0);
			break;
		}
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private void stackFrame(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		Core c = heldCore(r.id());
		Frame f = frame(c, r.id());
		int words = f.method.args + f.method.locals;
		switch (r.command) {
		case 1: {	// GetValues
			int[] w = words == 0 ? new int[0] : jop.stack(c.number, c.state, f.vp, words);
			int n = r.i4();
			d.i4(n);
			for (; n > 0; --n) {
				int slot = r.i4();
				char t = (char) r.u1();
				if (slot < 0 || slot + (wide(t) ? 2 : 1) > words) throw new Jdwp.Error(Jdwp.INVALID_SLOT);
				tagged(d, c.number, "[stgck".indexOf(t) >= 0 ? 'L' : t, w[slot], wide(t) ? w[slot + 1] : 0);
			}
			break;
		}
		case 2:		// SetValues
			for (int n = r.i4(); n > 0; --n) {
				int slot = r.i4();
				int[] w = r.value((char) r.u1());
				if (slot < 0 || slot + w.length > words) throw new Jdwp.Error(Jdwp.INVALID_SLOT);
				for (int i = 0; i < w.length; ++i) jop.writeStack(c.number, f.vp + slot + i, w[i]);
			}
			c.state = jop.state(c.number);
			break;
		case 3: {	// ThisObject
			int self = f.method.isStatic() ? 0 : jop.stack(c.number, c.state, f.vp, 1)[0];
			d.u1(tagOf(c.number, self)).id(self);
			break;
		}
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
	}

	private static Pattern pattern(String s) {
		// A star at one end, or none.
		return Pattern.compile(s.startsWith("*") ? ".*" + Pattern.quote(s.substring(1))
			: s.endsWith("*") ? Pattern.quote(s.substring(0, s.length() - 1)) + ".*" : Pattern.quote(s));
	}

	private void wish(Jdwp.Request r, Jdwp.Data d) throws Jdwp.Error, IOException {
		if (r.command == 2) {		// Clear
			r.u1();
			Wish w = wishes.get(r.i4());
			if (w != null) forget(w);
			return;
		}
		if (r.command == 3) {		// ClearAllBreakpoints
			for (Wish w : new ArrayList<>(wishes.values())) if (w.kind == BREAKPOINT) forget(w);
			return;
		}
		Wish w = new Wish();
		w.kind = r.u1();
		w.policy = r.u1();
		Step step = null;
		long stepping = 0;
		for (int n = r.i4(); n > 0; --n) {
			switch (r.u1()) {
			case 1:
				w.count = r.i4();
				break;
			case 3:
				w.thread = r.id();
				break;
			case 4: {
				long id = r.id();
				w.inClass = id >= ARRAYS ? null : type(id);
				break;
			}
			case 5:
				w.matching.add(pattern(r.string()));
				break;
			case 6:
				w.excluded.add(pattern(r.string()));
				break;
			case 7: {
				r.u1();
				Symbols.Method m = method(r);
				long pc = r.id();
				if (pc < 0 || pc >= m.bytes) throw new Jdwp.Error(Jdwp.INVALID_LOCATION);
				w.address = m.address() + (int) pc;
				break;
			}
			case 8: {
				long id = r.id();
				w.exception = id == 0 ? null : type(id);
				w.caught = r.u1() != 0;
				w.uncaught = r.u1() != 0;
				break;
			}
			case 10:
				step = new Step();
				stepping = r.id();
				step.byLine = r.i4() == 1;
				step.depth = r.i4();
				break;
			case 12:
				r.string();
				break;
			default:
				throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
			}
		}
		switch (w.kind) {
		case SINGLE_STEP: {
			Core c = heldCore(stepping);
			List<Frame> f = frames(c);
			step.wish = w;
			for (Symbols.Method m : symbols.methods) {
				if (m.bytes == 0 || !stoppable(w, m)) continue;
				step.from = Math.min(step.from, m.code);
				step.to = Math.max(step.to, m.code + 1);
			}
			if (f.isEmpty()) {
				step.vp = c.state.vp();
			} else {
				step.from(f.get(0));
			}
			end(c);
			c.step = step;
			break;
		}
		case BREAKPOINT:
			if (w.address < 0) throw new Jdwp.Error(Jdwp.INVALID_LOCATION);
			want(w.address);
			break;
		case EXCEPTION:
			want(thrower);
			break;
		case THREAD_START: case 7: case 8: case 9: case VM_START: case VM_DEATH:
			// No thread ends and no class comes or goes. The program's end is told anyway.
			break;
		default:
			throw new Jdwp.Error(Jdwp.NOT_IMPLEMENTED);
		}
		w.id = ++lastWish;
		wishes.put(w.id, w);
		d.i4(w.id);
	}

	/** The port it listens on, as Java's own agent says it, for IDEs look for that. */
	static ServerSocket listen(int port) throws Board.Trouble {
		try {
			ServerSocket s = new ServerSocket(port, 1, InetAddress.getLoopbackAddress());
			System.out.println("Listening for transport dt_socket at address: " + s.getLocalPort());
			return s;
		} catch (IOException e) {
			throw new Board.Trouble("cannot listen on port " + port + ": " + e.getMessage());
		}
	}
}
