// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.tools;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * JopSim's end of JOP's debug protocol (status item 224, step 5.5), as the hardware's
 * jop.debug.DebugController answers it, over a socket in place of a UART. With
 * <code>-Djopsim.debug=port</code> JopSim connects there and waits, halted before its
 * first bytecode, for what it is told.
 *
 * A frame is A5, the type, the length of what it carries in two bytes, the core, what it
 * carries, and a CRC-8/MAXIM of all but the A5. This is version 1.1; 5.6 brings the
 * hardware to it. What 1.1 has and 1.0 has not:
 * <ul>
 * <li>register 0F, the bytecode to run next, as the byte address of it in memory; and a
 *     breakpoint of type 2, on such an address. A position in the method cache, which is
 *     what 1.0 has, is another method's a moment later.
 * <li>07, run until the core is at a bytecode with VP at or below the one given: back in
 *     that frame or further out, however it came there, by a return or an exception; or,
 *     with a range of memory, at the start of a method whose code is in it.
 * <li>16, write a word of the stack; and stack positions of 32 bits.
 * <li>a core that is told to go on does the bytecode it was halted at, breakpoint or not.
 * </ul>
 * A halted core is always between two bytecodes here. The hardware's can be inside one.
 */
final class DebugPort {

	private static final int SYNC = 0xa5;
	private static final int HALT = 0x01, RESUME = 0x02, STEP_BYTECODE = 0x04, QUERY_STATUS = 0x06, RUN_TO_FRAME = 0x07;
	private static final int READ_REGISTERS = 0x10, READ_STACK = 0x11, READ_MEMORY = 0x12, WRITE_MEMORY = 0x14, WRITE_STACK = 0x16;
	private static final int SET_BREAKPOINT = 0x20, CLEAR_BREAKPOINT = 0x21, PING = 0xf0, QUERY_INFO = 0xf1;
	private static final int ACK = 0x80, NAK = 0x81, REGISTERS = 0x82, STACK_DATA = 0x83, MEMORY_DATA = 0x84, STATUS = 0x85;
	private static final int TARGET_INFO = 0x87, PONG = 0x88, HALTED = 0xc0;
	private static final int NOT_HALTED = 1, NO_FREE_SLOTS = 2, INVALID_ADDR = 4, INVALID_SLOT = 5, UNKNOWN = 0xff;
	private static final int BY_HAND = 0, AT_BREAKPOINT = 1, STEPPED = 2, AT_RESET = 3;
	private static final int ALL = 0xff, NO_SLOT = 0xff, SLOTS = 255, BY_ADDRESS = 2;
	/** Words in one answer, as the hardware has room for. */
	private static final int MOST = 16;

	private static final class Core {
		final JopSim sim;
		boolean halted, toHalt, stepping, leaving;
		int why;
		/** Halt with VP here or below; -1 for never. */
		int frame = -1;
		/** Or at the start of a method whose code is from here on and before there, in words. */
		int from, to;
		final int[] at = new int[SLOTS];		// 0 for a free slot
		int used;

		Core(JopSim sim) {
			this.sim = sim;
		}
	}

	private static final class Command {
		int type, core;
		byte[] data;

		int word(int at) {
			return (data[at] & 0xff) << 24 | (data[at + 1] & 0xff) << 16 | (data[at + 2] & 0xff) << 8 | data[at + 3] & 0xff;
		}
	}

	private final Core[] cores;
	private final OutputStream out;
	private final LinkedBlockingQueue<Command> commands = new LinkedBlockingQueue<Command>();

	/** Connects, with every core halted. All but core 0 are parked as well, until core 0
	 *  starts them: they can be told to go on, and there is nothing to read in them. */
	DebugPort(int port, JopSim[] sims) throws IOException {
		cores = new Core[sims.length];
		for (int i = 0; i < sims.length; ++i) {
			cores[i] = new Core(sims[i]);
			cores[i].halted = true;
			cores[i].why = AT_RESET;
		}
		Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
		socket.setTcpNoDelay(true);
		out = socket.getOutputStream();
		final DataInputStream in = new DataInputStream(socket.getInputStream());
		Thread reader = new Thread("debug port") {
			public void run() {
				try {
					for (;;) commands.add(command(in));
				} catch (IOException e) {
					// The debugger has gone, and with it whoever could let the program go on.
					System.exit(0);
				}
			}
		};
		reader.setDaemon(true);
		reader.start();
	}

	static int crc(int crc, int b) {
		crc ^= b & 0xff;
		for (int i = 0; i < 8; ++i) crc = (crc & 1) != 0 ? crc >>> 1 ^ 0x8c : crc >>> 1;
		return crc;
	}

