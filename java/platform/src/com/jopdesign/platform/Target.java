// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * A JOP that is being debugged, over its debug protocol (status item 224, step 5.5):
 * com.jopdesign.tools.DebugPort, the simulator's end, says what the messages are.
 */
final class Target {

	static final int BY_HAND = 0, AT_BREAKPOINT = 1, STEPPED = 2;

	private static final int SYNC = 0xa5, ALL = 0xff;
	private static final int HALT = 0x01, RESUME = 0x02, STEP_BYTECODE = 0x04, QUERY_STATUS = 0x06, RUN_TO_FRAME = 0x07;
	private static final int READ_REGISTERS = 0x10, READ_STACK = 0x11, READ_MEMORY = 0x12, WRITE_MEMORY = 0x14, WRITE_STACK = 0x16;
	private static final int SET_BREAKPOINT = 0x20, CLEAR_BREAKPOINT = 0x21, QUERY_INFO = 0xf1, LEAVE = 0xf2;
	private static final int ACK = 0x80, NAK = 0x81, HALTED = 0xc0, CONSOLE = 0xc1;
	/** The most data an answer has. */
	private static final int MOST = 64;
	/** Of a core's status. */
	private static final int HELD = 1, IDLE = 2;
	private static final int SECONDS = 10;

	/** It said no, or has gone. */
	static final class Refusal extends IOException {
		private static final long serialVersionUID = 1;

		Refusal(String why) {
			super(why);
		}
	}

	/** Where a halted core is. The two words on top of its stack are registers. */
	record State(int address, int vp, int sp, int a, int b) {
	}

	interface Listener {
		void halted(int core, int why);

		void gone();
	}

	private record Frame(int type, int core, byte[] data) {
	}

	private final OutputStream out;
	private final BlockingQueue<Frame> answers = new ArrayBlockingQueue<>(4);
	private final boolean[] halted = new boolean[256];
	private boolean gone;
	/** Commands sent by `quietly` whose answers are still to come. */
	private int owed;
	/** Somebody looks at the microcode, and the design's clock stands still meanwhile. */
	private final BooleanSupplier stands;
	final int cores;

	Target(InputStream in, OutputStream out, Listener listener) throws IOException {
		this(in, out, listener, () -> false);
	}

	Target(InputStream in, OutputStream out, Listener listener, BooleanSupplier stands) throws IOException {
		this.out = out;
		this.stands = stands;
		DataInputStream data = new DataInputStream(in);
		Thread reader = new Thread(() -> {
			try {
				for (;;) {
					Frame f = frame(data);
					if (f.type == CONSOLE) {
						if (prints(f.data)) throw new IOException("the program is over");
						continue;
					}
					if (f.type != HALTED) {
						synchronized (halted) {
							if (owed > 0 && (f.type == ACK || f.type == NAK)) {
								--owed;
								halted.notifyAll();
								continue;
							}
						}
						answers.add(f);
						continue;
					}
					synchronized (halted) {
						halted[f.core] = true;
						halted.notifyAll();
					}
					listener.halted(f.core, f.data[0] & 0xff);
				}
			} catch (IOException e) {
				synchronized (halted) {
					gone = true;
					halted.notifyAll();
				}
				answers.add(new Frame(NAK, 0, new byte[0]));
				listener.gone();
			}
		}, "target");
		reader.setDaemon(true);
		reader.start();
		byte[] info = ask(QUERY_INFO, 0).data;
		int n = 1;
		for (int i = 0; i < info.length; i += 2 + info[i + 1]) if (info[i] == 1) n = info[i + 2] & 0xff;
		cores = n;
		for (int i = 0; i < cores; ++i) {
			boolean is = (status(i) & HELD) != 0;
			synchronized (halted) {
				halted[i] |= is;
			}
		}
		haltAll();
	}

	private int status(int core) throws IOException {
		return ask(QUERY_STATUS, core).data[0];
	}

	private final StringBuilder line = new StringBuilder();

	/** What the program prints comes on the same line as the answers of a board. True once
	 *  it has said that it is over; the simulator ends there. */
	private boolean prints(byte[] text) {
		System.out.write(text, 0, text.length);
		System.out.flush();
		for (byte b : text) {
			if (b == '\n') line.setLength(0); else if (line.length() < 80) line.append((char) b);
			if (line.toString().equals("JVM exit!")) {
				System.out.println();
				return true;
			}
		}
		return false;
	}

