// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * JUnit 5's tests, run on JOP (status item 244). JOP has no reflection, so the tests are found
 * here, in their compiled classes, and a program is written that calls them:
 * com.jopdesign.test.Run, on JOP, says what became of each.
 *
 * ONE THAT NEVER COMES BACK does not hide the rest: it is given up after a while, and the
 * others are run without it, in a program of their own. So is one that ends JOP.
 */
final class Tests {

	private static final String API = "org.junit.jupiter.api.";

	/** A mistake in the tests, told in one line. */
	static final class Wrong extends Exception {
		private static final long serialVersionUID = 1;

		Wrong(String what) {
			super(what);
		}
	}

	/** One test, or what is around those of a class, whose method is "". */
	static final class Test {
		final int id;
		final Class<?> of;
		final String method, shown;
		private final int repetition;
		String result, text = "";
		/** Class.method(File.java:line), from where it was thrown on. */
		List<String> trace = new ArrayList<>();
		/** What it was caused by, and what else was thrown. */
		List<String> also = new ArrayList<>();
		long us;

		private Test(int id, Class<?> of, String method, String shown, int repetition) {
			this.id = id;
			this.of = of;
			this.method = method;
			this.shown = shown;
			this.repetition = repetition;
		}

		boolean bad() {
			return "failed".equals(result) || "error".equals(result);
		}
	}

	/** A class with tests. */
	private final class Group {
		final int id = next++;
		final Class<?> of;
		final Group outer;
		final List<Method> beforeAll, afterAll, before = new ArrayList<>(), after = new ArrayList<>();
		final List<Test> tests = new ArrayList<>();
		final List<Group> nested = new ArrayList<>();
		final Test itself;

		Group(Class<?> of, Group outer) throws Wrong, IOException {
			this.of = of;
			this.outer = outer;
			itself = new Test(id, of, "", of.getName(), 0);
			groups.put(id, itself);
			beforeAll = with("BeforeAll", of);
			afterAll = with("AfterAll", of);
			for (List<Method> all : List.of(beforeAll, afterAll)) {
				for (Method m : all) if (!Modifier.isStatic(m.getModifiers())) throw new Wrong(named(m) + ": what is before or after all is a static method");
			}
			// Around an inner class's test is also what is around the outer one's.
			if (outer != null) before.addAll(outer.before);
			before.addAll(with("BeforeEach", of));
			after.addAll(with("AfterEach", of));
			if (outer != null) after.addAll(outer.after);
			String off = disabled(of);
			for (Method m : methods(of)) {
				boolean test = has(m, "Test"), repeated = has(m, "RepeatedTest");
				if (!test && !repeated) continue;
				if (m.getParameterCount() > 0) throw new Wrong(named(m) + " has parameters, and jop test has nothing to give it");
				if (Modifier.isPrivate(m.getModifiers()) || Modifier.isStatic(m.getModifiers())) throw new Wrong(named(m) + ": a test is neither private nor static");
				int times = repeated ? (Integer) value(m, "RepeatedTest") : 1;
				Object name = value(m, "DisplayName");
				for (int i = 1; i <= times; ++i) {
					Test t = new Test(next++, of, m.getName(), repeated ? "repetition " + i + " of " + times : name != null ? name.toString() : m.getName() + "()", i);
					String why = off != null ? off : disabled(m);
					if (why != null) {
						t.result = "skipped";
						t.text = why;
					}
					tests.add(t);
				}
			}
			if (off != null) {
				itself.result = "skipped";
				itself.text = off;
				tests.clear();
				return;
			}
			for (Class<?> c : of.getDeclaredClasses()) if (annotated(c.getAnnotations(), "Nested") != null) nested.add(new Group(c, this));
		}

		Stream<Test> every() {
			return Stream.concat(tests.stream(), nested.stream().flatMap(Group::every));
		}

		private List<Method> with(String annotation, Class<?> c) throws IOException {
			List<Method> all = new ArrayList<>();
			for (Method m : methods(c)) if (has(m, annotation)) all.add(m);
			return all;
		}
	}

