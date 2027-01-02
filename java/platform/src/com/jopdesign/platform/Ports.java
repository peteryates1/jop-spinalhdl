// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Which serial ports are the board's, on anybody's computer (status item 246): the console,
 * and the debugger's where that has a line of its own.
 *
 * JOP SAYS SO ITSELF. A board that waits for a program sends 0xAA twice a second at its
 * design's speed, and nothing else does: so listening is enough, and nothing is sent to
 * whatever else is connected.
 *
 * IT DOES NOT SAY WHICH DESIGN IT HAS, and with its program over it is silent. So first comes
 * the port that was used the last time for this kind of board, kept in the user's own
 * settings; then the one where a JOP waits; then the only one there is, or the only one with
 * the USB chip that this kind of board has. Else whoever asks has to say.
 *
 * The debugger's line says nothing by itself. It is on the same adapter as the console,
 * or it has to be named.
 *
 * To listen opens the port, and sets its speed; it is put back.
 */
final class Ports {

	private static final int READY = 0xAA;
	private static final int LISTEN_MS = 1300;

	/** One of them. */
	static final class Port {
		/** Its device now, /dev/ttyACM5; and its name that stays, /dev/serial/by-id/..., or the same. */
		final Path device, name;
		/** Who else has it open, or null. */
		String holder;
		boolean ready;
		int signs;

		private Port(Path device, Path name) {
			this.device = device;
			this.name = name;
		}

		/** Of a /dev/serial/by-id name, what is the same for all ports of one adapter. */
		private String adapter() {
			return name.getFileName().toString().replaceFirst("-if\\d+(-port\\d+)?$", "");
		}

		@Override
		public String toString() {
			return device + (name.equals(device) ? "" : "  " + name.getFileName().toString().replaceFirst("^usb-", "").replace('_', ' '));
		}

		private String state() {
			return holder != null ? "in use by " + holder : ready ? "a JOP waits for a program here" : "";
		}
	}

	/** The USB chips that boards have for their console, by the names of those in boards/. A Pico is not here:
	 *  what it is called is a matter of its program. */
	private static final Map<String, String> CHIPS = Map.of("CH340", "1a86:7523", "CH340N", "1a86:7523", "CP2102N", "10c4:ea60", "FT2232H", "0403:6010");

	private final int baud;
	private final String board, chip, part;
	/** Of a design with several systems, the one whose console is meant, and the others; null, and none, for any other design. */
	private final String system;
	private final List<String> others;
	private final List<Port> all = new ArrayList<>();

	/** Listens to all that are free. `part` is what the design's console is connected to. */
	Ports(int baud, String board, String part, String system, List<String> others) throws InterruptedException {
		this.baud = baud;
		this.board = board;
		this.part = part;
		this.system = system;
		this.others = others;
		this.chip = CHIPS.get(part);
		all.addAll(connected());
		List<Thread> ears = new ArrayList<>();
		for (Port p : all) {
			p.holder = Board.holder(p.device.toString());
			if (p.holder != null) continue;
			Thread t = new Thread(() -> {
				p.signs = signs(p.device.toString());
				p.ready = p.signs >= 2;
			}, "listens");
			t.start();
			ears.add(t);
		}
		for (Thread t : ears) t.join();
	}

	/** Its USB chip, vendor and product; "" if the system does not say. */
	private static String chip(Port p) {
		String other = System.getenv("JOP_DEV");
		try {
			Path at = (other == null ? Paths.get("/sys/class/tty") : Paths.get(other, "sys")).resolve(p.device.getFileName().toString()).resolve("device").toRealPath();
			for (; at != null; at = at.getParent()) {
				if (Files.isRegularFile(at.resolve("idVendor"))) return Files.readString(at.resolve("idVendor")).trim() + ":" + Files.readString(at.resolve("idProduct")).trim();
			}
		} catch (IOException e) {
			// macOS, or it has just been unplugged.
		}
		return "";
	}

