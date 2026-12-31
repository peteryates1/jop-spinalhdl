/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2001-2008, Martin Schoeberl (martin@jopdesign.com)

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

package com.jopdesign.tools;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.io.Serializable;
import java.io.StreamTokenizer;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;


/**
	Assemler for JOP3

	Author: Martin Schoeberl


revision:

	2001-09-22	creation
	2001-10-24	working version
	2001-12-08	intruction set change (16->8 bit)
	2005-01-17	interrupt mux in jtbl.vhd
	2005-02-06	JOP version in stack RAM at address 64
	2005-02-20	Generate memory data for the simulation
	2006-12-29	Remove bcfetbl.vhd generation (it's part of rom.vhd/mif)
				Changed rom legth to 2K
	2009-09-05	Branch and jump offsets are part of the instruction (no offtbl.vhd)

*/

import com.jopdesign.tools.Instruction.JmpType;

public class Jopa {

	private String fname;
	static final int ADDRBITS = 12;
	/** length of microcode instruction including nxt and opd */	
	static final int DATABITS = Instruction.INSTLEN+2;
	static final int CONST_ADDR = 32;
	/**
	 * The scratch area: variables at 0..CONST_ADDR-1, constants at
	 * CONST_ADDR..SCRATCH_LEN-1. The Java stack starts at SCRATCH_LEN
	 * (Const.STACK_OFF, StackStage's scratchSize), and ld/st/ldi carry a 5-bit
	 * operand, so each area holds 32 (status item 52;
	 * JavaToolConstantsTest holds these to the hardware's values).
	 */
	static final int SCRATCH_LEN = 64;
	static final int MAX_VARS = CONST_ADDR;
	static final int MAX_CONSTS = SCRATCH_LEN - CONST_ADDR;
	static final int VER_ADDR = 96-2;
	static final int RAM_LEN = 256;
	static final int ROM_LEN = 1<<ADDRBITS;
	private String srcDir;
	private String dstDir;
	private String objectName = "JumpTableData";
	private boolean error;

	public Jopa(String fn) {
		this(fn,System.getProperty("user.dir"),System.getProperty("user.dir"));
	}

	public Jopa(String[] clist) {
		srcDir = System.getProperty("user.dir");
		dstDir = System.getProperty("user.dir");
		processOptions(clist);
		if (!srcDir.endsWith(File.separator))
			srcDir += File.separator;
		if (!dstDir.endsWith(File.separator))
			dstDir += File.separator;
	}
	/** 
	 * Creates a new Jopa (JopAssembler) instance
	 * @param fn name of the assembler file
	 * @param src source directory for assembler files
	 * @param dst destination directory for ROM vhdl
	 */
	public Jopa(String fn, String src, String dst) {
		this.fname = fn;
		this.srcDir = src;
		this.dstDir = dst;
		if (!srcDir.endsWith(File.separator))
			srcDir += File.separator;
		if (!dstDir.endsWith(File.separator))
			dstDir += File.separator;
	}
	void error(StreamTokenizer in, String s) {
		System.out.println((in.lineno()-1)+" error: "+s);
		error = true;
	}

	private StreamTokenizer getSt() {

		try {
			return tokens(new FileReader(srcDir + fname));
		} catch (IOException e) {
			System.out.println(e.getMessage());
			System.exit(-1);
			return null;
		}
	}

	private static StreamTokenizer tokens(Reader r) {
		StreamTokenizer in = new StreamTokenizer(r);
		in.wordChars( '_', '_' );
		in.wordChars( ':', ':' );
		in.eolIsSignificant(true);
		in.slashStarComments(true);
		in.slashSlashComments(true);
		in.lowerCaseMode(true);
		return in;
	}

	public static class Line implements Serializable {
		private static final long serialVersionUID = 1L;

		int jinstr;
		String label;
		Instruction instr;
		int special;
		int intVal;
		String symVal;
		boolean nxt;
		boolean opd;
		/** a number was given (an operand, or the value of '=') */
		boolean hasNum;
		/** a second instruction or a second symbol on the line -- an error (item 191) */
		String extraInstr;
		String extraSym;