	/** The next whole one: what is damaged is passed over, as the hardware does. */
	private static Command command(DataInputStream in) throws IOException {
		for (;;) {
			while (in.readUnsignedByte() != SYNC) { }
			byte[] head = new byte[4];
			in.readFully(head);
			Command c = new Command();
			c.type = head[0] & 0xff;
			c.data = new byte[(head[1] & 0xff) << 8 | head[2] & 0xff];
			c.core = head[3] & 0xff;
			in.readFully(c.data);
			int crc = 0;
			for (byte b : head) crc = crc(crc, b);
			for (byte b : c.data) crc = crc(crc, b);
			if (in.readUnsignedByte() == crc) return c;
		}
	}

	private void send(int type, int core, byte... data) {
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
		try {
			out.write(frame);
			out.flush();
		} catch (IOException e) {
			System.exit(0);
		}
	}

	private static byte[] bytes(int... words) {
		byte[] b = new byte[4 * words.length];
		for (int i = 0; i < b.length; ++i) b[i] = (byte) (words[i / 4] >> 24 - 8 * (i % 4));
		return b;
	}

	// ---- the simulator's side ----

	/** Takes what has been asked. With every core that has started halted, waits for more. */
	void serve() {
		for (;;) {
			Command c = commands.poll();
			if (c == null) {
				if (running()) return;
				try {
					c = commands.take();
				} catch (InterruptedException e) {
					return;
				}
			}
			answer(c);
		}
	}

	private boolean running() {
		for (int i = 0; i < cores.length; ++i) {
			if (JopSim.started(i) && !cores[i].halted) return true;
		}
		return false;
	}

	/** Asked at a bytecode's boundary: is this core halted, or told to halt? */
	boolean halted(int core) {
		Core c = cores[core];
		if (c.toHalt) halt(core, BY_HAND, NO_SLOT);
		return c.halted;
	}

	/** Asked just before a bytecode is run: does the core halt here instead? */
	boolean stopsAt(int core) {
		Core c = cores[core];
		if (c.leaving) {
			c.leaving = false;
			return false;
		}
		if (c.used > 0) {
			int here = address(c.sim);
			for (int i = 0; i < SLOTS; ++i) {
				if (c.at[i] == here) {
					halt(core, AT_BREAKPOINT, i);
					return true;
				}
			}
		}
		if (c.stepping || c.sim.getVP() <= c.frame || c.to > 0 && begins(c)) {
			halt(core, STEPPED, NO_SLOT);
			return true;
		}
		return false;
	}

	private static boolean begins(Core c) {
		int code = c.sim.getMemValue(c.sim.getMP()) >>> 10;
		return code >= c.from && code < c.to && address(c.sim) == 4 * code;
	}

	/** Where in memory the bytecode is that the core runs next, in bytes. */
	private static int address(JopSim s) {
		return (s.getMemValue(s.getMP()) >>> 10) * 4 + s.corrPc(s.getPC());
	}

	private void halt(int core, int why, int slot) {
		Core c = cores[core];
		c.halted = true;
		c.toHalt = c.stepping = false;
		c.frame = -1;
		c.to = 0;
		c.why = why;
		send(HALTED, core, (byte) why, (byte) slot);
	}

	private void go(Core c, boolean stepping, int frame) {
		if (!c.halted) return;
		c.halted = false;
		c.leaving = true;
		c.stepping = stepping;
		c.frame = frame;
	}

	// ---- answers ----

	private void nak(Command c, int code) {
		send(NAK, c.core, (byte) code);
	}

