// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

/*
  Deep-stack entry point for STACK-CACHE configurations only.

  WHY THIS EXISTS. DeepRecursion is excluded from DoAll, and DoAll.java said
  "Run via JopStackCacheSim which includes it explicitly" -- but that sim ran
  DoAll, so each side pointed at the other and the test ran NOWHERE. It had not
  executed in this tree until 2026-09-15 (status item 133).

  It cannot simply be added to DoAll: without the stack cache the classic stack
  is 256 words with 64 of scratch, leaving 192 usable, and deepSum(50) alone
  needs roughly 250. On a non-cache config it overflows the stack, which there
  is reported as an uncaught StackOverflowError and ends the program (items 133,
  185: it HUNG until spOv was wired). Adding it to DoAll would end the suite
  early on every non-cache board.

  So it gets its own main, and JopStackCacheSim runs THIS.
*/
package jvm;

public class DeepAll {

	public static void main(String[] args) {
		TestCase tc[] = {
				new DeepRecursion(),
				// The AR access path itself, then the collector that depends on
				// it (status item 133). Both BEFORE DeepThrow: a failing
				// DeepThrow ends the run with "Uncaught exception", and a failing
				// DeepGc can corrupt this method's own `tc`.
				new DeepIntMem(),
				new DeepGc(),
				// Interrupts that arrive while a bank is moved (status item 230).
				new DeepInterrupt(),
				// Throwing from a frame the stack cache is no longer holding
				// (status item 133). Belongs here rather than in DoAll for the
				// same reason DeepRecursion does: the depth overflows a
				// non-cache stack.
				new DeepThrow(),
		};

		// The count, as DoAll prints it, so a harness can tell "every test passed"
		// from "some never printed": hw_verify.py and SimVerdict both read it.
		// This printed none, so its sims could judge it by nothing (item 177).
		System.out.println("DeepAll: " + tc.length + " tests");

		for (int i = 0; i < tc.length; ++i) {
			System.out.print(tc[i].toString());
			if (tc[i].test()) {
				System.out.println(" ok");
			} else {
				System.out.println(" failed!");
			}
		}
		System.out.println("DeepAll done");
	}
}
