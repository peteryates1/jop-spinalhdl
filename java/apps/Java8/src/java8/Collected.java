// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.util.*;

/**
 * The collections (status item 224, step 5.4). The order a hash table is read in is part
 * of what is compared: Java 8 mixes a hash in another way than Java 6 did.
 */
public class Collected {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	private static String caught(Runnable r) {
		try {
			r.run();
			return "nothing";
		} catch (RuntimeException e) {
			return e.getClass().getSimpleName();
		}
	}

	enum Day { MON, TUE, WED, THU { int more() { return 1; } }, FRI; int more() { return 0; } }

	/** All of one hash, so that a bin of them becomes a tree. */
	static class Same implements Comparable<Same> {
		final int v;

		Same(int v) {
			this.v = v;
		}

		public int hashCode() {
			return 42;
		}

		public boolean equals(Object o) {
			return o instanceof Same && ((Same) o).v == v;
		}

		public int compareTo(Same o) {
			return Integer.compare(v, o.v);
		}

		public String toString() {
			return "s" + v;
		}
	}

	private static void hashed() {
		Map<String, Integer> m = new HashMap<>();
		for (String w : "the quick brown fox jumps over the lazy dog and runs away from the angry bear".split(" ")) m.merge(w, 1, Integer::sum);
		p("words", m);
		p("keys", m.keySet() + " " + m.values());
		p("changed", m.put("fox", 9) + " " + m.putIfAbsent("cat", 3) + " " + m.putIfAbsent("cat", 4) + " " + m.remove("dog") + " " + m.remove("dog") + " " + m.getOrDefault("dog", -1)
			+ " " + m.computeIfAbsent("new", String::length) + " " + m.computeIfPresent("new", (k, v) -> null) + " " + m.compute("fox", (k, v) -> v + 1) + " " + m.replace("cat", 5)
			+ " " + m.remove("cat", 3) + " " + m.replace("cat", 5, 6) + " " + m.containsKey("cat") + m.containsValue(6));
		m.replaceAll((k, v) -> v * k.length());
		m.keySet().removeIf(k -> k.length() == 3);
		p("left", m + " " + m.size() + " " + m.hashCode() + " " + m.equals(new TreeMap<>(m)));
		m.entrySet().iterator().next().setValue(100);
		p("through an entry", m);
		StringBuilder all = new StringBuilder();
		m.forEach((k, v) -> all.append(k.charAt(0)).append(v));
		p("for each", all);
		Map<Integer, String> many = new HashMap<>();
		for (int i = 0; i < 100; ++i) many.put(i * 7919 % 1000 - 300, "v" + i);
		p("many", many.keySet());
		p("a clone", ((HashMap<Integer, String>) many).clone().equals(many));
		Map<Same, Integer> same = new HashMap<>();
		for (int i = 0; i < 80; ++i) same.put(new Same(i * 37 % 80), i);
		for (int i = 0; i < 80; i += 3) same.remove(new Same(i));
		p("in one bin", same.size() + " " + same.get(new Same(40)) + " " + same.get(new Same(39)) + " " + same.get(new Same(200)) + " " + same);
		p("null", nulls());
		p("sets", new HashSet<>(Arrays.asList("b", "a", "c", "a", "zebra", "Ab")) + " " + new LinkedHashSet<>(Arrays.asList(3, 1, 2, 3)));
		Map<String, Integer> lru = new LinkedHashMap<String, Integer>(16, 0.75f, true) {
			protected boolean removeEldestEntry(Map.Entry<String, Integer> e) {
				return size() > 3;
			}
		};
		for (String s : "a b c a d a e".split(" ")) if (lru.get(s) == null) lru.put(s, s.hashCode());
		p("the last three", lru);
		Hashtable<String, Integer> t = new Hashtable<>();
		for (String s : "one two three four".split(" ")) t.put(s, s.length());
		p("a Hashtable", t + " " + Collections.list(t.keys()) + " " + caught(() -> t.put("x", null)));
		Map<String, Integer> identity = new IdentityHashMap<>();
		identity.put(new String("k"), 1);
		identity.put(new String("k"), 2);
		p("by identity", identity.size());
	}

	private static String nulls() {
		Map<String, String> m = new HashMap<>();
		m.put(null, null);
		return m + " " + m.containsKey(null) + " " + m.get(null) + " " + caught(() -> new TreeMap<String, String>().put(null, "")) + " " + caught(() -> new ArrayDeque<String>().add(null));
	}