	private static List<Port> connected() {
		// The tests have a folder of their own.
		String other = System.getenv("JOP_DEV");
		Path dev = Paths.get(other == null ? "/dev" : other);
		// ttyACM9 before ttyACM10.
		Map<String, Port> found = new TreeMap<>(Comparator.<String, String>comparing(p -> p.replaceFirst("\\d+$", ""))
			.thenComparingInt(String::length).thenComparing(Comparator.naturalOrder()));
		for (String pattern : List.of("ttyACM*", "ttyUSB*", "cu.usb*")) {
			try (DirectoryStream<Path> d = Files.newDirectoryStream(dev, pattern)) {
				d.forEach(p -> found.put(p.toString(), new Port(p, p)));
			} catch (IOException e) {
				// There is no such folder, and so no port.
			}
		}
		try (DirectoryStream<Path> d = Files.newDirectoryStream(dev.resolve("serial/by-id"))) {
			for (Path p : d) {
				Path at = p.getParent().resolve(Files.readSymbolicLink(p)).normalize();
				found.computeIfPresent(at.toString(), (k, old) -> new Port(at, p));
			}
		} catch (IOException e) {
			// macOS, or nothing is connected.
		}
		return new ArrayList<>(found.values());
	}

	/** How often the ready sign comes there; 0 if anything else does. */
	private int signs(String port) {
		String before = stty(port, "-g");
		if (before == null) return 0;
		int signs = 0;
		// A read ends after a tenth of a second, and so nobody is left reading who takes from the next.
		if (stty(port, Integer.toString(baud), "raw", "-echo", "cs8", "-cstopb", "-parenb", "-crtscts", "clocal", "cread", "min", "0", "time", "1") != null) {
			try (FileInputStream in = new FileInputStream(port)) {
				byte[] b = new byte[256];
				long end = System.nanoTime() + LISTEN_MS * 1_000_000L;
				listening:
				while (System.nanoTime() < end) {
					int n = in.read(b);
					for (int i = 0; i < n; ++i) {
						if ((b[i] & 0xff) != READY) {
							signs = 0;
							break listening;
						}
						++signs;
					}
				}
			} catch (IOException e) {
				signs = 0;
			}
		}
		stty(port, before);
		return signs;
	}

	/** What it says, or null if it cannot. */
	private static String stty(String port, String... how) {
		List<String> line = new ArrayList<>(List.of("stty", System.getProperty("os.name").startsWith("Mac") ? "-f" : "-F", port));
		line.addAll(List.of(how));
		try {
			Process p = new ProcessBuilder(line).redirectErrorStream(true).start();
			String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
			return p.waitFor() == 0 ? said : null;
		} catch (IOException e) {
			return null;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
	}

	// ---- which one ----

	String console() throws Board.Trouble {
		if (all.isEmpty()) throw new Board.Trouble("no serial port was found: is the board connected, and does it have power?");
		List<Port> ready = all.stream().filter(p -> p.ready).collect(Collectors.toList());
		List<Port> free = all.stream().filter(p -> p.holder == null).collect(Collectors.toList());
		String last = settings().getProperty(of(board, system) + ".console", "");
		for (Port p : free) if (p.name.toString().equals(last)) return found(system == null ? "the board" : system, p);
		if (system != null) return ofSeveral(ready, free);
		if (ready.size() == 1) return found("the board", ready.get(0));
		if (!ready.isEmpty()) throw new Board.Trouble("on several ports a JOP waits for a program. Say once which it is, with --port, and it is remembered:" + list(ready));
		if (free.size() == 1) return found("the board", free.get(0));
		List<Port> fit = chip == null ? List.of() : free.stream().filter(p -> chip.equals(chip(p))).collect(Collectors.toList());
		if (fit.size() == 1) return found("the board", fit.get(0));
		throw new Board.Trouble("no board says that it waits for a program; one whose program has ended is silent. Say once which port is the board's, with --port or in the project's settings, and it is remembered. If it still does not answer, its FPGA does not have this design"
			+ (fit.isEmpty() ? ":" + list(all) : ". These have the USB chip of this kind of board:" + list(fit)));
	}

	/** Both say that they wait, and neither which it is. So it is the one that is left when the others' are known, and is not guessed. */
	private String ofSeveral(List<Port> ready, List<Port> free) throws Board.Trouble {
		Properties kept = settings();
		List<String> known = others.stream().map(o -> kept.getProperty(of(board, o) + ".console")).filter(java.util.Objects::nonNull).collect(Collectors.toList());
		ready.removeIf(p -> known.contains(p.name.toString()));
		free.removeIf(p -> known.contains(p.name.toString()));
		if (known.size() == others.size() && ready.size() == 1) return found(system, ready.get(0));
		throw new Board.Trouble("which port is the console of " + system + "? This design has another for " + String.join(" and ", others) + ". It is where the board's " + part
			+ " is connected. Say it once with --port, and it is remembered:" + list(ready.size() > others.size() - known.size() ? ready : free));
	}

	/** What the ports of this board are kept under, or of one of its systems. */
	static String of(String board, String system) {
		return system == null ? board : board + "." + system;
	}

	/** The one beside the console. */
	String debugger(String console) throws Board.Trouble {
		Port of = null;
		for (Port p : all) if (p.name.toString().equals(console) || p.device.toString().equals(console)) of = p;
		if (of != null) {
			String adapter = of.adapter();
			List<Port> beside = new ArrayList<>();
			for (Port p : all) if (p != of && !p.name.equals(p.device) && p.adapter().equals(adapter)) beside.add(p);
			if (beside.size() == 1 && beside.get(0).holder == null) return found("its debugger", beside.get(0));
			String last = settings().getProperty(board + ".debugger", "");
			for (Port p : all) if (p != of && p.holder == null && p.name.toString().equals(last)) return found("its debugger", p);
		}
		throw new Board.Trouble("which port is the debugger's line? It is not on the console's adapter. Say it once with --debug-port, and it is remembered:" + list(all));
	}

	private static String found(String what, Port p) {
		System.err.println("jop: " + what + " is on " + p);
		return p.name.toString();
	}

	private static String list(List<Port> ports) {
		return ports.stream().map(p -> "\n  " + p + (p.holder == null ? "" : "  (" + p.state() + ")")).collect(Collectors.joining());
	}

	void print() {
		if (all.isEmpty()) System.out.println("no serial port was found");
		for (Port p : all) System.out.println(p + (p.state().isEmpty() ? "" : "  -- " + p.state()));
	}

	// ---- the user's own settings: the last port of each kind of board ----

	private static Path file() {
		String at = System.getenv("XDG_CONFIG_HOME");
		return (at == null || at.isEmpty() ? Paths.get(System.getProperty("user.home"), ".config") : Paths.get(at)).resolve("jop/ports.properties");
	}

	private static Properties settings() {
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(file())) {
			p.load(r);
		} catch (IOException e) {
			// None yet.
		}
		return p;
	}

