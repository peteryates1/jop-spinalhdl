// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  A stack overflow CAUGHT on a core WITHOUT a stack cache (status item 198).

  StackOverflowTwice recurses until StackOverflowError, catches it, and does it
  three times. On the stack-cache design that always worked (SpOvAll). Without
  the cache the overflow was reported uncaught and the program ended, by
  design: JVMHelp.except() moved SP down to STACK_OFF so the report could run,
  which also destroyed every frame the handler had to reach. The handler needs
  ~47 words above the overflow point; since item 198 the 512-word stack keeps a
  96-word margin, so it runs on top of the overflowed stack, as on the cached
  design.

  Its own main, like SpOvAll, which also holds StackArFault -- a stack-cache
  test -- and so cannot run here. Run by JopJvmTestsBramSim (no stack cache).
*/
package jvm;

public class SpOvTwice {
	public static void main(String[] args) {
		TestCase tc = new StackOverflowTwice();
		System.out.println("SpOvTwice: 1 tests");
		System.out.print(tc.toString());
		System.out.println(tc.test() ? " ok" : " failed!");
		System.out.println("SpOvTwice done");
	}
}
