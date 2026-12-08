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

/*
 * Created on 05.06.2005
 *
 * TODO To change the template for this generated file go to
 * Window - Preferences - Java - Code Style - Code Templates
 */
package com.jopdesign.build;

import com.jopdesign.sys.Const;

import java.io.*;
import java.util.*;


/**
 * @author Falvius, Martin
 */
public class JopWriter {

	private JOPizer jz;
	private PrintWriter out;
	private PrintWriter outLinkInfo;


	public JopWriter(JOPizer jz) {
		this.jz = jz;
		out = jz.out;
		outLinkInfo = jz.outLinkInfo;
	}

	public void write() {

		// The image header, by name (Const.IMAGE_*, status item 138).
		int[] head = new int[2];
		String[] headWhat = new String[2];
		head[Const.IMAGE_LEN] = jz.length;
		headWhat[Const.IMAGE_LEN] = "length of the application in words (including this word)";
		head[Const.IMAGE_SPECIAL] = jz.pointerAddr;
		headWhat[Const.IMAGE_SPECIAL] = "pointer to special pointers = address of 'special' pointer";
		for (int i=0; i<2; ++i) {
			out.print("\t"+head[i]+",");
			out.println("//\t"+headWhat[i]);
		}

		System.out.println((((jz.pointerAddr-JopClassInfo.cntValueStatic
				-JopClassInfo.cntRefStatic)*4-8+512)/1024)+"KB instruction");

		dumpStaticFields();

		int nrOfMethods = dumpByteCode();

		System.out.println(nrOfMethods+" number of methods");

		out.println("//");
		out.println("//\tspecial pointer at "+jz.pointerAddr+":");
		out.println("//");
		// The block is filled BY NAME and printed in slot order, so each pointer
		// lands where Const (jop.memory.ClassLayout, status item 138) says --
		// Startup, JVMHelp, GC, JopSim and the boot microcode read it there.
		int[] slot = new int[JOPizer.PTRS];
		String[] what = new String[JOPizer.PTRS];
		putSpecial(slot, what, Const.SPECIAL_BOOT, JopClassInfo.bootAddress,
				"pointer to boot method struct: "+JOPizer.startupClass+":"+JOPizer.bootMethod);
		putSpecial(slot, what, Const.SPECIAL_JVM, JopClassInfo.jvmAddress,
				"pointer to first non Object method struct of class JVM");
		putSpecial(slot, what, Const.SPECIAL_JVMHELP, JopClassInfo.jvmHelpAddress,
				"pointer to first non Object method struct of of class JVMHelp");
		putSpecial(slot, what, Const.SPECIAL_MAIN, JopClassInfo.mainAddress,
				"pointer to main method struct");
		putSpecial(slot, what, Const.SPECIAL_STATIC_REFS, JopClassInfo.addrRefStatic,
				"pointer to static reference fields");
		putSpecial(slot, what, Const.SPECIAL_STATIC_REF_CNT, JopClassInfo.cntRefStatic,
				"number of static reference fields");
		// Arrays implement Cloneable and Serializable but have no class struct
		// to hold an interface table, so the runtime needs these addresses to
		// answer `(Cloneable) someArray`. 0 when the interface is not linked in,
		// which is correct: no cast to it can appear either.
		putSpecial(slot, what, Const.SPECIAL_CLONEABLE, JopClassInfo.cloneableAddress,
				"java.lang.Cloneable class info (0 if absent)");
		putSpecial(slot, what, Const.SPECIAL_SERIALIZABLE, JopClassInfo.serializableAddress,
				"java.io.Serializable class info (0 if absent)");
		// Every slot filled, so the block is exactly JOPizer.PTRS words -- what
		// positions the string table and every address after it. A gap would
		// corrupt the whole image and surface only as a download checksum failure.
		for (int i=0; i<JOPizer.PTRS; ++i) {
			if (what[i] == null) {
				throw new Error("special pointer block: slot " + i + " of " + JOPizer.PTRS
						+ " is filled by nothing -- every address after the block would be wrong");
			}
			out.println("\t\t"+slot[i]+",\t// "+what[i]);
		}

		if (JopClassInfo.mainAddress==0 || JopClassInfo.mainAddress==-1) {
			System.out.println("Error: no main() method found");
			System.exit(-1);
		}

		dumpClinit();
		out.println("//TODO: GC info");

		dumpStrings();

		dumpClassInfo();

		out.close();

	}

	/** One special-pointer slot, placed by name; two pointers in one slot is an error. */
	private static void putSpecial(int[] slot, String[] what, int idx, int value, String note) {
		if (what[idx] != null) {
			throw new Error("special pointer block: slot " + idx + " is both '" + what[idx]
					+ "' and '" + note + "' -- two SPECIAL_* fields share it");
		}
		slot[idx] = value;
		what[idx] = note;
	}

	private int dumpByteCode() {

		int cnt = 0;
		Iterator<? extends OldClassInfo> it = jz.cliMap.values().iterator();
		while (it.hasNext()) {
			OldClassInfo cli = (OldClassInfo) it.next();

			out.println("//\t"+cli.clazz.getClassName());
			List methods = cli.getMethods();

			for(int i=0; i < methods.size(); i++) {
				if(JOPizer.dumpMgci){
				  // GCRT: dump the words before the method bytecode
				  GCRTMethodInfo.dumpMethodGcis(((OldMethodInfo) methods.get(i)), out);
				}
				((JopMethodInfo) methods.get(i)).dumpByteCode(out, outLinkInfo);
				++cnt;
			}
		}
		return cnt;
	}

	private void dumpStaticFields() {

		// dump the static value fields
		Iterator<? extends OldClassInfo> it = jz.cliMap.values().iterator();
		while (it.hasNext()) {
			JopClassInfo cli = (JopClassInfo) it.next();
			cli.dumpStaticFields(out, outLinkInfo, false);
		}
		// dump the static ref fields
		it = jz.cliMap.values().iterator();
		while (it.hasNext()) {
			JopClassInfo cli = (JopClassInfo) it.next();
			cli.dumpStaticFields(out, outLinkInfo, true);
		}
	}

	private void dumpClassInfo() {

		Iterator<? extends OldClassInfo> it = jz.cliMap.values().iterator();
		while (it.hasNext()) {
			JopClassInfo cli = (JopClassInfo) it.next();
			cli.dump(out, outLinkInfo);
		}

	}

	private void dumpClinit() {

		out.println("//");
		out.println("//\t<clinit> pointer to method struct");
		out.println("//");
		out.println("\t\t"+JopMethodInfo.clinitList.size()+",\t//\tnumber of methods");
		Iterator it = JopMethodInfo.clinitList.iterator();
		while (it.hasNext()) {
			JopMethodInfo mi = (JopMethodInfo) ((OldClassInfo) it.next()).getMethodInfo(OldAppInfo.clinitSig);
			out.println("\t\t"+mi.structAddress+",\t//\t"+mi.getCli().clazz.getClassName());
		}
	}

	private void dumpStrings() {
		// find the string class
		JopClassInfo strcli = StringInfo.cli;
		out.println("//");
		out.println("//\tString table: "+StringInfo.usedStrings.size()+" strings");
		out.println("//");
		out.println("//\tfirst a String object (with pointer to mtab and pointer to char arr.)");
		out.println("//\tfollowed by a character array (len + data)");
		out.println("//");
		out.println("//\t"+strcli.methodsAddress+"\tpointer to method table of class String");
		out.println("//");
		Iterator i = StringInfo.list.iterator();
		while(i.hasNext()) {
			StringInfo si = (StringInfo)i.next();
			si.dump(out, strcli);
		}
	}
}