		public boolean hasNxtFlag() {
			return nxt;
		}
		public boolean hasOpdFlag() {
			return opd;
		}
		public Instruction getInstruction() {
			return instr;
		}
		public String getSymVal() {
			return symVal;
		}
		public Integer getIntVal() {
			return intVal;
		}
		public Integer getSpecial() {
			return special;
		}

		@Override
		public String toString() {
			StringBuffer sb = new StringBuffer();
			sb.append(instr.name);
			if(instr.opdSize!=0) {
				sb.append(' '); 
				if(symVal != null) { sb.append(symVal); }
				else               { sb.append(special); sb.append(" / "); sb.append(intVal); }
			}
			if(hasOpdFlag()) sb.append(" [opd]");
			if(hasNxtFlag()) sb.append(" [nxt]");
			return sb.toString();
		}
	}

	private Line getLine(StreamTokenizer in) {

		Line l = new Line();
		l.jinstr = -1;

		try {
			for (int cnt=0; in.nextToken()!=StreamTokenizer.TT_EOL; ++cnt) {

				if (in.ttype == StreamTokenizer.TT_WORD) {

					int pos = in.sval.indexOf(":");
					if (pos!=-1) {
						String s = in.sval.substring(0, pos);
						l.jinstr = JopInstr.get(s);
						if (l.jinstr==-1) {
							l.label = s;
						}
					} else {
						if (in.sval.equals("nxt")) {
							l.nxt = true;
						} else if (in.sval.equals("opd")) {
							l.opd = true;
						} else {
							Instruction i = Instruction.get(in.sval);
							if (i==null) {
								if (l.symVal!=null && l.extraSym==null) l.extraSym = in.sval;
								else l.symVal = in.sval;
							} else if (l.instr==null) {
								l.instr = i;
							} else if (l.extraInstr==null) {
								l.extraInstr = i.name;
							}
						}
					}

				} else if (in.ttype == StreamTokenizer.TT_NUMBER) {

					l.intVal = (int) in.nval;
					l.hasNum = true;

				} else if (in.ttype == '=') {
					l.special = in.ttype;
				} else if (in.ttype == '?') {
					l.special = in.ttype;
				} else {
					error(in, "'"+(char) in.ttype+"' syntax");
				}
			} // EOL
		} catch (IOException e) {
			System.out.println(e.getMessage());
			System.exit(-1);
		}

		return l;
	}


	static String bin(int val, int bits) {

		String s = "";
		for (int i=0; i<bits; ++i) {
			s += (val & (1<<(bits-i-1))) != 0 ? "1" : "0";
		}
		return s;
	}

	private Map<String, Integer> symMap  = new HashMap<String, Integer>();
	private int memcnt = 0;
	private List<String> varList = new LinkedList<String>();
	private int version = -1;
	private Map<Integer, Integer> jinstrMap = new HashMap<Integer, Integer>();
	private Map<Integer, Integer> altJinstrMap = new HashMap<Integer, Integer>();
	private Map<Integer, Integer> dspAltJinstrMap = new HashMap<Integer, Integer>();
	private List<Line> instructions = new LinkedList<Line>();