	private void answer(Command c) {
		if (c.type == PING) {
			send(PONG, c.core);
			return;
		}
		if (c.type == QUERY_INFO) {
			int depth = Math.min(JopSim.MAX_STACK, 0xffff), memory = JopSim.MAX_MEM;
			send(TARGET_INFO, c.core, (byte) 1, (byte) 1, (byte) cores.length, (byte) 2, (byte) 1, (byte) SLOTS,
				(byte) 3, (byte) 2, (byte) (depth >> 8), (byte) depth,
				(byte) 4, (byte) 4, (byte) (memory >> 24), (byte) (memory >> 16), (byte) (memory >> 8), (byte) memory,
				(byte) 8, (byte) 2, (byte) 1, (byte) 1);
			return;
		}
		if (c.core == ALL && (c.type == HALT || c.type == RESUME)) {
			// The answer first: what halts says so after it.
			send(ACK, c.core);
			for (int i = 0; i < cores.length; ++i) {
				if (c.type == RESUME) go(cores[i], false, -1); else stop(i);
			}
			return;
		}
		if (c.core >= cores.length) {
			nak(c, UNKNOWN);
			return;
		}
		Core core = cores[c.core];
		switch (c.type) {
		case HALT:
			send(ACK, c.core);
			stop(c.core);
			return;
		case QUERY_STATUS:
			send(STATUS, c.core, (byte) ((JopSim.started(c.core) ? 0 : 2) | (core.halted ? 1 : 0)), (byte) core.why);
			return;
		case SET_BREAKPOINT: {
			int at = c.data.length == 5 && c.data[0] == BY_ADDRESS ? c.data[1] << 24 | (c.data[2] & 0xff) << 16 | (c.data[3] & 0xff) << 8 | c.data[4] & 0xff : 0;
			if (at <= 0) {
				nak(c, INVALID_ADDR);
				return;
			}
			for (int i = 0; i < SLOTS; ++i) {
				if (core.at[i] == 0) {
					core.at[i] = at;
					++core.used;
					send(ACK, c.core, (byte) i);
					return;
				}
			}
			nak(c, NO_FREE_SLOTS);
			return;
		}
		case CLEAR_BREAKPOINT: {
			int slot = c.data[0] & 0xff;
			if (slot >= SLOTS || core.at[slot] == 0) {
				nak(c, INVALID_SLOT);
				return;
			}
			core.at[slot] = 0;
			--core.used;
			send(ACK, c.core);
			return;
		}
		default:
			break;
		}
		if (!core.halted || !JopSim.started(c.core) && c.type != RESUME) {
			nak(c, NOT_HALTED);
			return;
		}
		JopSim s = core.sim;
		switch (c.type) {
		case RESUME:
			send(ACK, c.core);
			go(core, false, -1);
			return;
		case STEP_BYTECODE:
			send(ACK, c.core);
			go(core, true, -1);
			return;
		case RUN_TO_FRAME:
			send(ACK, c.core);
			go(core, false, c.word(0));
			core.from = c.data.length == 12 ? c.word(4) : 0;
			core.to = c.data.length == 12 ? c.word(8) : 0;
			return;
		case READ_REGISTERS: {
			int[] r = new int[16];
			r[1] = s.corrPc(s.getPC());
			r[2] = s.getStackValue(s.getSP());
			r[3] = s.getStackValue(s.getSP() - 1);
			r[4] = s.getSP() - 2;		// the register's: the two words above are in A and B
			r[5] = s.getVP();
			r[15] = address(s);
			send(REGISTERS, c.core, bytes(r));
			return;
		}
		case READ_STACK: {
			int from = c.word(0), n = Math.min(c.word(4), MOST);
			if (from < 0 || n <= 0 || from + n > JopSim.MAX_STACK) {
				nak(c, INVALID_ADDR);
				return;
			}
			int[] w = new int[n];
			for (int i = 0; i < n; ++i) {
				int v = s.getStackValue(from + i);
				// In registers, and their places in the stack hold something older.
				w[i] = from + i > s.getSP() - 2 ? ~v : v;
			}
			send(STACK_DATA, c.core, bytes(w));
			return;
		}
		case WRITE_STACK: {
			int at = c.word(0);
			// Its two top words are in registers, where nothing a debugger may change is.
			if (at < 0 || at > s.getSP() - 2) {
				nak(c, INVALID_ADDR);
				return;
			}
			s.setStackValue(at, c.word(4));
			send(ACK, c.core);
			return;
		}
		case READ_MEMORY: {
			int from = c.word(0), n = Math.min(c.word(4), MOST);
			if (from < 0 || n <= 0 || from + n > JopSim.MAX_MEM) {
				nak(c, INVALID_ADDR);
				return;
			}
			int[] w = new int[n];
			for (int i = 0; i < n; ++i) w[i] = s.getMemValue(from + i);
			send(MEMORY_DATA, c.core, bytes(w));
			return;
		}
		case WRITE_MEMORY: {
			int at = c.word(0);
			if (at < 0 || at >= JopSim.MAX_MEM) {
				nak(c, INVALID_ADDR);
				return;
			}
			// As a write by the program: the collector has to hear of a reference.
			s.writeMem(at, c.word(4), JopSim.Access.INTERN);
			send(ACK, c.core);
			return;
		}
		default:
			nak(c, UNKNOWN);
		}
	}

	private void stop(int core) {
		Core c = cores[core];
		if (c.halted) return;
		// At once if it is between two bytecodes: one that waits for a collection to end
		// does not get to its next while the core that collects is halted.
		if (c.sim.getLocalCnt() == 0 || !JopSim.started(core)) halt(core, BY_HAND, NO_SLOT); else c.toHalt = true;
	}
}
