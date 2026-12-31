// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Which programmer has the board, on anybody's computer (status item 247). openFPGALoader lists
 * those that are connected, and each is asked for the chip that it is connected to: the design
 * knows its FPGA's identity. It takes a twentieth of a second, and changes nothing.
 *
 * Two boards can have the same chip. Then it is the one that this kind of board was loaded
 * through the last time, or whoever asks has to say.
 */
final class Programmer {

	/** Something is wrong with the programmer, or there is none. */
	static final class Trouble extends Exception {
		private static final long serialVersionUID = 1;

		Trouble(String what) {
			super(what);
		}
	}

	/** openFPGALoader's names of cables, by those of its list: that has the USB chip for these. */
	private static final Map<String, String> CABLES = Map.of("ftdi2232", "ft2232", "ftdi4232", "ft4232", "ftdi232h", "ft232", "ft232h", "ft232", "digilent", "digilent");

	private final String cable, at, serial, shown;
	private final List<Long> chips = new ArrayList<>();
	/** Why it could not be asked, or null. */
	private String silent;

	private Programmer(String cable, String at, String serial, String shown) {
		this.cable = cable;
		this.at = at;
		this.serial = serial;
		this.shown = shown;
	}

	private static String program() {
		String said = System.getenv("OPENFPGALOADER");
		return said == null || said.isEmpty() ? "openFPGALoader" : said;
	}