	/**
	 * Parse the assembler file and build symbol table (first pass).
	 * During this pass, the assembler code, the symboltable and vartable are build.
	 * @return the  map from program locations (pc) to microcode lines
	 */
	public void pass1() {
		StreamTokenizer in = getSt();
		int pc = 0;

		try {
			while (in.nextToken() != StreamTokenizer.TT_EOF) {
				in.pushBack();
				Line l = getLine(in);
				checkLine(in, l);
				//System.out.println("L"+in.lineno()+" "+l.jinstr+" "+l.label+" "+l.instr+" '"+(char) l.special+"' "+l.intVal+" "+l.symVal);

				if (l.jinstr==-1) {
					if (l.label!=null) {
						if (symMap.containsKey(l.label)) {
							error(in, "symbol "+l.label+" already defined");
						} else {
							symMap.put(l.label, Integer.valueOf(pc));
						}
						// Detect alternate handlers: <bytecode>_sw labels
						if (l.label.endsWith("_sw")) {
							String base = l.label.substring(0, l.label.length() - 3);
							int bc = JopInstr.get(base);
							if (bc != -1) {
								altJinstrMap.put(bc, pc);
							}
						}
						// Detect DSP alternate handlers: <bytecode>_dsp labels
						if (l.label.endsWith("_dsp")) {
							String base = l.label.substring(0, l.label.length() - 4);
							int bc = JopInstr.get(base);
							if (bc != -1) {
								dspAltJinstrMap.put(bc, pc);
							}
						}
					}

					if (l.special=='=') {
						if (l.symVal==null) {
							error(in, "missing symbol for '='");
						} else {
							if (symMap.containsKey(l.symVal)) {
								error(in, "symbol "+l.symVal+" allready defined");
							} else {
								symMap.put(l.symVal, Integer.valueOf(l.intVal));
							}
						}
					} else if (l.special=='?') {
						if (symMap.containsKey(l.symVal)) {
							error(in, "symbol "+l.symVal+" allready defined");
						} else {
							if (memcnt >= MAX_VARS) {
								error(in, "too many variables: "+(memcnt+1)
									+" (the scratch area holds "+MAX_VARS+", at 0.."+(MAX_VARS-1)+")");
							}
							symMap.put(l.symVal, Integer.valueOf(memcnt++));
							varList.add(l.symVal);
						}
					}

				} else {
					if (jinstrMap.containsKey(l.jinstr)) {
						error(in, "handler "+JopInstr.name(l.jinstr)+": defined twice"
							+" (the first is at "+jinstrMap.get(l.jinstr)+")");
					}
					jinstrMap.put(l.jinstr,pc);
				}
				if (l.instr!=null) {
					++pc;
					instructions.add(l);
				}
			}
		} catch (IOException e) {
			System.out.println(e.getMessage());
			System.exit(-1);
		}
		// A special handler the source lacks used to become address 0, which
		// restarts the core; a missing sys_noim sent every unmapped bytecode there.
		for (String s : SPECIAL_HANDLERS) {
			if (!jinstrMap.containsKey(JopInstr.get(s))) {
				error(in, "special handler "+s+": is missing");
			}
		}
		//System.out.println(symMap);
	}

	/** The handlers the jump table needs an address for (JumpTableSource's sys*Addr). */
	static final String[] SPECIAL_HANDLERS = { "sys_noim", "sys_int", "sys_exc", "sys_gcstop" };

	/**
	 * Refuse a line Jopa cannot assemble as written (item 191). Each of these
	 * used to drop the word, or the whole line, without a message.
	 */
	private void checkLine(StreamTokenizer in, Line l) {
		if (l.extraInstr!=null) {
			error(in, "two instructions on one line: "+l.instr.name+", "+l.extraInstr);
		}
		if (l.instr==null) {
			if (l.special=='=' || l.special=='?') {
				return;
			}
			if (l.symVal!=null) {
				error(in, "'"+l.symVal+"' is not an instruction");
			} else if (l.hasNum || l.nxt || l.opd) {
				error(in, "no instruction on the line");
			}
			return;
		}
		if (l.special!=0) {
			error(in, "'"+(char) l.special+"' on an instruction line");
		}
		if (l.extraSym!=null) {
			error(in, "'"+l.extraSym+"': '"+l.instr.name+"' takes one operand");
		}
		boolean given = l.symVal!=null || l.hasNum;
		if (l.instr.opdSize==0 && given) {
			error(in, "'"+l.instr.name+"' takes no operand");
		} else if (l.instr.opdSize!=0 && !given) {
			error(in, "'"+l.instr.name+"' needs an operand");
		}
	}
	/**
	 * Get the symbol table:
	 * Maps labels to program counter, constants to values and variables to memory
	 * positions
	 * @return 
	 */
	public Map<String, Integer> getSymMap() {
		return this.symMap;
	}
	/**
	 * Get list of variables
	 * @return 
	 */
	public List<String> getVarList() {
		return this.varList;
	}
	/** 
	 * get table of java instructions 
	 */
	public Map<Integer, Integer> getJavaInstructions() {
		return this.jinstrMap;
	}
	/**
	 * Get instruction list
	 * @return 
	 */
	public List<Line> getInstructions() {
		return this.instructions;
	}
	
	/**
	 * @param i
	 * @param len
	 * @return
	 */
	static String hex(int i, int len) {

		String s = Integer.toHexString(i);
		int cnt = len-s.length();
		for (int k=0; k<cnt; ++k) s = "0"+s;
		return s;
	}


