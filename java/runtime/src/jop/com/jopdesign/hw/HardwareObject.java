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

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

public abstract class HardwareObject {

	// EACH HARDWARE OBJECT'S HANDLE LIVES HERE (status item 212).
	// make() runs with THIS class's constant pool, and JVMHelp.makeHWObject
	// builds the handle -- device address, method table -- at this class's
	// static primitive fields + 2*idx. These must stay the class's ONLY static
	// int fields, in this order. Before, there were none: the handles went
	// into the next class's statics, and seven drivers shared index 0. That
	// held only while those words were dead constants the linker allocated;
	// once it stopped (item 212), the handles overwrote live statics.
	// One index per driver; DeviceRegisterMapTest holds that.
	public static final int H_SERIAL  = 0;
	public static final int H_SYS     = 1;
	public static final int H_ETH     = 2;
	public static final int H_MDIO    = 3;
	public static final int H_SD      = 4;
	public static final int H_SD_SPI  = 5;
	public static final int H_VGA_DMA = 6;
	public static final int H_VGA     = 7;
	public static final int HANDLES   = 8;

	private static int h0, h0m, h1, h1m, h2, h2m, h3, h3m;
	private static int h4, h4m, h5, h5m, h6, h6m, h7, h7m;
	public static Object make(Object o, int address, int idx) {
		int cp = Native.rdIntMem(Const.RAM_CP);
		return JVMHelp.makeHWObject(o, address, idx, cp);
	}
}
