// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package jvm;

/**
 * The general inliner's null check (status item 179).
 *
 * An instance method called on a null reference throws NullPointerException
 * at the call, after its arguments are evaluated and before anything in its
 * body runs. Inlined, a callee that does not dereference this before its
 * first side effect needs a check of its own. jcopter's check was `dup;
 * ifnonnull; athrow`, which relies on `athrow` of null raising a
 * NullPointerException; on JOP it does not -- f_athrow matches a handler by
 * f_instanceof, which is 0 for null, so only a catch-all handler catches it.
 * So the general inliner refused every such callee (UdpIp's hot
 * UdpIpNet.loop, UdpIpLoopback.loop and getIpAddress among them) until its
 * check called JVMHelp.nullPoint(), which throws the NullPointerException
 * JOP's microcode and memory controller raise.
 *
 * Every check passes with the inliners off. Linked with the general inliner,
 * each callee below but Net.loopTwice is one it takes WITH that check (none
 * dereferences this first), and the answer must not change:
 * <ul>
 * <li>a null receiver throws before the body's first side effect, after the
 *     arguments' own side effects, and an assignment of the result does not
 *     happen;</li>
 * <li>the exception is a NullPointerException, caught as one, as a
 *     RuntimeException and as a Throwable; also when it passes out
 *     of the method holding the inlined call, through a handler that does
 *     not match and out of a synchronized method;</li>
 * <li>a receiver under a long and a reference argument, with a non-null
 *     receiver under a null or zero argument;</li>
 * <li>virtual, private (invokespecial) and interface callees, a static
 *     callee whose virtual call on its argument is inlined in turn, and a
 *     method that calls on this, which needs no check of its own;</li>
 * <li>nested: a checked callee inside a checked callee's inlined body, the
 *     inner receiver null after the outer's first side effect -- with the
 *     outer callee whole when it is copied (its caller sorts first, here) and
 *     already holding its inner check (ZLate sorts after its callees);</li>
 * <li>an empty callee, the void call the last instruction its try range
 *     covers, and calls in a loop that meets a null on its third pass.</li>
 * </ul>
 * A probe returns OK, LATE (a NullPointerException, but after a side effect
 * the call would not have had), NO_THROW, or ESCAPED: something no typed
 * handler caught. On JOP a thrown null is that, caught by the probe's
 * catch-all `finally`, which keeps one failure from ending the whole suite.
 */
public class NullCheckInlineTest extends TestCase {

	public String toString() {
		return "NullCheckInlineTest";
	}

	static final int OK = 0;
	static final int LATE = 1;
	static final int NO_THROW = 2;
	static final int ESCAPED = 3;

	static int effects;
	static int sinkI;

	static int effect() {
		return ++effects;
	}

	static long longArg() {
		effects++;
		return 7L;
	}

	// ---- the callees: none dereferences this before its first side effect ----

	/** UdpIpNet.loop's shape: virtual, calls a static before it touches this. */
	static class Net {
		int polls;

		void loop() {
			if (effect() > 0) polls++;
		}

		/** Never touches this. */
		int stamp() {
			return effect();
		}

		/** Calls on this: no check of its own; the inner calls' checks throw. */
		void loopTwice() {
			loop();
			loop();
		}
	}

	/** UdpIpUdpHandler.loop's shape: an empty virtual method. */
	static class Idle {
		void loop() {
		}
	}

	/** The receiver under a long and a reference argument. */
	static class Taker {
		long sum;

		void take(long v, Object o) {
			effect();
			if (o != null) sum += v;
		}
	}

	/** A value: its assignment must not happen. */
	static class Calc {
		int base = 10;

		int next(int d) {
			int e = effect();
			return base + d + e;
		}
	}

	/** invokespecial: a private method on ANOTHER instance of its class. */
	static class Secret {
		int v = 4;

		private int peek() {
			effect();
			return v;
		}

