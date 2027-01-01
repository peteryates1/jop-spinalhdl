// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * jop microcode: a debugger for the microcode of the simulated design, in a terminal (status
 * item 243). The design's clock stands still between two microinstructions while it waits
 * for a command, from the first one after reset on.
 *
 * It speaks jop-model's --steps, which knows addresses; the names and lines are from jvm.map,
 * which the assembler writes, and the sources beside it.
 *
 * FOR A PROGRAM, an IDE's, --listen has the same commands over a socket, `halt` for Enter, and
 * for each answer a line of fields between tabs:
 *   stop why label file line address A B SP VP AR jpc operand cycle     why: begin step break halt
 *   at address label file line      for b, or: no reason
 *   word where value, var name value, trace (as stop)     several, and then ok
 *   end                             the program's
 * Beside a Java debugger there is more: MicrocodeBeside.
 */
class Microcode {

	private static final String HELP = String.join("\n",
		"  s [n]        one microinstruction, or n",
		"  n            to the next bytecode",
		"  c            on, to a breakpoint; Enter stops it",
		"  b <where>    a breakpoint: getfield, a label, jvm.asm:1953, a line of this file, or 0x3f0",
		"  b            the breakpoints there are",
		"  d <where>    takes one away",
		"  r            the registers",
		"  x [n]        the stack's n top words, 8 if not said",
		"  v [name]     the microcode's variables, or one of them",
		"  l [n]        the source around here, n lines",
		"  t <n>        shows each of the next n microinstructions",
		"  core <n>     looks at another core",
		"  q            ends it");

	private record At(String file, int line) { }

	private final Path sources;
	private final Map<Integer, At> lines = new TreeMap<>();
	private final TreeMap<Integer, List<String>> labels = new TreeMap<>();
	final Map<String, Integer> names = new HashMap<>();
	private final List<String> variables = new ArrayList<>();
	private final Map<String, List<String>> texts = new HashMap<>();
	private final Map<Integer, String> breaks = new TreeMap<>();

	/** Whoever is told: a person, or a program with `fields`. */
	PrintStream out;
	private final BufferedReader in;
	private final boolean fields;

	/** What comes: a line of the design's, or with a `>` before it one that was typed; "" is the end of either. */
	final BlockingQueue<String> typed = new LinkedBlockingQueue<>();
	/** The design's stops, and its answers. */
	final BlockingQueue<String> said = new LinkedBlockingQueue<>();
	private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();
	/** How many of the next answers are to breakpoints set while it ran, which were not waited for. */
	private int owed;
	private OutputStream to;
	int core;
	volatile boolean running;
	/** The last stop: pc a b sp vp ar jpc operand cycles. */
	long[] now;

	Microcode(Path map, Path sources, Socket program) throws IOException {
		this(map, sources, program != null, program == null ? System.in : program.getInputStream(),
			program == null ? System.out : new PrintStream(program.getOutputStream(), true, StandardCharsets.UTF_8));
	}

	Microcode(Path map, Path sources, boolean fields, InputStream in, PrintStream out) throws IOException {
		this.fields = fields;
		this.out = out;
		this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
		this.sources = sources;
		for (String l : Files.readAllLines(map)) {
			String[] f = l.split("\t");
			switch (f[0]) {
			case "i" -> lines.put(Integer.parseInt(f[1]), new At(f[2], Integer.parseInt(f[3])));
			case "l" -> {
				labels.computeIfAbsent(Integer.parseInt(f[1]), k -> new ArrayList<>()).add(f[2]);
				names.putIfAbsent(f[2], Integer.parseInt(f[1]));
			}
			case "v" -> variables.add(f[2]);
			default -> { }
			}
		}
	}

	/** Until the program ends, or whoever types has had enough. */
	int serve(Socket design) throws IOException, InterruptedException {
		connect(design);
		reads(in, typed);
		stop(said.take(), "begin");
		return asked();
	}

	void connect(Socket design) throws IOException {
		to = design.getOutputStream();
		BufferedReader from = new BufferedReader(new InputStreamReader(design.getInputStream(), StandardCharsets.US_ASCII));
		Thread t = new Thread(() -> {
			try {
				for (String l; (l = from.readLine()) != null;) (l.startsWith("ok") || l.startsWith("no") || l.startsWith("w") ? answers : said).add(l);
			} catch (IOException e) {
				// Its end.
			}
			said.add(OVER);
			answers.add("no: it has ended");
		}, "design");
		t.setDaemon(true);
		t.start();
	}

	/** While it stands still: what whoever types wants, until there is nothing more to look at. */
	int asked() throws IOException, InterruptedException {
		for (;;) {
			if (!fields && System.console() != null) out.print("> ");  // somebody types
			out.flush();
			String l = typed.take();
			if (l == OVER) return 0;
			try {
				if (!command(l.strip().split("\\s+"))) return 0;
			} catch (NumberFormatException e) {
				no("that is no number" + e.getMessage().replaceFirst("For input string", ""));
			}
			if (now == null) return 0;
		}
	}

