// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Class literals and getClass(). Until 2026-12-26 a literal was the address of the
 * class's structure and no object, so a call on one went to a wild address, and an
 * assert makes such a call; and there was no getClass() (status item 224).
 */
public class ClassObjects {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	static class Nested {
		public boolean equals(Object o) {
			return o != null && getClass() == o.getClass();
		}

		public int hashCode() {
			return 1;
		}
	}

	static class Below extends Nested {
	}

	interface Shape {
	}

	interface Round extends Shape {
	}

	static class Circle implements Round {
	}

	enum Colour {
		RED, GREEN {
			int n() {
				return 2;
			}
		};

		int n() {
			return 1;
		}
	}

	/** Never made, and named only in a literal. */
	static class Unused {
	}

	private static String caught(Runnable r) {
		try {
			r.run();
			return "nothing";
		} catch (RuntimeException e) {
			return e.getClass().getName();
		}
	}

	private static int busy(Class<?> lock) {
		synchronized (lock) {
			return lock.getName().length();
		}
	}

	public static void main(String[] args) {
		p("names", String.class.getName() + " " + Nested.class.getName() + " " + Unused.class.getName());
		p("simple names", String.class.getSimpleName() + " " + Below.class.getSimpleName() + " " + Map.Entry.class.getSimpleName());
		p("as strings", String.class + ", " + Shape.class);
		Object s = "x", n = new Below(), l = new ArrayList<String>();
		p("getClass", s.getClass().getName() + " " + n.getClass().getName() + " " + l.getClass().getName());
		p("one object each", (s.getClass() == String.class) + " " + (n.getClass() == Below.class) + " " + (n.getClass() == (Object) Nested.class)
			+ " " + (new Nested().getClass() == new Nested().getClass()));
		p("equals by class", new Nested().equals(new Nested()) + " " + new Nested().equals(n) + " " + n.equals(null));
		p("superclasses", Below.class.getSuperclass() + " " + Nested.class.getSuperclass() + " " + Object.class.getSuperclass() + " " + Shape.class.getSuperclass());
		p("isInstance", Nested.class.isInstance(n) + " " + Below.class.isInstance(new Nested()) + " " + Shape.class.isInstance(new Circle())
			+ " " + Object.class.isInstance(args) + " " + String.class.isInstance(null));
		p("isAssignableFrom", Nested.class.isAssignableFrom(Below.class) + " " + Below.class.isAssignableFrom(Nested.class)
			+ " " + Shape.class.isAssignableFrom(Circle.class) + " " + Shape.class.isAssignableFrom(Round.class) + " " + Object.class.isAssignableFrom(Shape.class));
		p("kinds", Shape.class.isInterface() + " " + Nested.class.isInterface() + " " + Colour.class.isEnum() + " " + Nested.class.isEnum() + " " + String.class.isArray());
		p("cast", String.class.cast(s) + " " + caught(new Runnable() {
			public void run() {
				String.class.cast(Integer.valueOf(1));
			}
		}));

		p("arrays", int[].class.getName() + " " + String[].class.getName() + " " + long[][].class.getName() + " " + args.getClass().getName());
		p("arrays, simply", int[].class.getSimpleName() + " " + String[][].class.getSimpleName() + " " + new Nested[1].getClass().getSimpleName());
		p("one object each array", (args.getClass() == String[].class) + " " + (new int[1].getClass() == new int[2].getClass())
			+ " " + ((Object) new int[1].getClass() == new long[1].getClass()) + " " + (int[].class == new int[0].getClass()));
		p("of what", String[].class.getComponentType() + " " + long[][].class.getComponentType().getName() + " " + String.class.getComponentType()
			+ " " + int[].class.isArray() + " " + int[].class.isInstance(new int[1]) + " " + Object[].class.isInstance(args) + " " + int[].class.getSuperclass());

		Map<Class<?>, String> names = new HashMap<Class<?>, String>();
		names.put(String.class, "string");
		names.put(Below.class, "below");
		names.put(int[].class, "ints");
		p("as keys", names.get(s.getClass()) + " " + names.get(n.getClass()) + " " + names.get(new int[3].getClass()) + " " + names.get(Nested.class));
		p("as a lock", busy(String.class) + " " + busy(int[].class));

		p("an enum's", Colour.RED.getClass().getName() + " " + (Colour.RED.getClass() == Colour.class) + " " + (Colour.GREEN.getClass() == Colour.class)
			+ " " + (Colour.GREEN.getDeclaringClass() == Colour.class));
		p("its constants", Colour.class.getEnumConstants().length + " " + Colour.class.getEnumConstants()[1] + " " + (Nested.class.getEnumConstants() == null));
		p("by name", Colour.valueOf("GREEN").n() + " " + Colour.valueOf("RED") + " " + Enum.valueOf(Colour.class, "RED").ordinal());
		try {
			Colour.valueOf("BLUE");
		} catch (IllegalArgumentException e) {
			p("no such name", e.getMessage());
		}
		p("a library's enum", RoundingMode.valueOf("CEILING") + " " + RoundingMode.values().length + " " + RoundingMode.HALF_UP.compareTo(RoundingMode.UP));

		p("exceptions", caught(new Runnable() {
			public void run() {
				Object o = "s";
				p("not reached", (Integer) o);
			}
		}) + " " + caught(new Runnable() {
			public void run() {
				throw new IllegalStateException();
			}
		}));
		assert args.length > 5 : "not reached: assertions are off";
		List<Class<?>> all = new ArrayList<Class<?>>();
		all.add(Shape.class);
		all.add(Shape[].class);
		p("in a list", all + " " + all.contains(Shape.class));
	}
}