	private static int crc(int crc, int b) {
		crc ^= b & 0xff;
		for (int i = 0; i < 8; ++i) crc = (crc & 1) != 0 ? crc >>> 1 ^ 0x8c : crc >>> 1;
		return crc;
	}

	private static Frame frame(DataInputStream in) throws IOException {
		for (;;) {
			while (in.readUnsignedByte() != SYNC) { }
			byte[] head = in.readNBytes(4);
			if (head.length < 4) throw new IOException("gone");
			int size = (head[1] & 0xff) << 8 | head[2] & 0xff;
			if (size > MOST) continue;		// it was no frame, but what went before
			byte[] data = in.readNBytes(size);
			int crc = 0;
			for (byte b : head) crc = crc(crc, b);
			for (byte b : data) crc = crc(crc, b);
			if (in.readUnsignedByte() == crc) return new Frame(head[0] & 0xff, head[3] & 0xff, data);
		}
	}

	private Frame ask(int type, int core, int... words) throws IOException {
		byte[] data = new byte[4 * words.length];
		for (int i = 0; i < data.length; ++i) data[i] = (byte) (words[i / 4] >> 24 - 8 * (i % 4));
		return ask(type, core, data);
	}

	/** Without waiting for the answer: a clock that is to stand still can do so before it comes. */
	private void quietly(int type, int core) throws IOException {
		settled();
		synchronized (halted) {
			++owed;
			if (type != HALT) halted[core] = false;
		}
		send(type, core, new byte[0]);
	}

	/** One bytecode, or on and on; and stopping at the next. */
	void stepQuietly(int core) throws IOException {
		quietly(STEP_BYTECODE, core);
	}

	void resumeQuietly(int core) throws IOException {
		quietly(RESUME, core);
	}

	void haltQuietly(int core) throws IOException {
		quietly(HALT, core);
	}

	/** Until nothing is owed: the next command comes after the answer to the last. */
	private void settled() throws IOException {
		synchronized (halted) {
			long end = System.nanoTime() + SECONDS * 1_000_000_000L;
			try {
				while (owed > 0 && !gone) {
					if (stands.getAsBoolean()) end = System.nanoTime() + SECONDS * 1_000_000_000L;
					if (System.nanoTime() > end) throw new Refusal("JOP does not answer");
					halted.wait(100);
				}
			} catch (InterruptedException e) {
				throw new Refusal("interrupted");
			}
		}
	}

	private Frame ask(int type, int core, byte[] data) throws IOException {
		settled();
		send(type, core, data);
		try {
			Frame answer;
			do answer = answers.poll(SECONDS, TimeUnit.SECONDS); while (answer == null && stands.getAsBoolean());
			if (answer == null) throw new Refusal("JOP does not answer");
			if (answer.type == NAK) throw new Refusal(answer.data.length == 0 ? "JOP has gone" : "JOP refuses message " + type + ": " + reason(answer.data[0]));
			return answer;
		} catch (InterruptedException e) {
			throw new Refusal("interrupted");
		}
	}

	private void send(int type, int core, byte[] data) throws IOException {
		byte[] frame = new byte[data.length + 6];
		frame[0] = (byte) SYNC;
		frame[1] = (byte) type;
		frame[2] = (byte) (data.length >> 8);
		frame[3] = (byte) data.length;
		frame[4] = (byte) core;
		System.arraycopy(data, 0, frame, 5, data.length);
		int crc = 0;
		for (int i = 1; i < frame.length - 1; ++i) crc = crc(crc, frame[i]);
		frame[frame.length - 1] = (byte) crc;
		out.write(frame);
		out.flush();
	}

	private static String reason(int code) {
		return switch (code) {
			case 1 -> "the core is not halted";
			case 2 -> "all the breakpoints it has are in use";
			case 4 -> "there is no such address";
			case 5 -> "there is no such breakpoint";
			default -> "it does not know it";
		};
	}

	private static int[] words(Frame f) {
		int[] w = new int[f.data.length / 4];
		for (int i = 0; i < f.data.length; ++i) w[i / 4] |= (f.data[i] & 0xff) << 24 - 8 * (i % 4);
		return w;
	}