	private static String said(List<String> args) throws Trouble, InterruptedException {
		List<String> line = new ArrayList<>(List.of(program()));
		line.addAll(args);
		try {
			Process p = new ProcessBuilder(line).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null"))).start();
			// One that hangs is a programmer that has stalled.
			java.util.concurrent.CompletableFuture<byte[]> all = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
				try {
					return p.getInputStream().readAllBytes();
				} catch (IOException e) {
					return new byte[0];
				}
			});
			if (!p.waitFor(20, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				return "it does not answer";
			}
			return new String(all.join(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new Trouble("openFPGALoader loads an FPGA, and is not installed: your system may have it as a package, or https://github.com/trabucayre/openFPGALoader");
		}
	}

	private static final Pattern LINE = Pattern.compile("(?m)^(\\d+) +(\\d+) +0x\\p{XDigit}{4}:0x\\p{XDigit}{4} +(\\S+) +(.*)$"),
		CHIP = Pattern.compile("(?m)^\\s*idcode\\s+0x(\\p{XDigit}+)");

	/** All that are connected, and what each has. */
	private static List<Programmer> connected() throws Trouble, InterruptedException {
		String list = said(List.of("--scan-usb"));
		List<Programmer> all = new ArrayList<>();
		int serials = Math.max(0, list.lines().filter(l -> l.startsWith("Bus device")).mapToInt(l -> l.indexOf("serial")).findFirst().orElse(0));
		for (Matcher m = LINE.matcher(list); m.find();) {
			String line = m.group(), kind = m.group(3).toLowerCase(java.util.Locale.ROOT);
			String serial = serials > 0 && line.length() > serials ? line.substring(serials).trim().split("\\s+")[0] : "";
			Programmer p = new Programmer(CABLES.getOrDefault(kind, m.group(3)), Integer.parseInt(m.group(1)) + ":" + Integer.parseInt(m.group(2)), serial, m.group(4).trim().replaceAll(" +", " "));
			String said = said(List.of("-c", p.cable, "--busdev-num", p.at, "--detect"));
			for (Matcher c = CHIP.matcher(said); c.find();) p.chips.add(Long.parseLong(c.group(1), 16));
			if (p.chips.isEmpty()) p.silent = said.lines().filter(l -> l.matches("(?i).*(fail|error|unable|not answer).*")).findFirst().orElse(null);
			all.add(p);
		}
		return all;
	}

	/** The one for this chip. Its first four bits are the chip's version. */
	static Programmer of(long chip, String board, String named) throws Trouble, InterruptedException {
		List<Programmer> all = connected();
		if (all.isEmpty()) throw new Trouble("no programmer is connected that openFPGALoader knows: is the board connected, and does it have power?");
		List<Programmer> fit = all.stream().filter(p -> p.chips.stream().anyMatch(c -> (c & 0xfffffff) == (chip & 0xfffffff))).collect(Collectors.toList());
		if (fit.isEmpty()) {
			throw new Trouble(String.format("no programmer has the FPGA of this design, %08x. Does its board have power? There are:", chip)
				+ all.stream().map(p -> "\n  " + p + "  -- " + (p.silent != null ? p.silent.trim() : p.chips.isEmpty() ? "nothing answers" : p.chips.stream().map(c -> String.format("%08x", c)).collect(Collectors.joining(", ")))).collect(Collectors.joining()));
		}
		if (named != null) {
			for (Programmer p : fit) if (p.serial.equals(named) || p.at.equals(named)) return p;
			throw new Trouble("the programmer " + named + " is not one with this design's FPGA:" + list(fit));
		}
		if (fit.size() == 1) return fit.get(0);
		String last = Ports.kept(board + ".programmer");
		for (Programmer p : fit) if (p.serial.equals(last)) return p;
		throw new Trouble("several boards have this design's FPGA. Say once which it is, with --programmer and its number, and it is remembered:" + list(fit));
	}

	/** The instruction that reads the user code, and its length in bits, by the FPGA's name. */
	private static String[] userCode(String fpga) {
		if (fpga.startsWith("XC7")) return new String[] { "6", "08" };
		if (fpga.startsWith("LFE5")) return new String[] { "8", "C0" };
		if (fpga.matches("(EP|10M|5C).*")) return new String[] { "10", "007" };
		return null;
	}

	/**
	 * Whether the FPGA has the design with this fingerprint (fpga/scripts/fingerprint.py), which is its
	 * user code. It is read by JTAG, and whatever runs there runs on. False too for a design from
	 * before there were any, for an FPGA with none, and for one that is not known here.
	 */
	boolean holds(String fingerprint, String fpga) throws Trouble, InterruptedException {
		String[] read = userCode(fpga);
		if (read == null) return false;
		try {
			Path svf = java.nio.file.Files.createTempFile("jop", ".svf");
			try {
				java.nio.file.Files.writeString(svf, "TRST OFF;\nENDIR IDLE;\nENDDR IDLE;\nSTATE RESET;\nSTATE IDLE;\nSIR " + read[0] + " TDI (" + read[1]
					+ ");\nSDR 32 TDI (00000000) TDO (" + fingerprint.toUpperCase(java.util.Locale.ROOT) + ") MASK (FFFFFFFF);\n");
				String said = said(List.of("-c", cable, "--busdev-num", at, svf.toString()));
				return said.contains("end of SVF file") && !said.contains("isn't the one expected");
			} finally {
				java.nio.file.Files.delete(svf);
			}
		} catch (IOException e) {
			throw new Trouble("cannot write a file for openFPGALoader: " + e.getMessage());
		}
	}

	private static String list(List<Programmer> some) {
		return some.stream().map(p -> "\n  " + p).collect(Collectors.joining());
	}

	/** Loads it, and remembers that. */
	void load(Path design, String board) throws Trouble, InterruptedException {
		try {
			int rc = new ProcessBuilder(program(), "-c", cable, "--busdev-num", at, design.toString()).redirectErrorStream(true).inheritIO().start().waitFor();
			if (rc != 0) throw new Trouble("openFPGALoader could not load the FPGA (above)");
		} catch (IOException e) {
			throw new Trouble("openFPGALoader does not start: " + e.getMessage());
		}
		if (!serial.isEmpty()) Ports.keep(board + ".programmer", serial);
	}

	@Override
	public String toString() {
		return shown + " (" + at + ")";
	}
}
