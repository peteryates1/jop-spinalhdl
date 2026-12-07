// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.io;

import java.io.IOException;
import java.io.OutputStream;

import com.jopdesign.sys.JVMHelp;

public class JOPOutputStream extends OutputStream {

	public void write(int b) throws IOException {
		JVMHelp.wr((char) (b & 0xff));
	}

}