	private int next = 1;
	private final Map<Integer, Test> groups = new LinkedHashMap<>(), tests = new LinkedHashMap<>();
	private final List<Group> all = new ArrayList<>();
	private final URLClassLoader loader;

	/** All tests in the classes of this folder, which were compiled with these libraries. */
	Tests(Path classes, List<Path> libraries, List<String> only) throws IOException, Wrong {
		List<URL> urls = new ArrayList<>(List.of(classes.toUri().toURL()));
		for (Path p : libraries) urls.add(p.toUri().toURL());
		// Loaded to be looked at, and never initialised: java.lang is this computer's here.
		loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
		List<String> names;
		try (Stream<Path> files = Files.walk(classes)) {
			names = files.filter(f -> f.toString().endsWith(".class")).map(f -> classes.relativize(f).toString().replace(".class", "").replace('/', '.').replace('\\', '.')).sorted().toList();
		}
		for (String name : names) {
			if (!only.isEmpty() && only.stream().noneMatch(o -> name.equals(o) || name.startsWith(o + "$") || name.endsWith("." + o) || name.contains("." + o + "$"))) continue;
			Class<?> c;
			try {
				c = Class.forName(name, false, loader);
				if (!isTests(c)) continue;
				all.add(new Group(c, null));
			} catch (LinkageError | ClassNotFoundException e) {
				throw new Wrong(name + " cannot be looked at: " + e);
			}
		}
		for (Group g : all) g.every().forEach(t -> tests.put(t.id, t));
	}

	/** Each test, and each class about which there is something to say. */
	List<Test> results() {
		List<Test> r = new ArrayList<>();
		for (Group g : all) add(g, r);
		return r;
	}

	private static void add(Group g, List<Test> r) {
		if (g.itself.result != null) r.add(g.itself);
		for (Test t : g.tests) if (t.result != null && !t.result.equals(LEFT)) r.add(t);
		for (Group n : g.nested) add(n, r);
	}

	List<Test> todo() {
		return tests.values().stream().filter(t -> t.result == null).toList();
	}

	boolean any() {
		return !all.isEmpty();
	}

	// ---- looking at the classes ----

	private static boolean isTests(Class<?> c) throws IOException {
		int m = c.getModifiers();
		if (c.isInterface() || c.isAnonymousClass() || c.isLocalClass() || Modifier.isAbstract(m) || Modifier.isPrivate(m)) return false;
		if (c.isMemberClass() && !Modifier.isStatic(m)) return false;
		for (Method t : methods(c)) if (has(t, "Test") || has(t, "RepeatedTest")) return true;
		for (Class<?> n : c.getDeclaredClasses()) if (annotated(n.getAnnotations(), "Nested") != null) return true;
		return false;
	}

	/** Its own and what it inherits, those of the class above first; one that is overridden is not there. */
	private static List<Method> methods(Class<?> c) throws IOException {
		if (c == null || c == Object.class) return List.of();
		List<Method> r = new ArrayList<>(), own = new ArrayList<>();
		for (Method m : c.getDeclaredMethods()) if (!m.isSynthetic() && !m.isBridge()) own.add(m);
		// As they are written, which reflection does not promise.
		List<String> order = order(c);
		own.sort(java.util.Comparator.comparingInt(m -> order.indexOf(m.getName())));
		for (Method m : methods(c.getSuperclass())) {
			if (own.stream().noneMatch(o -> o.getName().equals(m.getName()) && Arrays.equals(o.getParameterTypes(), m.getParameterTypes()))) r.add(m);
		}
		r.addAll(own);
		return r;
	}

