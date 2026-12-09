// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package test;

/**
 * A <clinit> dependency no initialiser names (status item 142), linked by
 * .github/scripts/check-clinit-order.sh.
 *
 * A superclass is initialised before its subclass (JLS 12.4.2, step 7), but
 * ClinitSub's initialiser never mentions ClinitBase, so JOPizer's analysis of
 * what a <clinit> references cannot see it. The name order puts ClinitBase
 * first by accident; the reverse tie-break does not, so only a dependency the
 * linker adds for the superclass keeps it first there.
 */
public class ClinitOrderFixture {
	public static void main(String[] args) {
		System.out.println(ClinitSub.sub + ClinitBase.base);
	}
}

class ClinitBase {
	static int base;
	static {
		base = 1;
	}
}

class ClinitSub extends ClinitBase {
	static int sub;
	static {
		sub = 2;
	}
}