	private Map<Integer, Integer> constMap = new HashMap<Integer, Integer>();
	private List<Integer> constList = new LinkedList<Integer>();

	private int[] romData = new int[ROM_LEN];
	private int romLen = 0;

	private int[] ramData = new int[RAM_LEN];

/**
*	second pass.
*	generate code and write rom.mif and ram.mif.
*/
	public void pass2() {

		StreamTokenizer in = getSt();
		int pc = 0;
		int ji_cnt = 0;


		try {
			StringWriter rom = new StringWriter();

			BufferedReader inraw = new BufferedReader(new FileReader(srcDir + fname));

			String line;
//
//	print rom.mif head
//
			line = "--\n";
			line += "--\trom.mif\n";
			line += "--\n";
			line += "depth = "+ROM_LEN+";\n";
			line += "width = "+DATABITS+";\n";
			line += "\n";
			line += "content\n";
			line += "\n";
			line += "begin\n";
			line += "\n";
			line += "\t[0..1ff] : 080;	-- nop TODO: new instruction\n\n";

			rom.write( line );

			int noim_address = 0;
			int int_address = 0;
			int exc_address = 0;
			int gcstop_address = 0;

			while (in.nextToken() != StreamTokenizer.TT_EOF) {
				in.pushBack();

				Line l = getLine(in);

				if (l.jinstr!=-1) {
					++ji_cnt;
					if (JopInstr.name(l.jinstr).equals("sys_int")) {
						int_address = pc;
					} else if (JopInstr.name(l.jinstr).equals("sys_exc")) {
							exc_address = pc;
					} else if (JopInstr.name(l.jinstr).equals("sys_noim")) {
						noim_address = pc;
					} else if (JopInstr.name(l.jinstr).equals("sys_gcstop")) {
						gcstop_address = pc;
					}
				}

				line = "\t";
				if (l.instr==null) {
					line += "            ";
				} else {

//
//	do the assembling
//
					int opcode = l.instr.opcode;

					if (l.instr.opdSize!=0) {
						int opVal = 0;
						if (l.symVal!=null) {
							Integer i = symMap.get(l.symVal);
							if (i==null) {
								error(in, "Symbol "+l.symVal+" not defined");
							} else {
								opVal = i.intValue();
							}
						} else {
							opVal = l.intVal;
						}

						if (l.instr.name.equals("ldi")) {
							Integer i = Integer.valueOf(opVal);
							Integer addr;
							if (constMap.containsKey(i)) {
								addr = constMap.get(i);
							} else {
								if (constMap.size() >= MAX_CONSTS) {
									error(in, "too many constants: "+(constMap.size()+1)
										+" (the scratch area holds "+MAX_CONSTS+", at "+CONST_ADDR+".."+(SCRATCH_LEN-1)+")");
								}
								addr = Integer.valueOf(constMap.size());
								constMap.put(i, addr);
								constList.add(i);
							}
							opVal = addr.intValue();
						}

						
						int mask = (1<<l.instr.opdSize)-1;

						// for branches and jumps opVal points to the target address
						if (l.instr.jType==JmpType.JMP || l.instr.jType==JmpType.BR) {
							// relative address
							opVal = opVal-pc-1;
							// check maximum relative offset
							if (opVal>(mask>>1) || opVal<(-((mask>>1)+1))) {
								error(in, "jmp/br address too far: "+opVal);								
							}
							opVal &= mask;
						}

						// general check
						if (opVal>mask || opVal<0) {
							error(in, "operand wrong: "+opVal);
						}
						opcode |= opVal & mask;		// use operand
					}

					if (l.nxt) opcode |= 0x2<<Instruction.INSTLEN;
					if (l.opd) opcode |= 0x1<< Instruction.INSTLEN;
					romData[romLen] = opcode;
					++romLen;
					line += hex(pc, 4)+" : "+hex(opcode, 3)+";\t";

					++pc;
				}


				line += "\t--\t"+inraw.readLine()+"\n";
				rom.write( line );
// System.out.print(line);



			}

			rom.write( "\nend;\n" );
			rom.close();
			outputs.put("rom.mif", rom.toString());

//
//	Write Scala jump table using data collected in pass1()
//
			writeScalaJumpTable(jinstrMap, altJinstrMap, dspAltJinstrMap, noim_address, int_address, exc_address,
					gcstop_address);

			ByteArrayOutputStream romBuf = new ByteArrayOutputStream();
			PrintStream rom_mem = new PrintStream(romBuf);
			for (int i=0; i<ROM_LEN; ++i) {
				rom_mem.println(romData[i]+" ");
			}
			rom_mem.close();
			outputs.put("mem_rom.dat", romBuf.toString());



//
//	Print symbol table as ram.mif and data for the simulation.
//
			StringWriter ram = new StringWriter();
			for (int i=0; i<RAM_LEN; ++i) {
				ramData[i] = 0x12345678;
			}

			line = "--\n";
			line += "--\tram.mif\n";
			line += "--\n";
			line += "depth = "+RAM_LEN+";\n";
			line += "width = 32;\n";
			line += "\n";
			line += "content\n";
			line += "\n";
			line += "begin\n";
//			line += "\t[0..ff] : 00000000;\n";
			line += "\t[0..ff] : 12345678;\n";
			line += "\n";
			ram.write( line );

			line = "--\n";
			line += "-- "+memcnt+" vars\n";
			line += "--\n\n";
			ram.write( line );

			//
			// Variables
			//
			for (int i=0; i<varList.size(); ++i) {
				String s = varList.get(i);
				ramData[i] = 0;
				line = "\t";
				line += hex(i, 4) + " : " ;
				line += hex(0, 8) + ";\t--\t";
				line += s + "\n";
				ram.write( line );
			}

			line = "--\n";
			line += "-- "+constMap.size()+" consts\n";
			line += "--\n\n";
			ram.write( line );
			
			if (constMap.size()>MAX_CONSTS) {
				error(in, "too many constants: "+constMap.size());
				return;
			}

			//
			//	Constants
			//
			for (int i=0; i<constList.size(); ++i) {
				Integer val = constList.get(i);
				ramData[CONST_ADDR+i] = val.intValue();
				line = "\t";
				line += hex(CONST_ADDR+i, 4) + " : " ;
				line += hex(val.intValue(), 8) + ";\t--\t";
				line += val + "\n";
				ram.write( line );
			}

			// check if version is set
			Integer ver = symMap.get("version");
			if (ver==null) {
				error(in, "version not set, setting to -1");
			} else {
				version = ver.intValue();
			}
			ramData[VER_ADDR] = version;
			ramData[VER_ADDR+1] = 0;
			ram.write("\n\n--\tVersion now in the constant area\n");
			line = "\t";
			line += hex(VER_ADDR, 4) + " : " ;
			line += hex(version, 8) + ";\t--\t";
			line += version + "\n";
			ram.write(line);
			line = "\t";
			line = "\t"+hex(VER_ADDR+1, 4) + " : " ;
			line += hex(0, 8) + ";\t--\tfor future use - FPGA type?\n";
			ram.write(line);

			ram.write( "\nend;\n" );
			ram.close();
			outputs.put("ram.mif", ram.toString());

			ByteArrayOutputStream ramBuf = new ByteArrayOutputStream();
			PrintStream ram_mem = new PrintStream(ramBuf);
			for (int i=0; i<RAM_LEN; ++i) {
				ram_mem.println(ramData[i]+" ");
			}
			ram_mem.close();
			outputs.put("mem_ram.dat", ramBuf.toString());
			if (marked != null) outputs.put(fname.replaceFirst("\\.asm$", "") + ".map", map());

			System.out.println(ji_cnt+" Instructions implemented");

		} catch (IOException e) {
			System.out.println(e.getMessage());
			System.exit(-1);
		}
	}