	/** Is the program over? Then nothing is answered any more. */
	boolean ended() {
		synchronized (halted) {
			return gone;
		}
	}

	/** Gives the line back to the program. */
	void leave() throws IOException {
		ask(LEAVE, 0);
	}

	// ---- running ----

	/** Waits until core 0, halted before it had begun, is at its program's first bytecode. */
	void awaitStart() throws IOException, InterruptedException {
		for (long end = System.nanoTime() + SECONDS * 1_000_000_000L; !started(0); Thread.sleep(20)) {
			if (System.nanoTime() > end) throw new Refusal("the program does not start");
		}
	}

	/** Has this core been started? Core 0 starts the others. */
	boolean started(int core) throws IOException {
		return (status(core) & IDLE) == 0;
	}

	/** Halts every core, and returns once they are. */
	void haltAll() throws IOException {
		ask(HALT, ALL);
		try {
			synchronized (halted) {
				long end = System.nanoTime() + SECONDS * 1_000_000_000L;
				for (int i = 0; i < cores; ++i) {
					while (!halted[i]) {
						if (stands.getAsBoolean()) end = System.nanoTime() + SECONDS * 1_000_000_000L;
						long left = (end - System.nanoTime()) / 1_000_000;
						if (gone || left <= 0) throw new Refusal(gone ? "JOP has gone" : "core " + i + " does not halt");
						halted.wait(Math.min(left, 100));
					}
				}
			}
		} catch (InterruptedException e) {
			throw new Refusal("interrupted");
		}
	}

	private void go(int type, int core, int... words) throws IOException {
		synchronized (halted) {
			halted[core] = false;
		}
		ask(type, core, words);
	}

	void resume(int core) throws IOException {
		go(RESUME, core);
	}

	void step(int core) throws IOException {
		go(STEP_BYTECODE, core);
	}

	/** Until it is back in the frame with this VP, or further out. */
	void runToFrame(int core, int vp) throws IOException {
		go(RUN_TO_FRAME, core, vp);
	}

	/** Or until a method begins whose code is from here on and before there, in words. */
	void runToFrameOrInto(int core, int vp, int from, int to) throws IOException {
		go(RUN_TO_FRAME, core, vp, from, to);
	}

	/** On every core; the slots it took, for clearing it. */
	int[] setBreakpoint(int address) throws IOException {
		int[] slots = new int[cores];
		for (int i = 0; i < cores; ++i) {
			slots[i] = ask(SET_BREAKPOINT, i, new byte[] { 2, (byte) (address >> 24), (byte) (address >> 16), (byte) (address >> 8), (byte) address }).data[0] & 0xff;
		}
		return slots;
	}

	void clearBreakpoint(int[] slots) throws IOException {
		for (int i = 0; i < cores; ++i) ask(CLEAR_BREAKPOINT, i, new byte[] { (byte) slots[i] });
	}

	// ---- looking, at a halted core ----

	State state(int core) throws IOException {
		int[] r = words(ask(READ_REGISTERS, core));
		return new State(r[15], r[5], r[4], r[2], r[3]);
	}

	/** The words of its stack from this position. */
	int[] stack(int core, State s, int from, int n) throws IOException {
		int[] all = read(READ_STACK, core, from, n);
		for (int i = 0; i < n; ++i) {
			if (from + i == s.sp + 1) all[i] = s.b;
			if (from + i == s.sp + 2) all[i] = s.a;
		}
		return all;
	}

	int[] memory(int core, int from, int n) throws IOException {
		return read(READ_MEMORY, core, from, n);
	}

	/** Asks as often as it takes, for an answer holds only so much. */
	private int[] read(int type, int core, int from, int n) throws IOException {
		int[] all = new int[n];
		for (int have = 0; have < n;) {
			int[] some = words(ask(type, core, from + have, n - have));
			if (some.length == 0) throw new Refusal("JOP sent nothing");
			int take = Math.min(some.length, n - have);
			System.arraycopy(some, 0, all, have, take);
			have += take;
		}
		return all;
	}

	void writeStack(int core, int at, int value) throws IOException {
		ask(WRITE_STACK, core, at, value);
	}

	void writeMemory(int core, int at, int value) throws IOException {
		ask(WRITE_MEMORY, core, at, value);
	}
}
