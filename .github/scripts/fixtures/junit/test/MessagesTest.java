// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

/** Each says something of its own when it fails; public, and in no package. */
public class MessagesTest {
	private static final Object NOTHING = null;

	@Test public void ints() { assertEquals(3, 4); }
	@Test public void withText() { assertEquals(3, 4, "three"); }
	@Test public void withLateText() { assertEquals(3L, 4L, () -> "three" + 3); }
	@Test public void strings() { assertEquals("abc", "abd"); }
	@Test public void doubles() { assertEquals(0.1, 0.3, 0.1); }
	@Test public void floats() { assertEquals(1f, 2f); }
	@Test public void chars() { assertEquals('a', 'b'); }
	@Test public void aNull() { assertEquals("abc", NOTHING); }
	@Test public void isTrue() { assertTrue(false); }
	@Test public void isTrueWithText() { assertTrue(false, "that"); }
	@Test public void isFalse() { assertFalse(true); }
	@Test public void isNull() { assertNull("x"); }
	@Test public void isNotNull() { assertNotNull(NOTHING, "it"); }
	@Test public void same() { assertSame("a", "b"); }
	@Test public void notSame() { assertNotSame("a", "a"); }
	@Test public void notEquals() { assertNotEquals(5, 5); }
	@Test public void noText() { fail(); }
	@Test public void text() { fail("so it is"); }
	@Test public void arrays() { assertArrayEquals(new int[] { 1, 2, 3 }, new int[] { 1, 5, 3 }); }
	@Test public void arrayLengths() { assertArrayEquals(new byte[2], new byte[3], "bytes"); }
	@Test public void arrayOfArrays() { assertArrayEquals(new Object[] { "a", new int[] { 1, 2 } }, new Object[] { "a", new int[] { 1, 3 } }); }
	@Test public void noArray() { assertArrayEquals(new String[0], null); }
	@Test public void lists() { assertIterableEquals(Arrays.asList(1, 2), Arrays.asList(1, 3)); }
	@Test public void listLengths() { assertIterableEquals(Arrays.asList(1, 2), Arrays.asList(1)); }
	@Test public void throwsNothing() { assertThrows(IllegalStateException.class, () -> { }); }
	@Test public void throwsAnother() { assertThrows(IllegalStateException.class, () -> { throw new RuntimeException("not that"); }, "wanted"); }
	@Test public void throwsAtAll() { assertDoesNotThrow(() -> { throw new RuntimeException("not that"); }); }
	@Test public void instance() { assertInstanceOf(String.class, 5); }
	@Test public void all() { assertAll("both", () -> assertEquals(1, 2), () -> { }, () -> fail("and that")); }
	@Test public void own() { throw new AssertionError("without JUnit"); }

	@Test
	public void whatIsRight() {
		assertEquals(3, 3);
		assertEquals(0.1, 0.2, 0.11);
		assertEquals(Double.NaN, Double.NaN);
		assertEquals(null, NOTHING);
		assertNotEquals("a", "b");
		assertArrayEquals(new double[] { 1, 2 }, new double[] { 1, 2.05 }, 0.1);
		assertArrayEquals(new Object[] { "a", null }, new Object[] { "a", null });
		assertIterableEquals(Arrays.asList("a", "b"), Arrays.asList("a", "b"));
		assertEquals("x", assertInstanceOf(String.class, (Object) "x"));
		assertEquals(6, assertDoesNotThrow(() -> 6));
		assertAll(() -> assertTrue(true), () -> assertFalse(false));
	}

	private int[] none;

	@Test public void nullPointer() { none[0] = 1; }
	@Test public void outOfBounds() { int[] few = new int[3]; few[5] = 1; }
	@Test public void tooDeep() { deeper(1); }

	private int deeper(int n) {
		return deeper(n + 1) + 1;
	}
}
