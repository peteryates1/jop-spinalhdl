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
 * Created on Dec 15, 2004
 */

package com.jopdesign.build;
import com.jopdesign.sys.Const;
import java.io.PrintWriter;
import java.util.*;

/**
 * @author Falvius
 *
 */
public class StringInfo {
	
	/**
	 * A string literal is laid out PACKED in the image, not as a heap object: a
	 * 4-word String handle (PTR, MTAB_ALEN, SPACE, TYPE), a 2-word char[]
	 * handle (PTR, MTAB_ALEN = the length), the String's one field `value`,
	 * then the characters. The words a full handle would have after TYPE are
	 * the char[] handle here; a literal lies in the image, outside the handle
	 * area, so the collector does not treat it as one of its handles.
	 *
	 * The packing is a second statement of the handle layout, which
	 * jop.memory.HandleLayout defines (status item 119 missed it; found under
	 * item 138). It holds only while a handle's first four words are PTR,
	 * MTAB_ALEN, SPACE and TYPE in that order, so that is checked here rather
	 * than assumed: a different layout must fail the link, not the board.
	 */
	final static int STR_OBJ_LEN = 4+2+1;
	static {
		if (Const.HANDLE_PTR != 0 || Const.HANDLE_MTAB_ALEN != 1
				|| Const.HANDLE_SPACE != 2 || Const.HANDLE_TYPE != 3) {
			throw new Error("string literals are packed as handle words PTR, MTAB_ALEN, SPACE, TYPE = 0..3,"
					+ " but Const has " + Const.HANDLE_PTR + ", " + Const.HANDLE_MTAB_ALEN + ", "
					+ Const.HANDLE_SPACE + ", " + Const.HANDLE_TYPE + " -- StringInfo.dump must follow HandleLayout");
		}
	}

	public static HashMap usedStrings = new HashMap();
	public static List list = new LinkedList();
	public static JopClassInfo cli;
	public static int stringTableAddress = -1;
	public static int length = 0;

	/**
	 * relative address to start of the String table
	 */
	public int startAddress;
	public String string;
	
	public static void addString(String s) {
		if(usedStrings.containsKey(s)) return;
		// System.err.println("// Constant String: " + s);
		StringInfo si = new StringInfo(s, length);
		usedStrings.put(s, si);
		list.add(si);
		
		length += STR_OBJ_LEN+s.length();
	}
	public static StringInfo getStringInfo(String s) {
		StringInfo si = (StringInfo) usedStrings.get(s);
		return si;
	}
	
	/**
	 * Get the address of the String object.
	 * Internal startAddress points to the the object (= first field).
	 * @return
	 */
	public int getAddress() {
		return startAddress;
	}

	
	public StringInfo(String s, int addr) {
		string = s;
		startAddress = addr;
	}
	
	
	private final static int maxCom = 20;
	
	public String getSaveString() {
		
		StringBuffer sb = new StringBuffer("\"");
		for (int i=0; i<string.length() && i<maxCom; ++i) {
			char ch = string.charAt(i);
			if (ch<' ' || ch>'~') {
				sb.append('\\');
				if (ch=='\r') sb.append("r");
				else if (ch=='\n') sb.append("n");
				else {
					sb.append('0');
					sb.append(Integer.toOctalString((int) ch));
				}			
			} else {
				sb.append(ch);
			}
		}
		if (string.length() > maxCom) { 
			sb.append("...");
		}
		sb.append("\"");
		
		return sb.toString();
	}

//	private void commentary(String s, int addrCnt, CCodeWriter out ) {
	private void commentary(String s, int addrCnt, PrintWriter out) {
		out.println("\t//\t"+addrCnt+"\t"+getSaveString());
	}
	
	public void dump(PrintWriter out, JopClassInfo strcli) {

		int addr = stringTableAddress+startAddress;
		commentary(string, addr, out);
		out.println("\t"+(addr+6)+",\t//\tHANDLE_PTR -> the `value` field");
		out.println("\t"+strcli.methodsAddress+",\t//\tHANDLE_MTAB_ALEN: String mtab");
		out.println("\t0,\t//\tHANDLE_SPACE");
		out.println("\t0,\t//\tHANDLE_TYPE: IS_OBJ");
		out.println("\t"+(addr+7)+",\t//\tchar[] HANDLE_PTR -> first element");
		out.println("\t"+string.length()+",\t//\tchar[] HANDLE_MTAB_ALEN: the length");
		out.println("\t"+(addr+4)+",\t//\t`value` -> the char[] handle");
			
		byte chrsp[] = null;

		try {
		    chrsp = string.getBytes("ISO-8859-1");
		} catch(java.io.UnsupportedEncodingException e) {
		    System.err.println(e);
		    System.exit(-1);
		}
		out.print("\t");
		for(int i=0;i<chrsp.length;i++) {
			out.print(chrsp[i]+", ");
			if ((i&0x07)==7) {
				out.println();
				out.print("\t");
			}
		}
		out.println();

	}
}
