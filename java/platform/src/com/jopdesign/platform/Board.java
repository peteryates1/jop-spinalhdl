// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A board's console: JOP's boot loader takes a program over it, and the program
 * prints to it (status item 223). What fpga/scripts/download.py does in the
 * repository, with a JDK alone.
 *
 * Java has no serial port. The port is a file, and the system's stty sets its speed
 * and makes it raw; Linux and macOS have both. The port is opened FIRST and set
 * after, because closing one can undo its settings.
 *
 * THE BOOT LOADER sends 0xAA every half second until it hears 0x55. It then takes
 * the image, 32-bit words with the top byte first, answers with their XOR, and
 * starts the program on a 0x00.
 */
final class Board implements AutoCloseable {

	private static final int READY = 0xAA;
	private static final int ACK = 0x55;
	private static final int TRIES = 3;
	private static final int CHUNK = 512;
	private static final int WRITE_SECONDS = 10;

	/** Something is wrong with the board, the cable or the port. */
	static final class Trouble extends Exception {
		private static final long serialVersionUID = 1;

		Trouble(String what) {
			super(what);
		}
	}

	private final String port;
	private final int baud;
	private final InputStream in;
	private final OutputStream out;
	/** What has arrived; -1 once the port is gone. */
	private final LinkedBlockingQueue<Integer> arrived = new LinkedBlockingQueue<>();

	/** Its clock can stand still for as long as somebody looks at it: no limit means anything. */
	private final boolean patient;

	private long limit(long ms) {
		return patient ? TimeUnit.DAYS.toMillis(1) : ms;
	}

