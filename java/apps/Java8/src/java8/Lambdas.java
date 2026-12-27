// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;
import java.util.function.IntBinaryOperator;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;

/**
 * Lambdas and method references (status item 224, step 5.3). javac leaves the making of
 * their objects to the machine (invokedynamic); JOP's linker writes a class for each.
 */
public class Lambdas {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	interface Op {
		int of(int a, int b);
	}

	interface Shape {
		double area();

		default Shape twice() {
			return () -> 2 * area();
		}

		static Shape square(double side) {
			return () -> side * side;
		}
	}

	/** Every kind of value at once, captured and passed. */
	interface Many {
		String of(byte b, short s, char c, int i, long l, float f, double d, boolean z, Object o, int[] a);
	}

	interface Thrower<E extends Exception> {
		void run() throws E;
	}

	interface TakesAny<T> {
		int size(T t);
	}

	interface TakesText {
		int size(String s);
	}

	/** One method in two forms, size(Object) and size(String): the lambda has to be both. */
	interface TakesBoth extends TakesAny<String>, TakesText {
	}

	/** One that gives its inherited method a type of its own: javac writes the bridge. */
	interface Texts extends Function<String, Integer> {
		Integer apply(String s);
	}

	interface Marker {
	}

	private int field = 3;
	private static int counter;

	Lambdas() {
	}

	Lambdas(int field) {
		this.field = field;
	}

	private IntUnaryOperator addField() {
		return x -> x + field;
	}

	private Supplier<IntUnaryOperator> nested(int k) {
		return () -> x -> x * k + field;
	}

	private int minus(int x) {
		return field - x;
	}

	private static int twice(int x) {
		return 2 * x;
	}

	private static long wide(int x) {
		return 1L << x;
	}

	static class Base {
		String name() {
			return "base";
		}
	}

	static class Derived extends Base {
		String name() {
			return "derived";
		}

		Supplier<String> above() {
			return super::name;
		}

		Supplier<String> own() {
			return this::name;
		}
	}

	private static <T, R> List<R> map(List<T> in, Function<? super T, ? extends R> f) {
		List<R> out = new ArrayList<R>();
		for (T t : in) out.add(f.apply(t));
		return out;
	}

	private static <T> T fold(List<T> in, T first, BinaryOperator<T> f) {
		for (T t : in) first = f.apply(first, t);
		return first;
	}

	private static String caught(Runnable r) {
		try {
			r.run();
			return "nothing";
		} catch (RuntimeException e) {
			return e.getClass().getName();
		}
	}

	/** Made while the class is being initialised. */
	private static final IntUnaryOperator EARLY = x -> x - 1;

	enum Rule {
		PLUS((a, b) -> a + b), TIMES((a, b) -> a * b);

		final Op op;

		Rule(Op op) {
			this.op = op;
		}
	}

	// In parts, for a method on JOP can have 31 words of local variables.
	public static void main(String[] args) throws Exception {
		captures(args.length + 5);
		references(args.length + 5);
		functions();
		places(args.length + 5);
		exceptions(args.length);
	}

	private static void captures(int k) {
		Op add = (a, b) -> a + b;
		p("no capture", add.of(2, 3));
		Op scaled = (a, b) -> k * (a - b);
		p("a captured int", scaled.of(9, 2));
		String text = "t" + k;
		long big = 1L << 40;
		double half = k / 2.0;
		Supplier<String> all = () -> text + big + half + k;
		p("captured, of every size", all.get());
		p("this, captured", new Lambdas().addField().applyAsInt(4));
		p("a lambda in a lambda", new Lambdas(7).nested(10).get().applyAsInt(2));
		Many many = (b, s, c, i, l, f, d, z, o, a) -> b + "," + s + c + i + l + f + d + z + o + a.length + k;
		p("many arguments", many.of((byte) -1, (short) 2, 'c', 4, 5L, 6.5f, 7.25, true, "o", new int[8]));
	}

	private static void references(int k) {
		IntUnaryOperator stat = Lambdas::twice;
		Lambdas seven = new Lambdas(7);
		IntUnaryOperator bound = seven::minus;
		ToIntFunction<String> unbound = String::length;
		Function<String, Integer> boxed = String::length;
		IntFunction<Lambdas> make = Lambdas::new;
		Supplier<List<String>> list = ArrayList::new;
		IntFunction<int[]> array = int[]::new;
		p("references", stat.applyAsInt(4) + " " + bound.applyAsInt(2) + " " + unbound.applyAsInt("four") + " " + boxed.apply("three")
			+ " " + make.apply(9).field + " " + list.get().size() + " " + array.apply(3).length);
		p("super and this", new Derived().above().get() + " " + new Derived().own().get());
		Comparator<String> byText = String::compareTo;
		p("an interface's method", byText.compare("a", "c") + " " + byText.reversed().compare("a", "c"));

		IntFunction<Object> boxes = x -> x;
		Function<Integer, Integer> through = Lambdas::twice;
		Function<Integer, Long> widened = Lambdas::wide;
		ToLongFunction<Integer> longer = Lambdas::twice;
		BiFunction<Integer, Integer, Integer> sum = Integer::sum;
		DoubleUnaryOperator root = Math::sqrt;
		LongSupplier later = () -> k;
		p("boxed and not", boxes.apply(5) + " " + through.apply(6) + " " + widened.apply(33) + " " + longer.applyAsLong(7) + " " + sum.apply(8, 9)
			+ " " + root.applyAsDouble(6.25) + " " + later.getAsLong());
		Consumer<List<String>> ignored = l -> l.add("x");
		List<String> names = new ArrayList<String>();
		ignored.andThen(l -> l.add("y")).accept(names);
		Consumer<String> dropped = names::add;
		dropped.accept("z");
		p("a result nobody wants", names);
	}