	@SuppressWarnings("StringOperationCanBeSimplified")
	static final String OVER = new String("");

	static void reads(BufferedReader from, BlockingQueue<String> to) {
		Thread t = new Thread(() -> {
			try {
				for (String l; (l = from.readLine()) != null;) to.add(l);
			} catch (IOException e) {
				// Its end.
			}
			to.add(OVER);
		});
		t.setDaemon(true);
		t.start();
	}

	void tell(String what) throws IOException {
		to.write((what + "\n").getBytes(StandardCharsets.US_ASCII));
		to.flush();
	}

	String ask(String what) throws IOException, InterruptedException {
		tell(what);
		for (; owed > 0; --owed) answers.take();
		return answers.take();
	}

	/** A line for a person, or the fields of it for a program. */
	void row(String line, Object... f) {
		out.println(fields ? Arrays.stream(f).map(Object::toString).collect(Collectors.joining("\t")) : line);
	}

	void no(String why) {
		row(why, "no", why);
	}

	void done() {
		if (fields) out.println("ok");
	}

	boolean command(String[] c) throws IOException, InterruptedException {
		String with = c.length > 1 ? c[1] : null;
		switch (c[0]) {
		case "", "halt" -> { }  // it has stopped
		case "q" -> {
			return false;
		}
		case "h", "help", "?" -> out.println(HELP);
		case "s" -> runs("step " + Integer.toHexString(with == null ? 1 : Integer.parseInt(with)));
		case "n" -> runs("next");
		case "c" -> runs("go");
		case "t" -> runs("trace " + Integer.toHexString(with == null ? 20 : Integer.parseInt(with)));
		case "b", "d" -> breakpoint(c[0].equals("b"), with);
		case "r" -> registers(true);
		case "x", "stack" -> stack(with == null ? 8 : Integer.parseInt(with));
		case "v" -> {
			boolean any = false;
			String[] w = ask("stack 0 " + Integer.toHexString(Math.max(1, variables.size()))).split(" ");
			for (int i = 0; i < variables.size(); ++i) {
				if (with != null && !variables.get(i).equals(with)) continue;
				long value = Long.parseLong(w[i + 1], 16);
				row(String.format("  %-14s %s", variables.get(i), both(value)), "var", variables.get(i), (int) value);
				any = true;
			}
			if (any) done(); else no("there is no variable " + with);
		}
		case "l" -> list(with == null ? 11 : Integer.parseInt(with));
		case "core" -> {
			int n = Integer.parseInt(with == null ? "0" : with);
			if (!ask("core " + Integer.toHexString(n)).equals("ok")) no("there is no core " + n);
			else {
				core = n;
				tell("state");
				stop(said.take(), "step");
			}
		}
		default -> no("there is no command " + c[0] + "; h lists them");
		}
		return true;
	}

	// ---- running ----

	private void breakpoint(boolean set, String with) throws IOException, InterruptedException {
		if (with == null) {
			breaks.forEach((a, w) -> row("  " + w + "  " + place(a), at(a)));
			done();
			return;
		}
		Integer a = where(with);
		if (a == null) return;
		if (!set && breaks.remove(a) == null) {
			no("there is no breakpoint at " + with);
			return;
		}
		if (set) breaks.put(a, with.toLowerCase());
		String what = (set ? "break " : "clear ") + Integer.toHexString(a);
		if (running) {
			tell(what);
			++owed;
		} else ask(what);
		if (set) {
			row("  " + place(a), at(a));
		} else done();
	}

	private Object[] at(int a) {
		At at = lines.get(a);
		return new Object[] { "at", a, name(a), at.file, at.line };
	}

	void runs(String how) throws IOException, InterruptedException {
		running = true;
		try {
			untilStopped(how);
		} finally {
			running = false;
		}
	}

	/** What is typed while it runs. For a person Enter, and nothing else: what is typed ahead is
	 *  for when it has stopped. A program is told that it runs: its question must not hold up the
	 *  breakpoint behind it. */
	void meanwhile(String t) throws IOException, InterruptedException {
		if (fields && (t.startsWith("b ") || t.startsWith("d "))) command(typed.take().split(" "));
		else if (t == OVER ? fields : t.isEmpty() || t.equals("halt")) {
			if (t != OVER) typed.take();
			ask("halt");
		} else if (fields) {
			typed.take();
			no("it runs");
		}
	}

	/** Whether what the design says is nobody's business but ours, and it runs on. */
	boolean passes(String l) throws IOException, InterruptedException {
		return false;
	}

	void untilStopped(String how) throws IOException, InterruptedException {
		if (how != null) ask(how);
		for (;;) {
			String l = said.poll(20, TimeUnit.MILLISECONDS);
			if (l == null) {
				String t = typed.peek();
				if (t != null) meanwhile(t);
			} else if (l.startsWith("t ")) {
				trace(numbers(l));
			} else if (!passes(l)) {
				stop(l, l.startsWith("s begin") ? "reset" : l.startsWith("s ") ? l.split(" ", 3)[1] : "");
				return;
			}
		}
	}

