// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * Test exception edge cases: StackOverflowError, IllegalMonitorStateException.
 *
 * T1: throw+catch StackOverflowError (SOE class instantiation + athrow with Error subclass)
 * T2: throw+catch IllegalMonitorStateException (IMSE class instantiation + athrow)
 * T3: Hardware exception path for EXC_MON via IO_EXCPT write
 *     (IO_EXCPT -> BmbSys excPend -> BytecodeFetchStage sys_exc ->
 *      JVMHelp.except() -> throw IMSExc)
 *
 * T1 only tests throw+catch. A HARDWARE stack overflow (EXC_SPOV, which
 * StackStage does raise -- status items 133, 185) is jvm.StackOverflowTwice,
 * run from jvm.SpOvAll on a stack-cache core: it must overflow the stack, so
 * it cannot sit in DoAll.  (This said EXC_SPOV was never raised; it is.)
 */
public class HwExceptionTest extends TestCase {

	public String toString() {
		return "HwExceptionTest";
	}

	public boolean test() {
		boolean ok = true;

		// T1: throw + catch StackOverflowError
		boolean caught = false;
		try {
			throw new StackOverflowError();
		} catch (StackOverflowError e) {
			caught = true;
		}
		if (!caught) System.out.print(" T1");
		ok &= caught;

		// T2: throw + catch IllegalMonitorStateException
		caught = false;
		try {
			throw new IllegalMonitorStateException();
		} catch (IllegalMonitorStateException e) {
			caught = true;
		}
		if (!caught) System.out.print(" T2");
		ok &= caught;

		// T3: Hardware exception dispatch for EXC_MON
		// Native.wr writes to IO_EXCPT -> BmbSys sets excPend ->
		// BytecodeFetchStage redirects to sys_exc -> JVMHelp.except()
		// reads EXC_MON -> throws pre-allocated IMSExc
		caught = false;
		try {
			Native.wr(Const.EXC_MON, Const.IO_EXCPT);
		} catch (IllegalMonitorStateException e) {
			caught = true;
		}
		if (!caught) System.out.print(" T3");
		ok &= caught;

		return ok;
	}
}
