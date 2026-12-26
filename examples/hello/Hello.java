// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

/** A first program for JOP: docs/getting-started.md. */
public class Hello {

	public static void main(String[] args) {
		int sum = 0;
		for (int i = 1; i <= 100; ++i) sum += i;
		System.out.println("Hello from JOP, 1 to 100 is " + sum);
	}
}