	private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "writer");
		t.setDaemon(true);
		return t;
	});

	Board(String port, int baud) throws Trouble, InterruptedException {
		this.port = port;
		this.baud = baud;
		if (!Files.exists(Paths.get(port))) throw new Trouble("no port " + port + present());
		String holder = holder(port);
		if (holder != null) throw new Trouble(port + " is in use by " + holder);
		try {
			in = new FileInputStream(port);
			out = new FileOutputStream(port);
		} catch (IOException e) {
			throw new Trouble("cannot open " + port + ": " + e.getMessage() + ". Are you allowed to use it?");
		}
		// Another speed first. A USB bridge has been found at 9600 baud, twice, while the
		// system said what it was asked for; asking for the same again changed nothing, and
		// asking for another did (2026-12-30, a Pico with pico-dirtyJtag; cause not known).
		speed(baud / 2);
		speed(baud);
		patient = stepped(port);
		Thread reader = new Thread(this::read, "console");
		reader.setDaemon(true);
		reader.start();
	}

	/** The ports there are, for whoever named none or a wrong one. */
	static String present() {
		List<String> all = new ArrayList<>();
		for (String[] where : new String[][] { { "/dev/serial/by-id", "*" }, { "/dev", "cu.usb*" } }) {
			Path folder = Paths.get(where[0]);
			if (!Files.isDirectory(folder)) continue;
			try (DirectoryStream<Path> d = Files.newDirectoryStream(folder, where[1])) {
				d.forEach(p -> all.add(p.toString()));
			} catch (IOException e) {
				continue;
			}
		}
		java.util.Collections.sort(all);
		return all.isEmpty() ? " (no serial port was found)" : "; there are:\n  " + String.join("\n  ", all);
	}

	/** Another process with the port open: the two would each get half of what the
	 *  board says, which looks like a dead board. Linux says who, for this user's. */
	static String holder(String port) {
		Path proc = Paths.get("/proc");
		try {
			Path real = Paths.get(port).toRealPath();
			try (DirectoryStream<Path> processes = Files.newDirectoryStream(proc, "[0-9]*")) {
				for (Path p : processes) {
					try (DirectoryStream<Path> open = Files.newDirectoryStream(p.resolve("fd"))) {
						for (Path fd : open) {
							if (Files.isSymbolicLink(fd) && Files.readSymbolicLink(fd).equals(real)) {
								String command = new String(Files.readAllBytes(p.resolve("cmdline")), StandardCharsets.UTF_8);
								return "process " + p.getFileName() + " (" + command.replace('\0', ' ').trim() + ")";
							}
						}
					} catch (IOException e) {
						continue;		// another user's, or gone
					}
				}
			}
		} catch (IOException e) {
			return null;				// no /proc
		}
		return null;
	}

	/** A simulated design whose microcode is being debugged (jop microcode --board) is at the
	 *  other end: Linux says which process has it, and that one's command line the rest. */
	private static boolean stepped(String port) {
		try {
			String real = Paths.get(port).toRealPath().toString();
			if (!real.matches("/dev/pts/\\d+")) return false;
			try (DirectoryStream<Path> processes = Files.newDirectoryStream(Paths.get("/proc"), "[0-9]*")) {
				for (Path p : processes) {
					try {
						String command = Files.readString(p.resolve("cmdline"), StandardCharsets.ISO_8859_1);
						if (!command.contains("jop-model\0") || !command.contains("\0--steps\0")) continue;
						try (DirectoryStream<Path> open = Files.newDirectoryStream(p.resolve("fdinfo"))) {
							for (Path fd : open) if (Files.readString(fd).matches("(?s).*\\btty-index:\\s*" + real.substring(9) + "\\s.*")) return true;
						}
					} catch (IOException e) {
						continue;		// another user's, or gone
					}
				}
			}
		} catch (IOException e) {
			// No /proc: a board.
		}
		return false;
	}

	/** Raw, 8N1, no flow control, at this speed, once what was written has left. */
	private void speed(int rate) throws Trouble, InterruptedException {
		String flag = System.getProperty("os.name").startsWith("Mac") ? "-f" : "-F";
		try {
			Process p = new ProcessBuilder("stty", flag, port, Integer.toString(rate),
				"raw", "-echo", "cs8", "-cstopb", "-parenb", "-crtscts", "clocal", "cread").redirectErrorStream(true).start();
			String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
			if (p.waitFor() != 0) throw new Trouble("stty cannot set " + port + " to " + rate + " baud: " + said);
		} catch (IOException e) {
			throw new Trouble("this system has no stty, which sets the serial port's speed");
		}
	}

	private void read() {
		byte[] b = new byte[4096];
		try {
			for (int n; (n = in.read(b)) >= 0;) {
				for (int i = 0; i < n; ++i) arrived.add(b[i] & 0xff);
			}
		} catch (IOException e) {
			// unplugged, or closed: the end either way
		}
		arrived.add(-1);
	}

	/** The next byte within this time, or -1. */
	private int next(long ms) throws InterruptedException, Trouble {
		Integer b = arrived.poll(ms, TimeUnit.MILLISECONDS);
		if (b == null) return -1;
		if (b < 0) {
			arrived.add(-1);
			throw new Trouble(port + " has gone away");
		}
		return b;
	}

	/** On a thread of its own, with a limit: a USB bridge that has stalled takes
	 *  nothing more, and a write to it never returns. */
	private void write(byte[] b, int off, int n) throws Trouble, InterruptedException {
		try {
			writer.submit(() -> {
				out.write(b, off, n);
				return null;
			}).get(limit(WRITE_SECONDS * 1000), TimeUnit.MILLISECONDS);
		} catch (ExecutionException e) {
			throw new Trouble("cannot write to " + port + ": " + e.getCause().getMessage());
		} catch (TimeoutException e) {
			throw new Trouble(port + " takes no more data. Its USB adapter may have stalled: unplug it and try again");
		}
	}

	private void write(int b) throws Trouble, InterruptedException {
		write(new byte[] { (byte) b }, 0, 1);
	}

	/** Resets the JOP, so that whatever it was running its boot loader is waiting. */
	void reset() throws Trouble, InterruptedException {
		escape('R');
		Thread.sleep(400);
	}

	/**
	 * A break, and this letter within a tenth of a second: what the program can be sent
	 * is neither. The break is an ordinary zero at a sixteenth of the speed, which every
	 * USB bridge can send; not every one can send a real break.
	 */
	private void escape(char letter) throws Trouble, InterruptedException {
		speed(Math.min(9600, baud / 16));
		write(0);
		Thread.sleep(10);
		speed(baud);
		write(letter);
	}

	/** Asks for the line for the debugger: the board's side is jop.debug.DebugLink. */
	Line debugger() throws Trouble, InterruptedException {
		arrived.clear();
		escape('D');
		return new Line();
	}

	/** A line that is the debugger's always. */
	Line line() {
		arrived.clear();
		return new Line();
	}

	/** The bytes of the debug protocol, until this is closed. */
	final class Line extends InputStream {

		private volatile boolean closed;

		final OutputStream out = new OutputStream() {
			@Override
			public void write(int b) throws IOException {
				write(new byte[] { (byte) b }, 0, 1);
			}

			@Override
			public void write(byte[] b, int off, int n) throws IOException {
				try {
					Board.this.write(b, off, n);
				} catch (Trouble e) {
					throw new IOException(e.getMessage());
				} catch (InterruptedException e) {
					throw new IOException("interrupted");
				}
			}
		};

		@Override
		public int read() throws IOException {
			try {
				while (!closed) {
					int b = next(50);
					if (b >= 0) return b;
				}
				return -1;
			} catch (Trouble e) {
				throw new IOException(e.getMessage());
			} catch (InterruptedException e) {
				throw new IOException("interrupted");
			}
		}

		/** Nothing more is to come: whoever reads finds the end. */
		void end() {
			closed = true;
		}

		@Override
		public void close() {
			end();
		}
	}

	/** Sends the image, and starts it. */
	void load(int[] image) throws Trouble, InterruptedException {
		byte[] data = new byte[image.length * 4];
		int sum = 0;
		for (int i = 0; i < image.length; ++i) {
			for (int k = 0; k < 4; ++k) data[4 * i + k] = (byte) (image[i] >>> 24 - 8 * k);
			sum ^= image[i];
		}
		for (int attempt = 1;; ++attempt) {
			ready();
			send(data);
			int answer = 0;
			for (int k = 0; k < 4; ++k) {
				int b = next(limit(10_000));
				if (b < 0) throw new Trouble("the board did not answer once it had the program");
				answer = answer << 8 | b;
			}
			if (answer == sum) {
				write(0x00);
				return;
			}
			write(0xff);
			if (attempt == TRIES) throw new Trouble("the program arrived damaged " + TRIES + " times: is the cable good?");
			System.err.println("jop: it arrived damaged; sending it again");
		}
	}

	private void ready() throws Trouble, InterruptedException {
		arrived.clear();
		long end = System.nanoTime() + limit(30_000) * 1_000_000;
		while (next(100) != READY) {
			if (System.nanoTime() > end) {
				throw new Trouble("no JOP answers on " + port + " at " + baud + " baud. "
					+ "Is the FPGA loaded with this platform's design, and is this its console?");
			}
		}
		write(ACK);
		// More of the ready bytes can be on their way: until the line is quiet.
		Thread.sleep(50);
		while (next(20) >= 0) ;
	}

	/** No faster than the line, nor after a pause of the computer's: some USB bridges
	 *  take it all at once, and lose what they cannot hold. So each piece has its own
	 *  time, counted from the piece before it, as fpga/scripts/download.py does. */
	private void send(byte[] data) throws Trouble, InterruptedException {
		long due = System.nanoTime();
		for (int at = 0; at < data.length; at += CHUNK) {
			int n = Math.min(CHUNK, data.length - at);
			write(data, at, n);
			long now = System.nanoTime();
			if (due - now < 0) due = now;
			due += n * 10_000_000_000L / baud;
			// To the millisecond above, for a sleep is of whole ones.
			long early = (due - System.nanoTime() + 999_999) / 1_000_000;
			if (early > 0) Thread.sleep(early);
		}
	}

	interface Heard {
		void of(int b) throws IOException;
	}

	/** Gives on what the program prints, until that is enough. */
	void listen(Heard to, java.util.function.BooleanSupplier enough) throws Trouble, InterruptedException, IOException {
		while (!enough.getAsBoolean()) {
			int b = next(100);
			if (b >= 0) to.of(b);
		}
	}

	/**
	 * Copies what the program prints to the standard output, until it says that it
	 * has ended or this many seconds are over; 0 waits for ever. True if it ended.
	 */
	boolean console(int seconds) throws Trouble, InterruptedException {
		long end = seconds == 0 ? Long.MAX_VALUE : System.nanoTime() + seconds * 1_000_000_000L;
		StringBuilder line = new StringBuilder();
		while (System.nanoTime() < end) {
			int b = next(100);
			if (b < 0) {
				System.out.flush();
				continue;
			}
			System.out.write(b);
			if (b == '\n') line.setLength(0); else if (line.length() < 80) line.append((char) b);
			if (line.toString().equals("JVM exit!")) {
				System.out.println();
				return true;
			}
		}
		System.out.flush();
		return false;
	}

	@Override
	public void close() {
		// The reader is in a read that closing does not end, and a stalled writer in a
		// write; both are daemons, and the process is about to finish.
		try {
			out.close();
		} catch (IOException e) {
			return;
		}
	}

	/** The words of an image, as the linker writes it: numbers, with comments. */
	static int[] image(Path file) throws IOException, Trouble {
		String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
			.replaceAll("//[^\n]*", " ").replaceAll("(?s)/\\*.*?\\*/", " ");
		List<Integer> words = new ArrayList<>();
		for (String token : text.split("[\\s,]+")) {
			if (!token.isEmpty()) {
				try {
					words.add((int) Long.parseLong(token));
				} catch (NumberFormatException e) {
					throw new Trouble(file + " is not an image: it holds '" + token + "'");
				}
			}
		}
		// Its first word is its length.
		if (words.isEmpty() || words.get(0) != words.size()) throw new Trouble(file + " is not a whole image");
		return words.stream().mapToInt(Integer::intValue).toArray();
	}
}
