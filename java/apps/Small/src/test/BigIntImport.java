// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import java.math.BigInteger;

/**
 * Just import BigInteger — does the class load crash CI?
 */
public class BigIntImport {
	public static void main(String[] args) {
		System.out.println("BigIntImport start");
		System.out.println("done");
	}
}