	/** The names of its methods, in the order of the class file, which is the source's. */
	private static List<String> order(Class<?> c) throws IOException {
		List<String> names = new ArrayList<>();
		try (InputStream file = c.getClassLoader().getResourceAsStream(c.getName().replace('.', '/') + ".class"); DataInputStream in = new DataInputStream(file)) {
			in.readLong();
			String[] text = new String[in.readUnsignedShort()];
			for (int i = 1; i < text.length; ++i) {
				int tag = in.readUnsignedByte();
				switch (tag) {
				case 1 -> text[i] = in.readUTF();
				case 7, 8, 16, 19, 20 -> in.readUnsignedShort();
				case 15 -> in.skipNBytes(3);
				case 5, 6 -> {
					in.readLong();
					++i;
				}
				default -> in.readInt();
				}
			}
			in.skipNBytes(6);
			in.skipNBytes(2L * in.readUnsignedShort());
			for (int part = 0; part < 2; ++part) {
				for (int n = in.readUnsignedShort(); n > 0; --n) {
					in.readUnsignedShort();
					String name = text[in.readUnsignedShort()];
					in.readUnsignedShort();
					for (int a = in.readUnsignedShort(); a > 0; --a) {
						in.readUnsignedShort();
						in.skipNBytes(in.readInt() & 0xffffffffL);
					}
					if (part == 1) names.add(name);
				}
			}
		}
		return names;
	}

	private static Annotation annotated(Annotation[] all, String name) {
		for (Annotation a : all) if (a.annotationType().getName().equals(API + name)) return a;
		return null;
	}

	private static boolean has(Method m, String name) {
		return annotated(m.getAnnotations(), name) != null;
	}

	private static Object value(Method m, String name) {
		return value(annotated(m.getAnnotations(), name));
	}

