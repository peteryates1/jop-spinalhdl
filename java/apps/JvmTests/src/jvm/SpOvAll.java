// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  Entry point for the hardware stack-overflow test (status item 185). Its own
  main, like DeepAll: a test that overflows the stack must not sit inside a
  suite whose own frames it could take down with it if recovery fails.
  Run by JopJvmTestsBramSim (no stack cache) and JopStackCacheSim (cached).
*/
package jvm;

public class SpOvAll {
	public static void main(String[] args) {
		TestCase tc[] = {
				new StackArFault(),
				new StackOverflowTwice(),
		};
		System.out.println("SpOvAll: " + tc.length + " tests");
		for (int i = 0; i < tc.length; ++i) {
			System.out.print(tc[i].toString());
			if (tc[i].test()) {
				System.out.println(" ok");
			} else {
				System.out.println(" failed!");
			}
		}
		System.out.println("SpOvAll done");
	}
}