	private static void functions() {
		Function<Integer, Integer> inc = x -> x + 1, dbl = x -> x * 2;
		p("composed", inc.andThen(dbl).apply(5) + " " + inc.compose(dbl).apply(5) + " " + Function.<Integer>identity().apply(5)
			+ " " + UnaryOperator.<String>identity().apply("same"));
		Predicate<String> empty = String::isEmpty;
		IntPredicate odd = x -> (x & 1) == 1;
		p("predicates", empty.test("") + " " + empty.negate().test("") + " " + empty.or(s -> s.length() > 3).test("four")
			+ " " + odd.and(x -> x > 4).test(3) + " " + Predicate.isEqual("a").test("a"));
		List<Integer> numbers = new ArrayList<Integer>();
		for (int i = 1; i <= 5; ++i) numbers.add(i);
		p("mapped and folded", map(numbers, x -> x * x) + " " + fold(map(numbers, x -> x * x), 0, Integer::sum) + " " + fold(numbers, 0, BinaryOperator.maxBy(Comparator.naturalOrder())));
		List<String> words = new ArrayList<String>();
		Collections.addAll(words, "pear", "fig", "banana", "kiwi");
		Collections.sort(words, (a, b) -> a.length() - b.length());
		p("sorted by length", words);
	}

	private static void places(int k) {
		p("in a default method", Shape.square(1.5).twice().twice().area());
		p("in an enum", Rule.PLUS.op.of(3, 4) + " " + Rule.TIMES.op.of(3, 4));
		p("in an initialiser", EARLY.applyAsInt(1));
		Texts texts = s -> s.length();
		Function<String, Integer> plain = texts;
		p("through a bridge", texts.apply("ab") + " " + plain.apply("abc"));
		TakesBoth both = s -> s.length();
		TakesAny<String> asAny = both;
		TakesText asText = both;
		p("two forms of one method", asAny.size("four") + " " + asText.size("fifth"));
		Runnable marked = (Runnable & Marker) () -> counter++;
		marked.run();
		marked.run();
		p("a second interface", (marked instanceof Marker) + " " + counter);
		int[] cell = { 0 };
		Runnable step = () -> cell[0] += k;
		for (int i = 0; i < 3; ++i) step.run();
		p("a captured array", cell[0]);
		Op[] table = { Math::max, Math::min, (a, b) -> a % b, Integer::compare };
		StringBuilder s = new StringBuilder();
		for (Op op : table) s.append(op.of(17, 5)).append(' ');
		p("in a table", s);
		IntBinaryOperator[] made = new IntBinaryOperator[3];
		for (int i = 0; i < made.length; ++i) {
			int n = i;
			made[i] = (a, b) -> a * n + b;
		}
		p("made in a loop", made[0].applyAsInt(5, 1) + " " + made[1].applyAsInt(5, 1) + " " + made[2].applyAsInt(5, 1));
	}

	private static void exceptions(int n) {
		p("exceptions", caught(() -> { throw new IllegalStateException(); }) + " " + caught(() -> {
			Object o = "s";
			p("not reached", (Integer) o);
		}));
		try {
			Thrower<java.io.IOException> t = () -> { throw new java.io.IOException("checked"); };
			t.run();
		} catch (java.io.IOException e) {
			p("a checked one", e.getMessage());
		}
		Lambdas none = n > 5 ? new Lambdas() : null;
		String nulls = "";
		try { IntUnaryOperator o = none::minus; nulls = "made " + o; } catch (NullPointerException e) { nulls += "bound to null, "; }
		try { Function<String, Integer> f = String::length; f.apply(null); } catch (NullPointerException e) { nulls += "called on null, "; }
		Function<Integer, Integer> through = Lambdas::twice;
		try { through.apply(null); } catch (NullPointerException e) { nulls += "unboxed null"; }
		p("null", nulls);
		Function<String, Integer> boxed = String::length;
		Function<Object, String> wrong = (Function<Object, String>) (Function<?, ?>) boxed;
		try { wrong.apply(Integer.valueOf(1)); } catch (ClassCastException e) { p("of the wrong type", "refused"); }
		Op add = (a, b) -> a + b, scaled = (a, b) -> n * a;
		synchronized (add) {
			p("as an object", add.equals(add) + " " + add.equals(scaled) + " " + (add.hashCode() == add.hashCode()));
		}
		Runnable kept = (Runnable & java.io.Serializable) () -> System.out.println("of two types");
		kept.run();
		p("which it is", (kept instanceof java.io.Serializable) + " " + ((Object) add instanceof java.io.Serializable) + " " + Comparator.comparing(String::length).compare("a", "bb"));
	}
}