	static long[] numbers(String l) {
		return Arrays.stream(l.split(" ")).skip(3).mapToLong(x -> Long.parseLong(x, 16)).toArray();
	}

	void stop(String l, String why) {
		if (l == OVER || l.equals("end")) {
			row("the program has ended", "end");
			now = null;
			return;
		}
		now = numbers(l);
		if (fields) out.println("stop\t" + why + "\t" + state(now));
		else {
			out.println((why.equals("break") ? "breakpoint: " : why.equals("reset") ? "reset: " : "") + shown(now));
			registers(false);
		}
	}

	private String state(long[] s) {
		int pc = (int) s[0];
		At at = lines.getOrDefault(pc, new At("", 0));
		return name(pc) + "\t" + at.file + "\t" + at.line + "\t" + pc + "\t" + (int) s[1] + "\t" + (int) s[2] + "\t"
			+ Arrays.stream(s).skip(3).mapToObj(Long::toString).collect(Collectors.joining("\t"));
	}

	void trace(long[] s) {
		out.println(fields ? "trace\t-\t" + state(s) : shown(s));
	}

	// ---- showing ----

	/** Its label, and how far behind it. Bytecodes that are alike share theirs, and then it is the
	 *  last of them, or the one a breakpoint here was asked for by. */
	private String name(int pc) {
		String asked = breaks.get(pc);
		if (asked != null && labels.getOrDefault(pc, List.of()).contains(asked)) return asked;
		var l = labels.floorEntry(pc);
		return l == null ? "?" : l.getValue().get(l.getValue().size() - 1) + (l.getKey() == pc ? "" : "+" + (pc - l.getKey()));
	}

	private String place(int pc) {
		At at = lines.get(pc);
		return String.format("%-22s %-18s", name(pc), at == null ? "" : at.file + ":" + at.line);
	}

	private String shown(long[] s) {
		At at = lines.get((int) s[0]);
		return place((int) s[0]) + (at == null ? "" : text(at.file, at.line).strip().replace('\t', ' '));
	}

	private List<String> text(String file) {
		return texts.computeIfAbsent(file, f -> {
			try {
				return Files.readAllLines(sources.resolve(f), StandardCharsets.ISO_8859_1);
			} catch (IOException e) {
				return List.of();
			}
		});
	}

	private String text(String file, int line) {
		return line <= text(file).size() ? text(file).get(line - 1) : "";
	}

	private static String both(long word) {
		return (int) word + " 0x" + Long.toHexString(word);
	}

	private void registers(boolean all) {
		out.println("    A " + both(now[1]) + "  B " + both(now[2]) + "  SP " + now[3] + "  VP " + now[4]);
		if (all) out.println("    AR " + now[5] + "  jpc " + now[6] + "  operand " + both(now[7]) + "  microaddress " + now[0] + "  core " + core + "  cycle " + now[8]);
	}

	private void stack(int n) throws IOException, InterruptedException {
		int sp = (int) now[3], from = Math.max(0, sp - n + 3);
		row("  A      " + both(now[1]), "word", "A", (int) now[1]);
		row("  B      " + both(now[2]), "word", "B", (int) now[2]);
		if (n <= 2 || sp < from) {
			done();
			return;
		}
		String[] w = ask("stack " + Integer.toHexString(from) + " " + Integer.toHexString(Math.min(1024, sp - from + 1))).split(" ");
		for (int i = w.length - 1; i > 0; --i) {
			int at = from + i - 1, local = at - (int) now[4];
			long value = Long.parseLong(w[i], 16);
			row(String.format("  %-6d %s%s", at, both(value), local >= 0 && local < 32 ? "  VP+" + local : ""), "word", at, (int) value);
		}
		done();
	}

	private void list(int n) {
		At at = lines.get((int) now[0]);
		if (at == null) return;
		for (int i = Math.max(1, at.line - n / 2); i < at.line - n / 2 + n && i <= text(at.file).size(); ++i) {
			out.printf("%s%5d  %s%n", i == at.line ? "->" : "  ", i, text(at.file, i));
		}
	}

	// ---- finding ----

	/** The address of a label, a line or a number; null, once it has said that there is none. */
	private Integer where(String s) {
		if (names.containsKey(s.toLowerCase())) return names.get(s.toLowerCase());
		if (s.startsWith("0x")) {
			int a = Integer.parseInt(s.substring(2), 16);
			if (lines.containsKey(a)) return a;
		} else if (s.matches("(\\w+\\.\\w+:)?\\d+")) {
			String file = s.contains(":") ? s.replaceFirst(":.*", "") : lines.get((int) now[0]).file;
			int line = Integer.parseInt(s.replaceFirst(".*:", ""));
			// The first one there, or below.
			var best = lines.entrySet().stream().filter(e -> e.getValue().file.equals(file) && e.getValue().line >= line)
				.min(java.util.Comparator.comparingInt(e -> e.getValue().line));
			if (best.isPresent()) return best.get().getKey();
		}
		no("there is no " + s + " in the microcode");
		return null;
	}
}
