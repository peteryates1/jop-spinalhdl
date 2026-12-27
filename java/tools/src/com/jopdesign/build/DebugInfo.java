// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.build;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.zip.CRC32;

import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.Field;
import org.apache.bcel.classfile.LineNumber;
import org.apache.bcel.classfile.LineNumberTable;
import org.apache.bcel.classfile.LocalVariable;
import org.apache.bcel.classfile.LocalVariableTable;
import org.apache.bcel.classfile.Method;

import com.jopdesign.sys.Const;

/**
 * What a debugger has to know of an image (status item 224, step 5.5): each class's
 * fields, methods, source lines and local variables, and where the linker put them.
 * Written beside the image, as image.jop.debug, for an image holds no names at all.
 *
 * Lines of words between tabs, UTF-8. The first is <code>jop-debug 1</code> and the
 * CRC-32 of the image, so that the one is not used with another. Then:
 * <pre>
 * layout  what  where: an object's handle's pointer, table (or an array's length), type
 *         and element, and the length of a class's header, after which its table begins
 * class   name  address of its structure  superclass or -  flags  source file or -  interfaces, by comma, or -
 * field   name  type  flags  offset in the object, or a static one's address
 * method  name  type  flags  address of its code  bytes of code  words of arguments  words of other locals
 * line    first bytecode  source line
 * var     first bytecode  bytecodes  slot  type  name
 * </pre>
 * Lines and variables belong to the method before them. Addresses are in words. A method
 * is known by its code and not by its structure, for every class that inherits it has a
 * structure for it. A class compiled without -g has no variables here, and in a program
 * linked with inlining a method has lines of the ones copied into it.
 */
final class DebugInfo {

	private DebugInfo() {
	}

	static void write(JOPizer jz, String image) throws IOException {
		CRC32 crc = new CRC32();
		crc.update(Files.readAllBytes(Paths.get(image)));
		Path file = Paths.get(image + ".debug");
		try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
			line(out, "jop-debug", 1, String.format("%08x", crc.getValue()));
			line(out, "layout", "pointer", Const.HANDLE_PTR);
			line(out, "layout", "table", Const.HANDLE_MTAB_ALEN);
			line(out, "layout", "type", Const.HANDLE_TYPE);
			line(out, "layout", "element", Const.HANDLE_ELEM);
			line(out, "layout", "header", Const.CLASS_HEADR);
			for (OldClassInfo c : jz.cliMap.values()) write(out, (JopClassInfo) c);
			if (out.checkError()) throw new IOException("cannot write " + file);
		}
	}

	private static void line(PrintWriter out, Object... words) {
		StringBuilder b = new StringBuilder();
		for (Object w : words) b.append(b.length() == 0 ? "" : "\t").append(w);
		out.print(b.append('\n'));
	}

	private static String orNone(String s) {
		return s == null || s.isEmpty() ? "-" : s;
	}

	private static void write(PrintWriter out, JopClassInfo c) {
		line(out, "class", c.clazz.getClassName(), c.classRefAddress, c.superClass == null ? "-" : c.superClass.clazz.getClassName(),
			c.clazz.getModifiers(), orNone(c.clazz.getSourceFileName()), orNone(String.join(",", c.clazz.getInterfaceNames())));
		for (Field f : c.clazz.getFields()) {
			// From the end: an inherited one of the same name and type comes before its own.
			for (int i = c.clft.len - 1; i >= 0; --i) {
				if (c.clft.isStatic[i] == f.isStatic() && c.clft.key[i].equals(f.getName() + f.getSignature())) {
					line(out, "field", f.getName(), f.getSignature(), f.getModifiers(), c.clft.idx[i]);
					break;
				}
			}
		}
		List<OldMethodInfo> methods = c.getMethods();
		for (OldMethodInfo m : methods) write(out, (JopMethodInfo) m);
	}

	private static void write(PrintWriter out, JopMethodInfo info) {
		Method m = info.getMethod();
		Code code = m.getCode();
		line(out, "method", m.getName(), m.getSignature(), m.getModifiers(), info.getCodeAddress(),
			code == null ? 0 : code.getCode().length, info.getArgumentWords(), info.getLocalWords());
		if (code == null) return;
		LineNumberTable lines = code.getLineNumberTable();
		if (lines != null) {
			for (LineNumber n : lines.getLineNumberTable()) line(out, "line", n.getStartPC(), n.getLineNumber());
		}
		LocalVariableTable variables = code.getLocalVariableTable();
		if (variables != null) {
			for (LocalVariable v : variables.getLocalVariableTable()) {
				line(out, "var", v.getStartPC(), v.getLength(), v.getIndex(), v.getSignature(), v.getName());
			}
		}
	}
}
