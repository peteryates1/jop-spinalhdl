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

package com.jopdesign.hw;

import com.jopdesign.sys.JVMHelp;

public abstract class HardwareObject {

	/**
	 * Make a hardware object: o's fields become the device registers at
	 * address. Its HANDLE -- two words, the address and o's method table,
	 * which must never move -- is built in the static fields of the class
	 * whose constant pool is cp: pass Native.rdIntMem(Const.RAM_CP) from the
	 * driver's own method, and declare a whole handle, Const.HANDLE_SIZE
	 * words, as the driver's FIRST static int fields (status item 212):
	 *
	 *	private static int handle, handle1, handle2, handle3, handle4, handle5, handle6, handle7;
	 *
	 * Read here, RAM_CP would be THIS class's pool -- which had no statics,
	 * so every driver's handle went into the next class's static area and
	 * seven drivers shared one.
	 */
	public static Object make(Object o, int address, int cp) {
		return JVMHelp.makeHWObject(o, address, 0, cp);
	}
}