		static int peekNull(Secret s) {
			int r = ESCAPED;
			effects = 0;
			try {
				sinkI = s.peek();
				r = NO_THROW;
			} catch (NullPointerException e) {
				r = effects == 0 ? OK : LATE;
			} finally {
				return r;
			}
		}
	}

	interface Pump {
		int pump();
	}

	/** invokeinterface, one implementation. */
	static class OnlyPump implements Pump {
		public int pump() {
			return effect();
		}
	}

	/** Nested: a checked callee inside a checked callee. */
	static class Outer {
		int runs;

		void run(Net inner) {
			effect();
			inner.loop();
			effect();
			runs++;
		}
	}

	/** Virtual, never touches this; its static callee's virtual call on n is inlined too. */
	static class Chain {
		void pass(Net n) {
			touch(n);
		}
	}

	static void touch(Net n) {
		n.loop();
	}

	/** Static: no check of its own; the virtual call on its argument needs one. */
	static int relay(Net n) {
		return n.stamp();
	}

	/** Small enough to be inlined again once its own inner call is: see ZLate. */
	static class Shell {
		void go(Idle i) {
			effect();
			i.loop();
		}
	}

	/**
	 * Sorts after Shell and Idle, so the inliner reaches it after them:
	 * Shell.go is copied here already holding Idle.loop's inlined check.
	 */
	static class ZLate {
		static int goNull(Shell s, Idle i, int want) {
			int r = ESCAPED;
			effects = 0;
			try {
				s.go(i);
				r = NO_THROW;
			} catch (NullPointerException e) {
				r = effects == want ? OK : LATE;
			} finally {
				return r;
			}
		}
	}

	// ---- the probes ----

