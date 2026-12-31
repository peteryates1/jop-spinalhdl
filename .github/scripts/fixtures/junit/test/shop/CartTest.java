// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package shop;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

/** As JUnit has it: neither the class nor its methods need be public. */
class CartTest {
	private static int started, all;
	private Cart cart;

	@BeforeAll
	static void once() {
		++all;
	}

	@BeforeEach
	void aCart() {
		cart = new Cart();
		cart.add(5);
		++started;
	}

	@AfterEach
	void itIsStillThere() {
		assertNotNull(cart);
	}

	@AfterAll
	static void last() {
		System.out.println("carts " + started + ", once " + all);
	}

	@Test
	void adds() {
		cart.add(7);
		assertEquals(12, cart.total());
		assertArrayEquals(new int[] { 5, 7 }, cart.sorted());
	}

	@Test
	void eachHasItsOwn() {
		assertEquals(5, cart.total(), "one from the test before is in it");
		assertEquals(1, all);
	}

	@Test
	@DisplayName("the total is wrong")
	void wrongTotal() {
		cart.add(1);
		assertEquals(7, cart.total(), "with 5 and 1");
	}

	@Test
	void refusesLessThanNothing() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cart.add(-1));
		assertEquals("a price below 0: -1", e.getMessage());
		assertThrowsExactly(IllegalArgumentException.class, () -> cart.add(-1));
		assertDoesNotThrow(() -> cart.add(0));
	}

	@Test
	void averageOfNothing() {
		new Cart().average();
	}

	@Test
	void whatIsThrown() {
		cart.add(-2);
	}

	@Test
	void checkedAreAllowed() throws Exception {
		throw new java.io.IOException("none of that");
	}

	@Test
	void theSameOneAgain() {
		try {
			cart.add(-3);
		} finally {
			cart.add(3);
		}
	}

	@Test
	@Disabled("not today")
	void notToday() {
		fail("it is disabled");
	}

	@Test
	void onlyIf() {
		assumeTrue(cart.total() > 100, "a small one");
		fail("it is not to come here");
	}

	@RepeatedTest(3)
	void again() {
		assertTrue(cart.total() == 5);
	}

	@Nested
	class WithTwo {
		private int before;

		@BeforeEach
		void another() {
			before = cart.total();
			cart.add(before);
		}

		@Test
		void bothAreIn() {
			assertEquals(10, cart.total());
			assertEquals(5, before);
		}

		@Test
		void andFail() {
			assertEquals(11, cart.total());
		}
	}
}