	/** This one as a person knows it. */
	String shown(String name) {
		return all.stream().filter(p -> p.name.toString().equals(name)).map(Port::toString).findFirst().orElse(name);
	}

	static String kept(String what) {
		return settings().getProperty(what, "");
	}

	static void keep(String what, String value) {
		Properties p = settings();
		if (!value.equals(p.setProperty(what, value))) store(p);
	}

	/** Where one may be waiting: the sign was heard, if only once. */
	List<String> perhaps() {
		return all.stream().filter(p -> p.signs > 0).map(p -> p.name.toString()).collect(Collectors.toList());
	}

	/** Where a JOP waits now. */
	List<String> waiting() {
		return all.stream().filter(p -> p.ready).map(p -> p.name.toString()).collect(Collectors.toList());
	}

	/** It has worked: the next time it is the first to be thought of. Not one that a program made, as jop model does. */
	static void keep(String board, String system, String console, String debugger) {
		Properties p = settings();
		boolean changed = false;
		for (Port c : connected()) {
			String name = c.name.toString();
			for (String[] is : new String[][] { { console, ".console" }, { debugger, ".debugger" } }) {
				if (name.equals(is[0]) || c.device.toString().equals(is[0])) {
					changed |= !name.equals(p.setProperty(of(board, system) + is[1], name));
					// It was taken for the other system's.
					if (system != null) changed |= p.entrySet().removeIf(e -> e.getValue().equals(name) && e.getKey().toString().startsWith(board + ".") && !e.getKey().equals(of(board, system) + is[1]));
				}
			}
		}
		if (changed) store(p);
	}

	private static void store(Properties p) {
		try {
			Files.createDirectories(file().getParent());
			try (Writer w = Files.newBufferedWriter(file())) {
				p.store(w, "the serial ports that boards were on, by jop");
			}
		} catch (IOException e) {
			System.err.println("jop: cannot keep the port for the next time: " + e.getMessage());
		}
	}
}
