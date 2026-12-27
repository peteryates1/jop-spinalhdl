/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2004,2005, Flavius Gruian
  Copyright (C) 2005-2008, Martin Schoeberl (martin@jopdesign.com)

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU General Public License as published by
  the Free Software Foundation, either version 3 of the License, or
  (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.jopdesign.build;

import org.apache.bcel.classfile.CodeException;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.Type;

import java.io.PrintWriter;
import java.io.Serializable;
import java.util.List;

/**
 * @author Flavius, Martin
 * <p>Part of JOPizer's class model, the only one the linker has. It was marked
 * deprecated in favour of {@code com.jopdesign.common}, but JOPizer was never
 * ported, so the mark came off in status item 213, where the tools build
 * started refusing deprecated calls. The mark said: code needs to be moved
 * to other class, data should be attached to methodinfo using CustomKeys.
 */
public class JopMethodInfo extends OldMethodInfo implements Serializable {

	private static final long serialVersionUID = 1L;

	static List clinitList;
	int codeAddress;
	// struct address is ONLY useful for <clinit> methods
	// and the boot/main methods!
	// Now it's necessary for debugging too.
	int structAddress;
	CodeException[] exctab;
	int mstack, margs, mreallocals;
	int len, exclen;

	/**
	 * Constructor is only used by the ClassInfo visitor
	 *
	 * @param jc
	 * @param mid
	 */
	protected JopMethodInfo(OldClassInfo jc, String mid) {
		super(jc, mid);
		codeAddress = 0;
		structAddress = 0;
	}

	/**
	 * Return the correct type of cli
	 */
	public JopClassInfo getCli() {
		return (JopClassInfo) super.getCli();
	}

	/**
	 * Extract linking information for this method
	 * @param addr the bytecode start address
	 */
	public void setInfo(int addr) {
		codeAddress = addr;

		Method m = getMethod();

		margs = 0;
		Type at[] = m.getArgumentTypes();
		for (int i = 0; i < at.length; ++i) {
			margs += at[i].getSize();
		}
		// FIXME! invokespecial adds an extra objref!!! inits, private, and
		// superclass calls
		// for now only handle inits
		if (!m.isStatic()) {
			margs++;
		}
		if (m.isAbstract()) {
			mstack = mreallocals = len = exclen = 0;
			exctab = null;
		} else {
			mstack = m.getCode().getMaxStack();
			// the 'real' locals - means without arguments
			mreallocals = m.getCode().getMaxLocals() - margs;
			// System.err.println(" ++++++++++++ "+methodId+" --> mlocals
			// ="+mlocals+" margs ="+margs);
			len = (m.getCode().getCode().length + 3) / 4;
			exctab = m.getCode().getExceptionTable();
			exclen = exctab != null ? exctab.length : 0;

			// TODO: couldn't len=JOP...MAX_SIZE/4 be ok?
			//
			// <clinit> IS NO LONGER WAIVED -- status item 137. It used to be
			// exempt here ("we interprete clinit on JOP - no size restriction")
			// and Startup fell back to a ~30-opcode interpreter that spun
			// forever on anything it did not implement. Worse, the two
			// thresholds disagreed: this waived at 512 words, Startup
			// interpreted above 256, so a <clinit> of 1024-2047 bytes was
			// interpreted while being perfectly invokable, and bricked the
			// board before main() with a message naming a bytecode rather than
			// a class.
			//
			// The interpreter is gone, so a <clinit> obeys the same limits as
			// any other method and an oversized one fails HERE, at link time,
			// naming the class. Measured when this changed: 46 <clinit> methods
			// across four applications, largest 55 words against this 512-word
			// limit, so nothing real was relying on the waiver. The fix for a
			// future one is to move part of the body into an ordinary method the
			// initialiser calls.
			// LIMITS COME FROM THE BUILD, NOT FROM A LITERAL -- status item 137.
			// JOPizer.METHOD_MAX_SIZE was hardcoded at 2048 and correct only for
			// a 2 KB cache; the default has been 8 KB (jpcWidth 13, limit 4092)
			// for some time, so the linker was refusing methods the hardware
			// could run.
			//
			// READ AT RUNTIME, NOT COMPILED IN -- status item 140. These were
			// Const.METHOD_MAX_*, and Const's `static final int`s are INLINED by
			// javac, which made jopizer.jar a per-configuration artefact and let
			// a jar built for one preset silently link another preset's image.
			final int methodMaxWords = LinkerConfig.methodMaxSize() / 4;
			if (len >= methodMaxWords
					|| mreallocals > LinkerConfig.methodMaxLocals()
					|| margs > LinkerConfig.methodMaxArgs()) {
				String what = getCli().clazz.getClassName() + "." + m.getName() + m.getSignature();
				if (len >= methodMaxWords) {
					System.err.println(what + " has " + 4 * len + " bytes of code; a method on this JOP can have "
							+ 4 * (methodMaxWords - 1) + " (its method cache). Split it.");
				}
				if (mreallocals > LinkerConfig.methodMaxLocals()) {
					System.err.println(what + " needs " + mreallocals + " words for local variables (a long or a double is two)"
							+ " besides its arguments; a method on JOP can have " + LinkerConfig.methodMaxLocals() + ". Split it.");
				}
				if (margs > LinkerConfig.methodMaxArgs()) {
					System.err.println(what + " has " + margs + " words of arguments; a method on JOP can have "
							+ LinkerConfig.methodMaxArgs() + ".");
				}
				if (m.getName().equals("<clinit>")) {
					System.err.println("  A <clinit> is invoked like any other method since"
							+ " item 137 removed the interpreter. Move part of the body into"
							+ " an ordinary method that the initialiser calls.");
				}
				throw new Error("a method is too large for JOP: see above");
			}
			// System.out.println((mstack+m.getCode().getMaxLocals())+" "+
			// m.getName()+" maxStack="+mstack+"
			// locals="+m.getCode().getMaxLocals());

		}
	}

	public int getLength() {

		return getMethod().isAbstract() ? 0 : len + 1 + 2 * exclen;
	}

	public void dumpMethodStruct(PrintWriter out, int addr) {

		// java_lang_String
		// 0x01 TODO access
		// 2 TODO ? stack
		// code start:1736
		// code length:4
		// cp:3647
		// locals: 1 args size: 1

		String abstr = "";
		if (getMethod().isAbstract()) {
			abstr = "abstract ";
		}

		out.println("\t//\t" + addr + ": " + abstr
				+ getCli().clazz.getClassName() + "." + methodId);
		out.println("\t\t//\tcode start: " + codeAddress);
		out.println("\t\t//\tcode length: " + len);
		out.println("\t\t//\tcp: " + getCli().cpoolAddress);
		out.println("\t\t//\tlocals: " + (mreallocals + margs) + " args size: "
				+ margs);

		// THE <clinit> LENGTH IS EMITTED LIKE ANY OTHER METHOD'S.
		//
		// This used to zero the length field for a <clinit> at or above
		// JOPizer.METHOD_MAX_SIZE/4 (512 words), as the signal that
		// Startup.clazzinit should INTERPRET it rather than invoke it. Item 137
		// removed the interpreter, so clazzinit always invokes -- and a zeroed
		// length means MethodCache computes nrOfBlks = 0, fetches no bytecode,
		// and the core runs whatever was left in the cache. A brick before
		// main(), with no diagnostic at all: strictly worse than the
		// "bytecode N not implemented" the interpreter used to print.
		//
		// It also disagreed with the size CHECK above, which since item 144
		// comes from the build (LinkerConfig.methodMaxSize(), 4092 bytes /1023
		// words on every preset in the tree) rather than this 2048-byte
		// literal. That left 512..1022 words as a band where a <clinit>
		// PASSED the check and shipped with no length. Removing the zeroing
		// closes the band: oversized is now a link error at 1023 words for
		// <clinit> exactly as for every other method, which is what item 137
		// claimed and did not deliver.
		int word1 = codeAddress << 10 | len;
		int word2 = getCli().cpoolAddress << 10 | mreallocals << 5 | margs;

		if (getMethod().isAbstract()) {
			word1 = word2 = 0;
		}

		out.println("\t\t" + word1 + ",");
		out.println("\t\t" + word2 + ",");

	}

	public void dumpByteCode(PrintWriter out, PrintWriter outLinkInfo) {
		// link info: dump bytecode address
		outLinkInfo.println("bytecode "+getFQMethodName()+" "+codeAddress);

		out.println("//\t" + codeAddress + ": " + methodId);
		if (getCode() == null) {
			out.println("//\tabstract");
			return;
		}
		byte bc[] = getCode().getCode();
		String post = "// ";
		int i, word, j;
		for (j = 0, i = 3, word = 0; j < bc.length; j++) {
			word = word << 8 | (bc[j] & 0xFF);
			post += (bc[j] & 0xFF) + " ";
			if (i == 0) {
				out.println("\t" + word + ",\t" + post);
				post = "// ";
				i = 3;
				word = 0;
			} else
				i--;
		}
		if (i != 3) {
			word = word << (i + 1) * 8;
			out.println("\t" + word + ",\t" + post);
		}

		word = getMethod().isSynchronized() ? 1 : 0;
		word |= getMethod().isStatic() ? 2 : 0;
		word <<= 16;
		word |= exclen & 0xFFFF;

		out.println("\t" + word
					+ ",\t//\tstatic?, sync?, exception table length");

		for (i = 0; i < exclen; i++) {
			Integer idx = Integer.valueOf(exctab[i].getCatchType());
			int pos = getCli().cpoolUsed.indexOf(idx) + 1;

			word = exctab[i].getStartPC();
			post = "// start: " + exctab[i].getStartPC();
			word = word << 16 | exctab[i].getEndPC();
			post += "\tend: " + exctab[i].getEndPC();
			out.println("\t" + word + ",\t" + post);

			word = exctab[i].getHandlerPC();
			post = "// target: " + exctab[i].getHandlerPC();
			word = word << 16 | pos;
			post += "\ttype: " + pos;
			out.println("\t" + word + ",\t" + post);
		}
	}

	/** Words of arguments, `this` among them. */
	int getArgumentWords() {
		return margs;
	}

	/** Words of the local variables that are not arguments. */
	int getLocalWords() {
		return mreallocals;
	}

	public int getCodeAddress() {
		return codeAddress;
	}

	public int getStructAddress() {
		return structAddress;
	}
}
