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
import com.jopdesign.sys.Native;

/**
 * Representation of the system device (sc_sy.vhd)
 * @author martin
 *
 */

public final class SysDevice extends HardwareObject {

	// The handle make() builds: a whole handle, Const.HANDLE_SIZE words, as
	// this class's FIRST static ints (item 212; DeviceRegisterMapTest).
	private static int handle, handle1, handle2, handle3, handle4, handle5, handle6, handle7;
	
	// Not "= null": that would be a static initialiser, and one that ran after the runtime's
	// classes have asked for the instance would forget it (status item 245).
	private static SysDevice instance;
	
	public static SysDevice getInstance() {
		if(instance==null)
			instance = (SysDevice) make(new SysDevice(), Const.IO_SYS_DEVICE, Native.rdIntMem(Const.RAM_CP));
		return instance;
	}
	
	/**
	 * counter and interrupt
	 */
	public volatile int cntInt;
	
	/**
	 * us counter and timer
	 */
	public volatile int uscntTimer;
	
	/**
	 * Interrupt number on read
	 * SW interrupt on write
	 * 
	 */
	public volatile int intNr;
	
	/**
	 * Watchdog
	 */
	public volatile int wd;
	
	/**
	 * Exception register
	 */
	public volatile int exception;
	
	/**
	 * Lock acquisition (ISLU)
	 */
	public volatile int lock_acquire;
	
	/**
	 * Processor number (and ISLU lock release)
	 */
	public volatile int cpuId;
	
	/**
	 * CMP sync???
     */
	public volatile int signal;
	
	/**
	 * Interrupt mask for individual interrupts
	 * a write only register
	 */
	public volatile int intMask;
	
	/**
	 * Clear all pending interrupts
	 * a write only register
	 */
	public volatile int clearInt;
	
	/**
	 * Deadline port (read is unused ram access counter)
	 */
	public volatile int deadLine;
	
	/**
	 * Number of CPUs
	 */
	public volatile int nrCpu;
	
	/**
	 * Performance counters.
	 * -1 resets all counter
	 * Currently only used in JopSim for data access and cache statistics.
	 */
	public volatile int perfCounter;
}