	private static void sorted() {
		TreeMap<String, Integer> m = new TreeMap<>();
		for (String s : "delta alpha echo bravo charlie golf foxtrot".split(" ")) m.put(s, s.length());
		p("a tree", m + " " + m.firstKey() + " " + m.lastEntry() + " " + m.floorKey("c") + " " + m.ceilingKey("c") + " " + m.higherKey("echo") + " " + m.lowerEntry("alpha"));
		p("parts of it", m.headMap("charlie") + " " + m.tailMap("echo", false) + " " + m.subMap("b", true, "e", true).descendingMap() + " " + m.descendingKeySet());
		p("taken", m.pollFirstEntry() + " " + m.pollLastEntry() + " " + m.remove("echo") + " " + m);
		p("outside its part", caught(() -> m.headMap("c").put("x", 1)));
		TreeSet<Integer> s = new TreeSet<>(Comparator.reverseOrder());
		Random r = new Random(1);
		for (int i = 0; i < 200; ++i) if (r.nextInt(3) > 0) s.add(r.nextInt(60)); else s.remove(r.nextInt(60));
		p("a set", s + " " + s.first() + " " + s.headSet(40).size() + " " + s.pollFirst() + " " + s.higher(30));
		PriorityQueue<String> q = new PriorityQueue<>((a, b) -> a.length() == b.length() ? a.compareTo(b) : a.length() - b.length());
		Collections.addAll(q, "ccc", "a", "bb", "dddd", "b", "aa");
		StringBuilder all = new StringBuilder(q.toString());
		while (!q.isEmpty()) all.append(' ').append(q.poll());
		p("a queue", all);
	}

	private static void lists() {
		List<Integer> l = new ArrayList<>(Arrays.asList(5, 3, 8, 1, 9, 2));
		l.add(2, 7);
		l.remove(Integer.valueOf(8));
		l.remove(0);
		l.addAll(1, Arrays.asList(4, 4));
		p("a list", l + " " + l.indexOf(4) + " " + l.lastIndexOf(4) + " " + l.contains(5) + " " + l.subList(1, 4) + " " + l.hashCode());
		l.sort(null);
		p("sorted", l + " " + Collections.binarySearch(l, 7) + " " + Collections.binarySearch(l, 6) + " " + Collections.max(l) + " " + Collections.frequency(l, 4));
		l.replaceAll(x -> x * x);
		l.removeIf(x -> x % 2 == 0);
		l.subList(0, 2).clear();
		p("less", l);
		List<Integer> shuffled = new ArrayList<>();
		for (int i = 0; i < 12; ++i) shuffled.add(i);
		Collections.shuffle(shuffled, new Random(42));
		p("shuffled", shuffled);
		Collections.rotate(shuffled, 3);
		Collections.swap(shuffled, 0, 11);
		Collections.reverse(shuffled);
		p("turned", shuffled);
		p("changed while read", caught(() -> { for (Integer i : shuffled) shuffled.remove(i); }) + " " + caught(() -> Collections.unmodifiableList(l).add(1)) + " "
			+ caught(() -> Arrays.asList(1, 2).add(3)) + " " + caught(() -> l.get(99)) + " " + caught(() -> new ArrayList<Integer>().iterator().next()));
		LinkedList<String> k = new LinkedList<>(Arrays.asList("b", "c"));
		k.addFirst("a");
		k.addLast("d");
		ListIterator<String> it = k.listIterator(2);
		it.next();
		it.set("C");
		it.add("+");
		p("linked", k + " " + it.previousIndex() + " " + k.pollFirst() + k.pollLast() + " " + k.peek() + " " + k.indexOf("C"));
		ArrayDeque<Integer> d = new ArrayDeque<>();
		for (int i = 0; i < 20; ++i) if (i % 3 == 0) d.push(i); else d.addLast(i);
		p("a deque", d + " " + d.pop() + " " + d.pollLast() + " " + d.size());
		String[] a = k.toArray(new String[0]);
		p("to an array", Arrays.toString(a) + " " + k.toArray(new Object[5]).length + " " + caught(() -> k.toArray(new Integer[0])) + " " + caught(() -> System.arraycopy(new Object[] { "x" }, 0, new Integer[1], 0, 1))
			+ " " + caught(() -> System.arraycopy(new int[1], 0, new long[1], 0, 1)));
		List<Object> any = new ArrayList<>(Arrays.asList("text"));
		any.set(0, 1);
		p("of any kind", any + " " + caught(() -> Arrays.<Object>asList((Object[]) new String[1]).set(0, 1)));
		Vector<Integer> v = new Vector<>(l);
		Stack<Integer> st = new Stack<>();
		st.push(1);
		st.push(2);
		p("old ones", v.elementAt(0) + " " + st.pop() + st.peek() + " " + st.search(1) + " " + caught(() -> { st.pop(); st.pop(); }));
		p("made", Collections.nCopies(3, "x") + " " + Collections.singletonMap(1, 2) + " " + Collections.emptyList() + " " + Collections.disjoint(l, shuffled));
	}