	static int loopNull(Net n) {
		int r = ESCAPED;
		effects = 0;
		try {
			n.loop();
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = e != null && effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	/** The arguments' side effect happens, the body's does not. */
	static int takeNull(Taker t) {
		int r = ESCAPED;
		effects = 0;
		try {
			t.take(longArg(), "x");
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 1 ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int nextNull(Calc c) {
		int r = ESCAPED;
		int got = -5;
		effects = 0;
		try {
			got = c.next(1);
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 && got == -5 ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int pumpNull(Pump p) {
		int r = ESCAPED;
		effects = 0;
		try {
			sinkI = p.pump();
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int runNull(Outer o, Net inner, int want) {
		int r = ESCAPED;
		effects = 0;
		try {
			o.run(inner);
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == want ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int passNull(Chain c, Net n) {
		int r = ESCAPED;
		effects = 0;
		try {
			c.pass(n);
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int relayNull() {
		int r = ESCAPED;
		effects = 0;
		try {
			sinkI = relay(null);
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int loopTwiceNull(Net n) {
		int r = ESCAPED;
		effects = 0;
		try {
			n.loopTwice();
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	/** Which call throws: c.next's argument is n.stamp(), evaluated first. */
	static int argFirst(Calc c, Net n, int want) {
		int r = ESCAPED;
		effects = 0;
		try {
			sinkI = c.next(n.stamp());
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == want ? OK : LATE;
		} finally {
			return r;
		}
	}

	static int idleNull(Idle i) {
		int r = ESCAPED;
		try {
			r = idleRangeEnd(i);
		} finally {
			return r;
		}
	}

	/** The void call is the last instruction its try range covers. */
	static int idleRangeEnd(Idle i) {
		try {
			i.loop();
		} catch (NullPointerException e) {
			return OK;
		}
		return NO_THROW;
	}

	/**
	 * Caught as each of its supertypes: 1 + 2 + 4 + 8. (As an Exception since
	 * 2026-12-25: JOP's RuntimeException extended Throwable until then, and a
	 * `catch (Exception e)` missed the microcode's NullPointerException too;
	 * status item 218.)
	 */
	static int catchKinds(Net n) {
		int r = 0;
		try {
			try {
				n.loop();
			} catch (NullPointerException e) {
				if (e != null) r |= 1;
			}
			try {
				n.loop();
			} catch (RuntimeException e) {
				if (e instanceof NullPointerException) r |= 2;
			}
			try {
				n.loop();
			} catch (Throwable t) {
				if (t instanceof NullPointerException) r |= 4;
			}
			try {
				n.loop();
			} catch (Exception e) {
				Throwable t = e;
				if (t instanceof NullPointerException) r |= 8;
			}
		} finally {
			return r;
		}
	}

	/** The check's exception passes out through a handler that does not match. */
	static void loopPassing(Net n) {
		try {
			n.loop();
		} catch (ArithmeticException e) {
			effects = -100;
		}
	}

	/** ... and out of a synchronized method, which releases its lock. */
	static class Locked {
		synchronized void loop(Net n) {
			n.loop();
		}
	}

	static int passingNull(boolean locked) {
		int r = ESCAPED;
		effects = 0;
		try {
			if (locked) new Locked().loop(null);
			else loopPassing(null);
			r = NO_THROW;
		} catch (NullPointerException e) {
			r = effects == 0 ? OK : LATE;
		} finally {
			return r;
		}
	}

	/** UdpIp's shape: the call in a loop, a null on the third pass. */
	static int loopUntilNull(Net[] nets) {
		int i = 0;
		int r = -1;
		effects = 0;
		try {
			for (i = 0; i < nets.length; i++) nets[i].loop();
		} catch (NullPointerException e) {
			r = i * 100 + effects;
		} finally {
			return r;
		}
	}

	static boolean check(String tag, boolean b) {
		if (!b) System.out.print(tag);
		return b;
	}

	public boolean test() {
		boolean ok = true;

		// Non-null receivers: the check lets them through.
		Net net = new Net();
		effects = 0;
		net.loop();
		ok &= check(" n1", net.polls == 1 && effects == 1 && net.stamp() == 2);
		net.loopTwice();
		ok &= check(" n2", net.polls == 3 && effects == 4);
		new Idle().loop();
		Taker t = new Taker();
		t.take(0L, null);
		t.take(5L, "x");
		ok &= check(" n3", t.sum == 5L && effects == 6);
		Calc c = new Calc();
		ok &= check(" n4", c.next(1) == 18 && effects == 7);
		Pump p = new OnlyPump();
		ok &= check(" n5", p.pump() == 8 && relay(net) == 9);
		Outer o = new Outer();
		o.run(net);
		ok &= check(" n6", o.runs == 1 && net.polls == 4 && effects == 12);
		new Chain().pass(net);
		ok &= check(" n7", net.polls == 5 && effects == 13);

		// Null receivers.
		ok &= check(" A", loopNull(null) == OK);
		ok &= check(" B", takeNull(null) == OK);
		ok &= check(" C", nextNull(null) == OK);
		ok &= check(" D", Secret.peekNull(null) == OK);
		ok &= check(" E", pumpNull(null) == OK);
		ok &= check(" F", runNull(null, net, 0) == OK);
		ok &= check(" G", runNull(o, null, 1) == OK && o.runs == 1);
		ok &= check(" H", passNull(null, net) == OK && passNull(new Chain(), null) == OK);
		ok &= check(" I", relayNull() == OK);
		ok &= check(" J", loopTwiceNull(null) == OK);
		ok &= check(" K", argFirst(null, null, 0) == OK && argFirst(null, net, 1) == OK
				&& argFirst(c, net, 2) == NO_THROW);
		ok &= check(" L", idleNull(null) == OK && idleNull(new Idle()) == NO_THROW);
		ok &= check(" M", catchKinds(null) == 15);
		ok &= check(" N", passingNull(false) == OK && passingNull(true) == OK);
		Net[] nets = { new Net(), new Net(), null, new Net() };
		ok &= check(" O", loopUntilNull(nets) == 202 && nets[1].polls == 1 && nets[3].polls == 0);
		ok &= check(" P", ZLate.goNull(null, new Idle(), 0) == OK
				&& ZLate.goNull(new Shell(), null, 1) == OK
				&& ZLate.goNull(new Shell(), new Idle(), 1) == NO_THROW);
		ok &= check(" Q", net.polls == 5);

		return ok;
	}
}