	/**
	 * Write Scala jump table for SpinalHDL.
	 * Maps Java bytecodes (0-255) to microcode ROM addresses.
	 * Object name controlled by -n flag (default: JumpTableData).
	 */
	private void writeScalaJumpTable(Map<Integer, Integer> bcToAddr,
									  Map<Integer, Integer> altBcToAddr,
									  Map<Integer, Integer> dspAltBcToAddr,
									  int noim_addr,
									  int int_addr,
									  int exc_addr,
									  int gcstop_addr) throws IOException {

		StringWriter scala = new StringWriter();

		StringBuilder sb = new StringBuilder();

		// File header
		sb.append("/*\n");
		sb.append(" * " + objectName + ".scala\n");
		sb.append(" *\n");
		sb.append(" * Jump table for Java bytecode to JVM microcode address translation\n");
		sb.append(" *\n");
		sb.append(" * DO NOT EDIT THIS FILE!\n");
		sb.append(" * Generated by Jopa.java from microcode source (jvm.asm)\n");
		sb.append(" */\n");
		sb.append("\n");
		sb.append("package jop\n");
		sb.append("\n");
		sb.append("object " + objectName + " extends JumpTableSource {\n");
		sb.append("  /**\n");
		sb.append("   * Jump table entries (256 entries, indexed by Java bytecode)\n");
		sb.append("   * \n");
		sb.append("   * Each entry maps a Java bytecode (0x00-0xFF) to a microcode ROM address\n");
		sb.append("   * Default address for unmapped bytecodes: 0x" +
				  String.format("%03X", noim_addr) + " (sys_noim)\n");
		sb.append("   */\n");
		sb.append("  def entries: Seq[BigInt] = Seq(\n");

		// Generate 256 entries (one per bytecode)
		for (int bc = 0; bc < 256; bc++) {
			Integer addr = bcToAddr.get(bc);
			String mnemonic;

			if (addr == null) {
				// Unmapped bytecode - use noim address
				addr = noim_addr;
				String bcName = JopInstr.name(bc);
				if (bcName != null && !bcName.isEmpty()) {
					mnemonic = bcName + ", unmapped -> sys_noim";
				} else {
					mnemonic = "unmapped -> sys_noim";
				}
			} else {
				// Get mnemonic name
				mnemonic = JopInstr.name(bc);
				if (mnemonic == null) {
					mnemonic = "???";
				}
			}

			sb.append(String.format("    BigInt(0x%03X)", addr));
			if (bc < 255) {
				sb.append(",");
			}
			sb.append(String.format("  // 0x%02X: %s\n", bc, mnemonic));
		}

		sb.append("  )\n");
		sb.append("\n");

		// Add metadata
		sb.append("  /** Special addresses for interrupt/exception handling */\n");
		sb.append("  val sysNoimAddr = 0x" + String.format("%03X", noim_addr) +
				  "  // sys_noim (not implemented)\n");
		sb.append("  val sysIntAddr  = 0x" + String.format("%03X", int_addr) +
				  "  // sys_int (interrupt handler)\n");
		sb.append("  val sysExcAddr  = 0x" + String.format("%03X", exc_addr) +
				  "  // sys_exc (exception handler)\n");
		sb.append("  val sysGcStopAddr = 0x" + String.format("%03X", gcstop_addr) +
				  "  // sys_gcstop (GC stop-the-world safepoint)\n");
		sb.append("\n");

		// Alternate handler addresses (e.g., imul_sw for software multiply)
		sb.append("  /** Alternate handler addresses for bytecodes with both HW and SW handlers */\n");
		sb.append("  val altEntries: Map[Int, Int] = Map(\n");
		int altCount = 0;
		int altTotal = altBcToAddr.size();
		for (Map.Entry<Integer, Integer> entry : altBcToAddr.entrySet()) {
			int bc = entry.getKey();
			int addr = entry.getValue();
			String mnemonic = JopInstr.name(bc);
			if (mnemonic == null) mnemonic = "???";
			sb.append(String.format("    0x%02X -> 0x%03X", bc, addr));
			altCount++;
			if (altCount < altTotal) sb.append(",");
			sb.append("  // " + mnemonic + "_sw");
			sb.append("\n");
		}
		sb.append("  )\n");
		sb.append("\n");

		// DSP-accelerated handler addresses (e.g., imul_dsp for DSP multiply)
		sb.append("  /** DSP-accelerated handler addresses for bytecodes with DSP alternatives */\n");
		sb.append("  override val dspAltEntries: Map[Int, Int] = Map(\n");
		int dspAltCount = 0;
		int dspAltTotal = dspAltBcToAddr.size();
		for (Map.Entry<Integer, Integer> entry : dspAltBcToAddr.entrySet()) {
			int bc = entry.getKey();
			int addr = entry.getValue();
			String mnemonic = JopInstr.name(bc);
			if (mnemonic == null) mnemonic = "???";
			sb.append(String.format("    0x%02X -> 0x%03X", bc, addr));
			dspAltCount++;
			if (dspAltCount < dspAltTotal) sb.append(",");
			sb.append("  // " + mnemonic + "_dsp");
			sb.append("\n");
		}
		sb.append("  )\n");
		sb.append("}\n");

		scala.write(sb.toString());
		scala.close();
		outputs.put(objectName + ".scala", scala.toString());
	}