	private static Object value(Annotation a) {
		if (a == null) return null;
		try {
			Method v = a.annotationType().getMethod("value");
			return v.invoke(a);
		} catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String disabled(Method m) {
		return why(value(m, "Disabled"), m.getDeclaringClass().getName() + "." + m.getName() + "()");
	}

	private static String disabled(Class<?> c) {
		return why(value(annotated(c.getAnnotations(), "Disabled")), c.getName());
	}

	private static String why(Object value, String what) {
		return value == null ? null : value.toString().isEmpty() ? what + " is @Disabled" : value.toString();
	}

	private static String named(Method m) {
		return m.getDeclaringClass().getName() + "." + m.getName();
	}

	// ---- the program that calls them ----

	static final String MAIN = "JopTests__";

	/** Its sources, by file name: a class beside each class of tests, which need not be public, and main. */
	Map<String, String> program() {
		Map<String, String> files = new LinkedHashMap<>();
		StringBuilder main = new StringBuilder("public class " + MAIN + " {\n\tpublic static void main(String[] args) {\n\t\tcom.jopdesign.test.Run.begin();\n");
		for (Group g : all) {
			if (g.every().noneMatch(t -> t.result == null)) continue;
			String pkg = g.of.getPackageName(), name = MAIN + g.id;
			main.append("\t\tcom.jopdesign.test.Run.all(new " + (pkg.isEmpty() ? "" : pkg + ".") + name + "());\n");
			StringBuilder s = new StringBuilder(pkg.isEmpty() ? "" : "package " + pkg + ";\n");
			write(g, name, "public", s);
			files.put((pkg.isEmpty() ? "" : pkg.replace('.', '/') + "/") + name + ".java", s.toString());
		}
		files.put(MAIN + ".java", main.append("\t\tcom.jopdesign.test.Run.end();\n\t}\n}\n").toString());
		return files;
	}

	private static void write(Group g, String name, String access, StringBuilder s) {
		List<Test> todo = g.tests.stream().filter(t -> t.result == null).toList();
		List<Group> nested = g.nested.stream().filter(n -> n.every().anyMatch(t -> t.result == null)).toList();
		String type = g.of.getCanonicalName();
		s.append(access + " final class " + name + " extends com.jopdesign.test.TestClass {\n");
		// The object of each class around it, and its own.
		List<Group> chain = new ArrayList<>();
		for (Group o = g; o != null; o = o.outer) chain.add(0, o);
		for (int i = 0; i < chain.size(); ++i) s.append("\tprivate " + chain.get(i).of.getCanonicalName() + " t" + i + ";\n");
		String own = "t" + (chain.size() - 1);
		s.append("\tpublic " + name + "() {\n\t\tsuper(" + g.id + ", new int[] { " + todo.stream().map(t -> "" + t.id).collect(Collectors.joining(", ")) + " }"
			+ nested.stream().map(n -> ", new " + MAIN + n.id + "()").collect(Collectors.joining()) + ");\n\t}\n");
		s.append("\t@Override protected void make() throws Throwable {\n\t\tt0 = new " + chain.get(0).of.getCanonicalName() + "();\n");
		for (int i = 1; i < chain.size(); ++i) s.append("\t\tt" + i + " = t" + (i - 1) + ".new " + chain.get(i).of.getSimpleName() + "();\n");
		s.append("\t}\n");
		calls(s, "beforeAll()", g.beforeAll, m -> type + "." + m.getName() + "();");
		calls(s, "before()", g.before, m -> on(m, chain) + "." + m.getName() + "();");
		each(s, "afters", "after", g.after, m -> on(m, chain) + "." + m.getName() + "();");
		each(s, "aftersAll", "afterAll", g.afterAll, m -> type + "." + m.getName() + "();");
		if (!todo.isEmpty()) {
			s.append("\t@Override protected void test(int id) throws Throwable {\n\t\tswitch (id) {\n");
			for (Test t : todo) s.append("\t\tcase " + t.id + ": " + own + "." + t.method + "(); break;\n");
			s.append("\t\tdefault:\n\t\t}\n\t}\n");
		}
		for (Group n : nested) write(n, MAIN + n.id, "private static", s);
		s.append("}\n");
	}

	/** Which of the objects has this method: the innermost one of its class. */
	private static String on(Method m, List<Group> chain) {
		for (int i = chain.size() - 1; i >= 0; --i) if (m.getDeclaringClass().isAssignableFrom(chain.get(i).of)) return "t" + i;
		throw new IllegalStateException(m.toString());
	}

	private interface Call {
		String of(Method m);
	}

	private static void calls(StringBuilder s, String head, List<Method> methods, Call call) {
		if (methods.isEmpty()) return;
		s.append("\t@Override protected void " + head + " throws Throwable {\n");
		for (Method m : methods) s.append("\t\t" + call.of(m) + "\n");
		s.append("\t}\n");
	}

	private static void each(StringBuilder s, String count, String head, List<Method> methods, Call call) {
		if (methods.isEmpty()) return;
		s.append("\t@Override protected int " + count + "() {\n\t\treturn " + methods.size() + ";\n\t}\n");
		s.append("\t@Override protected void " + head + "(int n) throws Throwable {\n\t\tswitch (n) {\n");
		for (int i = 0; i < methods.size(); ++i) s.append("\t\tcase " + i + ": " + call.of(methods.get(i)) + " break;\n");
		s.append("\t\tdefault:\n\t\t}\n\t}\n");
	}

	// ---- what JOP says of them ----

	private Symbols symbols;
	private final StringBuilder line = new StringBuilder();
	private boolean ours;
	/** What is running, when it began, and whether all is over. */
	private volatile Test running;
	private volatile long since;
	private volatile boolean over, ended;
	private boolean begun;
	private final StringBuilder text = new StringBuilder(), around = new StringBuilder();

	void begins(Symbols symbols) {
		this.symbols = symbols;
		line.setLength(0);
		ours = false;
		running = null;
		over = ended = begun = false;
		text.setLength(0);
		around.setLength(0);
		since = System.nanoTime();
	}

	boolean over() {
		return over;
	}

	/** It has only now been given the program. */
	void waits() {
		since = System.nanoTime();
	}

	/** Nothing more is to be waited for: all is over, or JOP has ended, or it has been too long at one. */
	boolean done(int limit) {
		return over || ended || (System.nanoTime() - since) / 1e9 > limit;
	}

	/** After a program, which can have stopped at one of its tests. What is wrong if there was none, or null. */
	String after(int limit) {
		Test t = running;
		if (over) return null;
		if (t == null) return "JOP does not come to the tests; it says:\n" + around;
		t.result = "error";
		t.text = ended ? "it ended JOP, by System.exit or by an exception outside of the test" : "it did not come back within " + limit + " s";
		if (groups.containsKey(t.id)) for (Group g : all) find(g, t.id);
		return null;
	}

	/** A character of the console: the program's own is given on, what Run says is kept. */
	void heard(int b, java.io.OutputStream program) throws IOException {
		if (b == 1) {
			ours = true;
			line.setLength(0);
		} else if (!ours) {
			// Not JOP's own words, before the tests and after.
			if (begun && !over) program.write(b);
			else if (around.length() < 4000) around.append((char) b);
			if (b == '\n') text.setLength(0); else if (text.length() < 80) text.append((char) b);
			if (text.toString().equals("JVM exit!")) ended = true;
		}
		else if (b == '\n') {
			ours = false;
			said(new String(line.toString().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8).split("\t", -1));
		} else if (b != '\r') line.append((char) b);
	}

	private void said(String[] f) {
		since = System.nanoTime();
		switch (f[0]) {
		case "begin" -> begun = true;
		case "start" -> {
			int id = Integer.parseInt(f[1]);
			running = groups.containsKey(id) ? groups.get(id) : tests.get(id);
		}
		case "ended" -> {
			int id = Integer.parseInt(f[1]);
			Test t = groups.containsKey(id) ? groups.get(id) : tests.get(id);
			running = null;
			if (t == null) return;
			t.us = Long.parseLong(f[2]);
			t.result = f[3];
			t.text = f.length > 4 ? plain(f[4]) : "";
			if (f.length > 5) for (String a : f[5].split(" ")) if (!a.isEmpty()) frame(Integer.parseInt(a, 16), t.trace);
			for (int i = 6; i < f.length; ++i) t.also.add(plain(f[i]));
			// Its tests are not run if what is before them all fails.
			if (groups.containsKey(id) && t.bad()) for (Group g : all) find(g, id);
		}
		case "end" -> {
			running = null;
			over = true;
		}
		default -> { }
		}
	}

	/** Those of a class whose beginning has failed are not run, and nothing is said of them but that. */
	private static final String LEFT = "left";

	private void find(Group g, int id) {
		if (g.id == id) g.every().filter(t -> t.result == null).forEach(t -> t.result = LEFT);
		for (Group n : g.nested) find(n, id);
	}

	private void frame(int address, List<String> to) {
		Symbols.Method m = symbols.at(address);
		if (m == null) return;
		String type = m.owner.name;
		// The machine's own way of throwing, and the program around the tests.
		if (type.startsWith("com.jopdesign.sys.") || type.startsWith("com.jopdesign.test.") || type.contains(MAIN)) return;
		int n = m.line(address - m.address());
		to.add(type + "." + m.name + "(" + (m.owner.source == null ? "Unknown Source" : m.owner.source + (n > 0 ? ":" + n : "")) + ")");
	}

	private static String plain(String s) {
		StringBuilder r = new StringBuilder();
		for (int i = 0; i < s.length(); ++i) {
			char c = s.charAt(i);
			if (c != '\\' || i + 1 == s.length()) r.append(c);
			else {
				char n = s.charAt(++i);
				r.append(n == 'n' ? '\n' : n == 't' ? '\t' : n == 'r' ? '\r' : n);
			}
		}
		return r.toString();
	}

	// ---- telling it ----

	private static final java.util.regex.Pattern LIBRARY = java.util.regex.Pattern.compile("(org\\.junit|org\\.opentest4j|java)\\..*");

	/** The first line that is the tests' own, or what they test. */
	static String at(Test t) {
		return t.trace.stream().filter(f -> !LIBRARY.matcher(f).matches()).findFirst().orElse("");
	}

	/** One a line, for a program: result, what, class, method, name, text, File.java:line. */
	static String fields(Test t) {
		String at = at(t);
		return String.join("\t", "result", t.result, t.of.getName(), t.method, t.shown, t.text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t"),
			at.isEmpty() ? "" : at.substring(at.indexOf('(') + 1, at.length() - 1));
	}

	/** For a person. */
	static String shown(Collection<Test> results, String where, double seconds) {
		StringBuilder s = new StringBuilder();
		Class<?> of = null;
		for (Test t : results) {
			if (t.of != of) s.append((of = t.of).getName()).append('\n');
			String name = t.method.isEmpty() ? "(the class)" : t.shown.equals(t.method + "()") ? t.method : t.method + ": " + t.shown;
			if (t.result.equals("passed")) s.append("  ok       ").append(name).append('\n');
			else if (t.result.equals("skipped")) s.append("  skipped  ").append(name).append(t.text.isEmpty() ? "" : ": " + t.text).append('\n');
			else {
				s.append("  FAILED   ").append(name).append('\n');
				String text = t.text.startsWith("org.opentest4j.AssertionFailedError: ") ? t.text.substring(37) : t.text;
				s.append("             ").append(text.replace("\n", "\n             ")).append('\n');
				if (!at(t).isEmpty()) s.append("             at ").append(at(t)).append('\n');
				for (String a : t.also) s.append("             ").append(a.replace("\n", "\n             ")).append('\n');
			}
		}
		long bad = results.stream().filter(Test::bad).count(), off = results.stream().filter(t -> t.result.equals("skipped")).count();
		return s + String.format("%d tests %s: %d passed, %d failed, %d skipped; %.1f s", results.size(), where, results.size() - bad - off, bad, off, seconds);
	}

	/** As JUnit's reports are, for other programs; and `project` for Eclipse, which goes to a test's source by it. */
	static String xml(Collection<Test> results, String project) {
		StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
		long failed = results.stream().filter(t -> "failed".equals(t.result)).count(), errors = results.stream().filter(t -> "error".equals(t.result)).count(),
			skipped = results.stream().filter(t -> "skipped".equals(t.result)).count();
		s.append("<testrun name=\"JOP\"" + (project == null ? "" : " project=\"" + quoted(project) + "\"") + " tests=\"" + results.size() + "\" started=\"" + results.size() + "\" failures=\"" + failed
			+ "\" errors=\"" + errors + "\" ignored=\"" + skipped + "\">\n");
		Map<Class<?>, List<Test>> by = new LinkedHashMap<>();
		for (Test t : results) by.computeIfAbsent(t.of, k -> new ArrayList<>()).add(t);
		by.forEach((of, tests) -> {
			s.append("  <testsuite name=\"" + quoted(of.getName()) + "\" time=\"" + time(tests.stream().mapToLong(t -> t.us).sum()) + "\">\n");
			for (Test t : tests) {
				s.append("    <testcase name=\"" + quoted(t.method.isEmpty() ? "(the class)" : t.method) + "\" displayname=\"" + quoted(t.shown) + "\" classname=\"" + quoted(of.getName()) + "\" time=\"" + time(t.us) + "\"");
				if (t.result.equals("skipped")) s.append(" ignored=\"true\"><skipped>" + quoted(t.text) + "</skipped></testcase>\n");
				else if (t.bad()) {
					String tag = t.result.equals("failed") ? "failure" : "error";
					s.append(">\n      <" + tag + ">" + quoted(t.text) + t.trace.stream().map(f -> "\n\tat " + quoted(f)).collect(Collectors.joining())
						+ t.also.stream().map(a -> "\n" + quoted(a)).collect(Collectors.joining()) + "\n</" + tag + ">\n    </testcase>\n");
				} else s.append("/>\n");
			}
			s.append("  </testsuite>\n");
		});
		return s.append("</testrun>\n").toString();
	}

	private static String time(long us) {
		return String.format(java.util.Locale.ROOT, "%.6f", us / 1e6);
	}

	private static String quoted(String s) {
		StringBuilder r = new StringBuilder();
		for (char c : s.toCharArray()) {
			switch (c) {
			case '&' -> r.append("&amp;");
			case '<' -> r.append("&lt;");
			case '>' -> r.append("&gt;");
			case '"' -> r.append("&quot;");
			default -> r.append(c < ' ' && c != '\n' && c != '\t' ? '?' : c);
			}
		}
		return r.toString();
	}
}
