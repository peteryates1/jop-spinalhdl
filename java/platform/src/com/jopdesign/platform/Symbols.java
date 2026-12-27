// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;

/**
 * What the linker says of an image, read from image.jop.debug (status item 224, step
 * 5.5): com.jopdesign.build.DebugInfo, which writes it, says what is in it.
 */
final class Symbols {

	static final int STATIC = 0x8, NATIVE = 0x100, INTERFACE = 0x200, ABSTRACT = 0x400;

	static final class Type {
		String name, up, source;
		int struct, flags;
		String[] interfaces;
		final List<Field> fields = new ArrayList<>();
		final List<Method> methods = new ArrayList<>();

		String signature() {
			return "L" + name.replace('.', '/') + ";";
		}

		boolean isInterface() {
			return (flags & INTERFACE) != 0;
		}

		/** JOP's own workings, which carry out bytecodes and start the program: in its
		 *  Java they are no calls, so a debugger is not shown them. */
		boolean hidden() {
			return name.startsWith("com.jopdesign.sys.");
		}
	}

	static final class Field {
		String name, type;
		int flags, at, id;

		boolean isStatic() {
			return (flags & STATIC) != 0;
		}
	}

	record Variable(int from, int length, int slot, String type, String name) {
	}

	record Line(int from, int number) {
	}

	static final class Method {
		Type owner;
		String name, type;
		int flags, code, bytes, args, locals, id;
		final List<Line> lines = new ArrayList<>();
		final List<Variable> variables = new ArrayList<>();

		boolean isStatic() {
			return (flags & STATIC) != 0;
		}

		/** The source line of the bytecode at pc, or -1. */
		int line(int pc) {
			int best = -1, at = -1;
			for (Line l : lines) {
				if (l.from <= pc && l.from >= at) {
					at = l.from;
					best = l.number;
				}
			}
			return best;
		}

		/** Where its first bytecode is in memory, in bytes. */
		int address() {
			return code * 4;
		}
	}

	final Map<String, Type> byName = new LinkedHashMap<>();
	final Map<Integer, Type> byStruct = new HashMap<>();
	/** By their numbers, which the linker does not give: they are the debugger's. */
	final List<Field> fields = new ArrayList<>();
	final List<Method> methods = new ArrayList<>();
	private final TreeMap<Integer, Method> byAddress = new TreeMap<>();
	/** Where things are in an object's handle, and a class's header, in words. */
	private final Map<String, Integer> layout = new HashMap<>();

	Symbols(Path image) throws IOException, Board.Trouble {
		Path file = Path.of(image + ".debug");
		if (!Files.isRegularFile(file)) {
			throw new Board.Trouble("there is no " + file + ", which says where things are in the image. Debug the source file, "
				+ "or build the image with jop build --debug");
		}
		CRC32 crc = new CRC32();
		crc.update(Files.readAllBytes(image));
		List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		if (lines.isEmpty() || !lines.get(0).equals(String.format("jop-debug\t1\t%08x", crc.getValue()))) {
			throw new Board.Trouble(file + " is not of this image: build it again");
		}
		Type type = null;
		Method method = null;
		for (String line : lines.subList(1, lines.size())) {
			String[] w = line.split("\t", -1);
			switch (w[0]) {
			case "layout":
				layout.put(w[1], Integer.parseInt(w[2]));
				break;
			case "class":
				type = new Type();
				type.name = w[1];
				type.struct = Integer.parseInt(w[2]);
				type.up = w[3].equals("-") ? null : w[3];
				type.flags = Integer.parseInt(w[4]);
				type.source = w[5].equals("-") || w[5].startsWith("<") ? null : w[5];
				type.interfaces = w[6].equals("-") ? new String[0] : w[6].split(",");
				byName.put(type.name, type);
				byStruct.put(type.struct, type);
				break;
			case "field": {
				Field f = new Field();
				f.name = w[1];
				f.type = w[2];
				f.flags = Integer.parseInt(w[3]);
				f.at = Integer.parseInt(w[4]);
				fields.add(f);
				f.id = fields.size();
				type.fields.add(f);
				break;
			}
			case "method":
				method = new Method();
				method.owner = type;
				method.name = w[1];
				method.type = w[2];
				method.flags = Integer.parseInt(w[3]);
				method.code = Integer.parseInt(w[4]);
				method.bytes = Integer.parseInt(w[5]);
				method.args = Integer.parseInt(w[6]);
				method.locals = Integer.parseInt(w[7]);
				methods.add(method);
				method.id = methods.size();
				type.methods.add(method);
				if (method.bytes > 0) byAddress.put(method.address(), method);
				break;
			case "line":
				method.lines.add(new Line(Integer.parseInt(w[1]), Integer.parseInt(w[2])));
				break;
			case "var":
				method.variables.add(new Variable(Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3]), w[4], w[5]));
				break;
			default:
				throw new Board.Trouble(file + ": what is '" + line + "'?");
			}
		}
	}

	int layout(String what) {
		return layout.get(what);
	}

	/** The method the byte at this address belongs to, or null. */
	Method at(int address) {
		Map.Entry<Integer, Method> e = byAddress.floorEntry(address);
		return e != null && address < e.getKey() + e.getValue().bytes ? e.getValue() : null;
	}

	Method method(String type, String name) {
		Type t = byName.get(type);
		return t == null ? null : t.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElse(null);
	}

	Field field(String type, String name) {
		Type t = byName.get(type);
		return t == null ? null : t.fields.stream().filter(f -> f.name.equals(name)).findFirst().orElse(null);
	}

	/** Is this class, or one above it, or an interface of theirs, that one? */
	boolean isA(Type t, String name) {
		if (t == null) return false;
		if (t.name.equals(name)) return true;
		return isA(byName.get(t.up), name) || Arrays.stream(t.interfaces).anyMatch(i -> isA(byName.get(i), name));
	}
}