	/**
	 * Everything pass2 generates, by file name, written only once the whole
	 * source has assembled without an error. Until item 191 the files were
	 * written as they were generated, so an undefined label still left a
	 * complete-looking ROM and jump table for sbt to compile.
	 */
	/** The source with the preprocessor's line markers, -l: what a debugger's map is made from. */
	private String marked;

	/**
	 * Where every address is written, for a debugger (status item 243): the instructions of the
	 * source with line markers are the assembled ones, in the same order. Fields between tabs:
	 * i address file line; l address label file line (a handler's label is its bytecode); v slot
	 * variable, and c slot value, in the scratch area.
	 */
	private String map() throws IOException {
		StringBuilder m = new StringBuilder("# Where the microcode is written. By Jopa; do not edit.\n");
		BufferedReader in = new BufferedReader(new FileReader(marked));
		java.util.regex.Pattern marker = java.util.regex.Pattern.compile("# (\\d+) \"(.*)\".*");
		String file = "";
		int at = 0, pc = 0;
		for (String s; (s = in.readLine()) != null; ++at) {
			java.util.regex.Matcher k = marker.matcher(s);
			if (k.matches()) {
				at = Integer.parseInt(k.group(1)) - 1;
				file = new File(k.group(2)).getName();
				continue;
			}
			Line l = getLine(tokens(new StringReader(s + "\n")));
			String label = l.jinstr != -1 ? JopInstr.name(l.jinstr) : l.label;
			if (label != null) m.append("l\t" + pc + "\t" + label + "\t" + file + "\t" + at + "\n");
			if (l.instr != null) m.append("i\t" + pc++ + "\t" + file + "\t" + at + "\n");
		}
		in.close();
		if (pc != romLen) {
			System.out.println("error: " + marked + " has " + pc + " instructions, and " + fname + " " + romLen);
			error = true;
		}
		for (int i = 0; i < varList.size(); ++i) m.append("v\t" + i + "\t" + varList.get(i) + "\n");
		for (int i = 0; i < constList.size(); ++i) m.append("c\t" + (CONST_ADDR + i) + "\t" + constList.get(i) + "\n");
		return m.toString();
	}

