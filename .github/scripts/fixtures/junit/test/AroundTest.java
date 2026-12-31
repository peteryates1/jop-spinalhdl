// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/** What goes wrong around the tests; and what they inherit. */
class AroundTest {

	static abstract class Shared {
		String said = "";

		@BeforeEach
		void first() {
			said += "first ";
		}

		@Test
		void inherited() {
			assertEquals("first second ", said);
		}

		@Test
		void replaced() {
			fail("the other one is to run");
		}
	}

	static class InheritsTest extends Shared {
		@BeforeEach
		void second() {
			said += "second ";
		}

		@Test
		@Override
		void replaced() {
			assertEquals("first second ", said);
		}
	}

	static class BeforeFailsTest {
		@BeforeEach
		void before() {
			throw new IllegalStateException("not ready");
		}

		@Test
		void never() {
			System.out.println("this is never said");
		}
	}

	static class AfterFailsTest {
		private static int afters;

		@AfterAll
		static void last() {
			System.out.println("afters " + afters);
		}

		@AfterEach
		void after() {
			++afters;
			throw new IllegalStateException("not tidy");
		}

		@Test
		void good() {
		}

		@Test
		void bad() {
			fail("this one counts");
		}
	}

	static class NoneOfThemTest {
		@BeforeAll
		static void once() {
			throw new IllegalStateException("not at all");
		}

		@Test
		void never() {
			System.out.println("this is never said");
		}
	}

	@Disabled("the whole of it")
	static class DisabledTest {
		@Test
		void never() {
			System.out.println("this is never said");
		}
	}
}
