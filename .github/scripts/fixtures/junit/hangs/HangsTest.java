// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Two that never come back, and what is around them is told all the same. */
class HangsTest {
	private static volatile boolean ever;

	@Test
	void before() {
	}

	@Test
	void hangs() {
		while (!ever) {
		}
	}

	@Test
	void between() {
		assertEquals(1, 2);
	}

	@Test
	void ends() {
		System.exit(3);
	}

	@Test
	void after() {
	}
}