	private Map<String, String> outputs = new LinkedHashMap<String, String>();

	/** Write the outputs, or on an error delete any left by an earlier run. */
	void finish() throws IOException {
		if (error) {
			for (String f : new String[] { "rom.mif", "mem_rom.dat", "ram.mif", "mem_ram.dat", objectName + ".scala" }) {
				new File(dstDir + f).delete();
			}
			System.out.println("Errors in assembler file "+fname+": no output written");
			System.exit(1);
		}
		for (Map.Entry<String, String> e : outputs.entrySet()) {
			FileWriter w = new FileWriter(dstDir + e.getKey());
			w.write(e.getValue());
			w.close();
		}
		System.out.println("Generated Scala jump table: " + dstDir + objectName + ".scala");
	}

	private boolean processOptions(String clist[]) {
		boolean success = true;

		for (int i = 0; i < clist.length; i++) {
			if (clist[i].equals("-s")) {
				srcDir = clist[++i];
			} else if (clist[i].equals("-d")) {
				dstDir = clist[++i];
			} else if (clist[i].equals("-n")) {
				objectName = clist[++i];
			} else if (clist[i].equals("-l")) {
				marked = clist[++i];
			} else {
				fname = clist[i];
			}
		}

		return success;
	}

/**
*	Main for Jop assembler.
*/
	public static void main(String args[]) {

		if (args.length < 1) {
			System.out.println(
				"usage: java Jopa [-s srcDir] [-d dstDir] [-n ObjectName] [-l file with line markers] filename");
			System.exit(-1);
		}

		Jopa j = new Jopa(args);
		Instruction.checkTable();
		j.pass1();
		j.pass2();
		try {
			j.finish();
		} catch (IOException e) {
			System.out.println(e.getMessage());
			System.exit(-1);
		}
	}
}