	private static void enums() {
		EnumMap<Day, String> m = new EnumMap<>(Day.class);
		m.put(Day.THU, "t");
		m.put(Day.MON, "m");
		p("by enum", m + " " + m.containsKey(Day.THU) + " " + m.get(Day.TUE) + " " + m.keySet());
		EnumSet<Day> s = EnumSet.range(Day.TUE, Day.THU);
		s.remove(Day.WED);
		p("a set of them", s + " " + EnumSet.complementOf(s) + " " + EnumSet.allOf(Day.class).size() + " " + s.contains(Day.THU) + " " + EnumSet.of(Day.FRI, Day.MON) + " " + EnumSet.noneOf(Day.class));
		BitSet b = new BitSet();
		b.set(1);
		b.set(5, 9);
		b.set(100);
		BitSet c = BitSet.valueOf(new long[] { 0xf0 });
		p("bits", b + " " + b.cardinality() + " " + b.length() + " " + b.nextClearBit(5) + " " + b.previousSetBit(99) + " " + b.intersects(c) + " " + Arrays.toString(b.toByteArray()));
		b.and(c);
		p("and", b + " " + BitSet.valueOf(new byte[] { 1, 0, -128, 0 }));
	}

	private static void arrays() {
		int[] a = { 5, 3, 9, -1, 7, 0, 12, 4, 4, -8 };
		Arrays.sort(a, 2, 8);
		p("part sorted", Arrays.toString(a));
		Arrays.sort(a);
		p("sorted", Arrays.toString(a) + " " + Arrays.binarySearch(a, 7) + " " + Arrays.binarySearch(a, 6) + " " + Arrays.hashCode(a));
		double[] d = { 1.5, Double.NaN, -0.0, 0.0, -2, Double.NEGATIVE_INFINITY };
		Arrays.sort(d);
		p("doubles", Arrays.toString(d) + " " + Arrays.equals(d, d.clone()));
		String[] s = "pear fig apple kiwi date plum lime".split(" ");
		Arrays.sort(s, Comparator.comparing(String::length));
		p("by length, else as it was", Arrays.asList(s));
		Random r = new Random(3);
		Integer[] many = new Integer[200];
		Arrays.setAll(many, i -> r.nextInt(50));
		Integer[] other = many.clone();
		Arrays.sort(many);
		Arrays.parallelSort(other, Collections.reverseOrder());
		boolean ok = true;
		for (int i = 0; i < 200; ++i) ok &= many[i].equals(other[199 - i]);
		p("both ways", ok + " " + many[0] + " " + many[100] + " " + many[199]);
		int[] sums = { 1, 2, 3, 4 };
		Arrays.parallelPrefix(sums, Integer::sum);
		p("sums", Arrays.toString(sums) + " " + Arrays.deepToString(new Object[] { new int[] { 1 }, new String[][] { { "a" }, null }, 'c' }) + " " + Arrays.deepEquals(new int[][] { { 1 } }, new int[][] { { 1 } }));
		int[] filled = new int[3];
		Arrays.fill(filled, 7);
		p("copied", Arrays.toString(Arrays.copyOf(filled, 5)) + " " + Arrays.toString(Arrays.copyOfRange(s, 5, 8)) + " " + Arrays.copyOf(s, 1).getClass().getSimpleName());
	}

	private static void optional() {
		Optional<String> o = Optional.of("here"), n = Optional.empty();
		p("optional", o + " " + n + " " + o.map(String::length) + " " + n.orElse("else") + " " + o.filter(s -> s.isEmpty()).isPresent() + " " + OptionalInt.of(3) + " "
			+ OptionalDouble.of(2.5) + " " + caught(n::get) + " " + Optional.ofNullable(null).equals(n) + " " + o.flatMap(s -> Optional.of(s + s)).get());
		Random r = new Random(99);
		p("random", r.nextInt() + " " + r.nextInt(100) + " " + r.nextLong() + " " + r.nextDouble() + " " + r.nextFloat() + " " + r.nextBoolean() + " " + r.nextGaussian() + " " + r.nextGaussian());
		p("objects", Objects.hash(1, "a", null) + " " + Objects.equals(null, null) + " " + Objects.toString(null, "none") + " " + caught(() -> Objects.requireNonNull(null)));
		StringBuilder all = new StringBuilder();
		Spliterator<Integer> right = Arrays.asList(1, 2, 3, 4, 5).spliterator(), left = right.trySplit();
		left.forEachRemaining(all::append);
		all.append('|');
		right.forEachRemaining(all::append);
		p("split in two", all);
	}

	public static void main(String[] args) {
		hashed();
		sorted();
		lists();
		enums();
		arrays();
		optional();
	}
}
