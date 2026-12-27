// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

/**
 * Methods with a body in an interface: default and static ones, Java 8's (status item
 * 224). A call to one is not always an invokeinterface: a static one is an
 * invokestatic, and Named.super.name() an invokespecial, each on an interface. The
 * linker's inliner took every call on an interface for an invokeinterface, and
 * crashed on these from 2026-12-24, when it became the default, to 2026-12-26.
 *
 * Behind that were faults that had always been there, each a check below: Named.super
 * called an index as if it were an address; a class two interfaces away from a default
 * had none, and one with a choice got the first named and not the most specific; an
 * interface that no class implements could not run a static method, nor fill an array
 * constant; and two classes with one default at different places in their method
 * tables called by the place in whichever was linked last.
 *
 * And a class three below the one that implements an interface was not of that interface,
 * if the linker wrote it before the classes between: it took the table of the class above
 * it, which had not yet taken its own. Hence chains whose names go up and down.
 */
public class InterfaceMethodTest extends TestCase {

	interface Shape {
		int side();

		default int area() {
			return side() * side();
		}

		default int twice() {
			return 2 * area();
		}

		static Shape of(int n) {
			return new Square(n);
		}

		static int unit() {
			return 1;
		}
	}

	static class Square implements Shape {
		final int n;

		Square(int n) {
			this.n = n;
		}

		public int side() {
			return n;
		}
	}

	interface Marked { }
	static class A1 implements Marked { }
	static class A2 extends A1 { }
	static class A3 extends A2 { }
	static class A4 extends A3 { }
	static class A5 extends A4 { }
	static class C5 implements Marked { }
	static class C4 extends C5 { }
	static class C3 extends C4 { }
	static class C2 extends C3 { }
	static class C1 extends C2 { }

	/** How many of these are of the interface, asked and cast. */
	private static int marked(Object[] all) {
		int n = 0;
		for (Object o : all) {
			if (o instanceof Marked) ++n;
			try {
				if ((Marked) o == o) n += 100;
			} catch (ClassCastException e) {
				n += 10000;
			}
		}
		return n;
	}

	/** Its own method stands before the interface's. */
	static class Flat extends Square {
		Flat(int n) {
			super(n);
		}

		public int area() {
			return -1;
		}
	}

	/** An interface that replaces what it inherits. */
	interface Cube extends Shape {
		default int area() {
			return 6 * Shape.super.area();
		}
	}

	static class Die implements Cube {
		public int side() {
			return 3;
		}
	}

	interface Left {
		default int which() {
			return 1;
		}
	}

	interface Right {
		default int which() {
			return 2;
		}
	}

	/** Two defaults for one method: the class has to choose. */
	static class Both implements Left, Right {
		public int which() {
			return 10 * Left.super.which() + Right.super.which();
		}
	}

	static class Base {
		public int which() {
			return 7;
		}
	}

	/** A superclass's method wins over an interface's. */
	static class Heir extends Base implements Left {
	}

	/** Replaces Left's: what a class of both has, in whatever order it names them. */
	interface Lefter extends Left {
		default int which() {
			return 5;
		}
	}

	static class General implements Left {
	}

	static class LaterLefter extends General implements Lefter {
	}

	static class LeftFirst implements Left, Lefter {
	}

	/** Declares nothing: its default is one interface further up. */
	interface Middle extends Left {
	}

	interface Lower extends Middle {
	}

	static class Far implements Lower {
	}

	static class FarSuper implements Middle {
		public int which() {
			return 20 + Middle.super.which();
		}
	}

	/** A default that calls the one it replaces, called in the same way. */
	interface Upon extends Left {
		default int which() {
			return 100 + Left.super.which();
		}
	}

	static class Deep implements Upon {
		public int which() {
			return 1000 + Upon.super.which();
		}
	}

	static abstract class Partly implements Shape {
		int through() {
			return area();
		}
	}

	static class Whole extends Partly {
		public int side() {
			return 8;
		}
	}

	/** Calls what its interface's own interface declares, and nothing here has. */
	interface Count {
		int count();
	}

	interface Counts extends Count {
	}

	static abstract class Counter implements Counts {
		int twice() {
			return 2 * count();
		}
	}

	static class Three extends Counter {
		public int count() {
			return 3;
		}
	}

	/** Two classes with the same default, at different places in their tables. */
	static class Early implements Left {
	}

	static class Late implements Left {
		int a() {
			return 11;
		}

		int b() {
			return 12;
		}
	}

	/** Two that nobody implements, with a static method of one name. */
	interface One {
		static int f() {
			return 1;
		}
	}

	interface Two {
		int[] TABLE = { 4, 5 };

		static int f() {
			return 2;
		}
	}

	public String toString() {
		return "InterfaceMethodTest";
	}

	private static boolean check(String probe, int is, int want) {
		if (is != want) {
			System.out.print(probe);
			System.out.print(" is ");
			System.out.print(is);
			System.out.println(" failed");
		}
		return is == want;
	}

	static Shape none;		// null, read through a field

	public boolean test() {
		boolean ok = true;
		Shape s = new Square(4);
		Square q = new Square(5);
		ok &= check(" default", s.area(), 16);
		ok &= check(" default calling a default", s.twice(), 32);
		ok &= check(" through the class", q.area(), 25);
		ok &= check(" static", Shape.of(6).area() + Shape.unit(), 37);
		Shape f = new Flat(4);
		ok &= check(" overridden", f.area(), -1);
		ok &= check(" overridden, from a default", f.twice(), -2);
		Shape d = new Die();
		ok &= check(" replaced by an interface", d.area(), 54);
		ok &= check(" replaced, from a default", d.twice(), 108);
		ok &= check(" two defaults", new Both().which(), 12);
		Left h = new Heir();
		ok &= check(" the superclass first", h.which(), 7);
		Left l = new LaterLefter();
		ok &= check(" the more specific, added later", l.which(), 5);
		General g = new LaterLefter();
		ok &= check(" the more specific, through a superclass", g.which(), 5);
		l = new LeftFirst();
		ok &= check(" the more specific, named last", l.which(), 5);
		ok &= check(" named last, through the class", new LeftFirst().which(), 5);
		l = new Far();
		ok &= check(" two interfaces up", l.which(), 1);
		ok &= check(" two up, through the class", new Far().which(), 1);
		ok &= check(" super, inherited by the interface", new FarSuper().which(), 21);
		ok &= check(" super of a super", new Deep().which(), 1101);
		ok &= check(" in an abstract class", new Whole().through(), 64);
		ok &= check(" abstract, declared two interfaces up", new Three().twice(), 6);
		Early early = new Early();
		Late late = new Late();
		ok &= check(" at two places", 1000 * early.which() + 100 * late.which() + late.a() + late.b(), 1123);
		ok &= check(" static, implemented by none", 10 * One.f() + Two.f(), 12);
		ok &= check(" array constant, implemented by none", Two.TABLE[1], 5);
		ok &= check(" of the interface, far below", marked(new Object[] { new A3(), new A4(), new A5(), new C3(), new C2(), new C1() }), 606);
		// Often enough for the inliner to want it.
		int sum = 0;
		for (int i = 0; i < 10; ++i) sum += Shape.of(i).area() + Shape.unit();
		ok &= check(" in a loop", sum, 295);
		int caught = 0;
		try {
			none.area();
		} catch (NullPointerException e) {
			caught = 1;
		}
		ok &= check(" of null", caught, 1);
		return ok;
	}
}
