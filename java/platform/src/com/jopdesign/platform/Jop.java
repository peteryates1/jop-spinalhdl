// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * The command of a platform folder (status item 223): builds a Java program into an
 * image for this platform's JOP, and runs it in the simulator or on a board. It
 * needs the folder and a JDK; and openFPGALoader, to load the FPGA.
 */
public final class Jop {

	private static final String USAGE = String.join("\n",
		"usage: jop build <Main.java> [-o <image.jop>] [--src <dir>]... [--no-inline <class>]... [--debug]",
		"       jop sim <image.jop | Main.java> [--max <instructions>]",
		"       jop model <image.jop | Main.java> [--console <name>] [--cycles <most>]",
		"       jop model --board --console <name> [--debug-line <name>]",
		"       jop microcode <image.jop | Main.java> [--console <name>] [--listen <port>]",
		"       jop microcode --board --console <name> [--listen <port>]",
		"       jop debug <image.jop | Main.java> [--model [--microcode <port>] | --board | --port <serial port> [--debug-port <serial port>]]",
		"                 [--console <name>] [--listen <port>]",
		"       jop load [--design <bitstream>] [--programmer <number>] | [<openFPGALoader options>]",
		"       jop fpga [--fingerprint <digits>]",
		"       jop run <image.jop | Main.java> [--port <serial port>] [--timeout <seconds>]",
		"       jop test [<test class>]... --tests <folder>... [--src <dir>]... [--model | --board | --port <serial port>]",
		"                [--timeout <seconds>] [--xml <file>] [--fields]",
		"       jop ports",
		"       jop eclipse <Main.java> [--port <serial port>] [--debug-port <serial port>] [--load \"<openFPGALoader options>\"] [--listen <port>]",
		"       jop info",
		"",
		"  build  compiles Main.java, with the classes it uses from its own source folder and",
		"         any --src, and links them with the runtime into one image. --debug leaves",
		"         out what makes a program faster and harder to follow, and writes beside the",
		"         image what a debugger needs",
		"  sim    runs an image in the simulator; given a source file, builds it first.",
		"         --max stops it after that many instructions",
		"  model  the same on the design itself, simulated: exact, and some fifteen times",
		"         slower. --console makes it a serial port of that name, for a terminal, and",
		"         the program begins when one has opened it; with --board it waits there for",
		"         jop run --port, as a board does",
		"  microcode  the simulated design as well, stopped at the first microinstruction after",
		"         reset: steps, breakpoints, registers and variables of JOP's own microcode; h",
		"         lists the commands. With --board it is the boot loader's, which waits for",
		"         jop run --port. With --listen it takes the commands of a program that connects",
		"         there, an IDE's",
		"  debug  runs a program in the simulator, with --model in the simulated design, or with",
		"         --board or --port on the board, and lets a Java debugger attach to it, jdb or an IDE, on this",
		"         computer's port 8000 or the one named; it waits for one first. A design whose",
		"         debugger has a serial line of its own takes that one's port as --debug-port.",
		"         With --microcode, who connects there can step from a Java breakpoint into JOP's",
		"         microcode and back, as the Eclipse plugin does",
		"  load   puts this platform's design into the FPGA with openFPGALoader, through the programmer",
		"         that has the design's chip, and finds the board's console by its coming up; options",
		"         say which cable, as -c cmsisdap",
		"  fpga   whether the board has the design with this fingerprint, by asking the chip",
		"  run    sends an image to the board and shows what it prints, until it ends or the",
		"         time is up; given a source file, builds it first. Without --port it finds the",
		"         board: where one was the last time, or where a JOP waits for a program",
		"  test   runs the JUnit 5 tests in these folders on JOP, and says which failed, and where. One",
		"         that does not come back within the time, 60 s or on the simulated design 600, is given",
		"         up, and the rest are run without it. --xml writes a report, --fields says it for a program",
		"  ports  which serial ports there are, and where a JOP waits; nothing is sent to any",
		"  eclipse  writes an Eclipse project around Main.java, with launches that build, simulate",
		"         and debug it, and with --port run it and debug it on the board. Import it with",
		"         File > Import > Existing Projects into Workspace",
		"  info   what this platform is");

	/** A mistake of the user's, told in one line. */
	private static final class Refused extends RuntimeException {
		private static final long serialVersionUID = 1;

		Refused(String why) {
			super(why);
		}
	}

	private final Path home;
	private final Path tools;

	private Jop(Path home) {
		this.home = home;
		this.tools = home.resolve("tools");
	}

	public static void main(String[] args) throws Exception {
		String home = System.getProperty("jop.home");
		if (home == null) {
			System.err.println("jop: start it with the platform's own script, jop or jop.bat");
			System.exit(2);
		}
		try {
			System.exit(new Jop(Paths.get(home)).run(new ArrayList<>(List.of(args))));
		} catch (Refused | Board.Trouble | Programmer.Trouble e) {
			System.out.flush();
			System.err.println("jop: " + e.getMessage());
			System.exit(1);
		}
	}

	private int run(List<String> args) throws Exception {
		if (args.isEmpty()) {
			System.err.println(USAGE);
			return 2;
		}
		String command = args.remove(0);
		switch (command) {
		case "build": {
			Path out = option(args, "-o").map(Paths::get).orElse(null);
			debug = args.remove("--debug");
			Path main = source(args, options(args, "--src"), options(args, "--no-inline"));
			System.out.println(built(main, out));
			return 0;
		}
		case "sim": {
			String max = option(args, "--max").orElse("0");
			return withImage(args, image -> simulate(image, max));
		}
		case "model":
			return model(args, List.of(), this::started);
		case "microcode":
			return microcode(args);
		case "debug": {
			boolean onModel = args.remove("--model");
			String console = option(args, "--console").orElse(null);
			if (console != null && !onModel) throw new Refused("--console goes with --model");
			int port = number("--listen", option(args, "--listen").orElse("8000"));
			String board = option(args, "--port").orElse(null);
			String own = option(args, "--debug-port").orElse(null);
			boolean onBoard = args.remove("--board") || board != null;
			if (!onBoard && own != null) throw new Refused("--debug-port is for a board, whose console --port names");
			String microcode = option(args, "--microcode").orElse(null);
			if (microcode != null && !onModel) throw new Refused("--microcode goes with --model");
			int micro = microcode == null ? 0 : number("--microcode", microcode);
			if (onModel && onBoard) throw new Refused("--model or --port, not both: it runs on the one or the other");
			List<String> other = onModel ? console == null ? List.of(modelProgram()) : List.of(modelProgram(), "--console", console) : null;
			debug = true;
			return withImage(args, image -> !onBoard ? debug(image, port, other, micro) : debugOnBoard(image, board, own, port));
		}
		case "load":
			return load(args);
		case "fpga":
			return fpga(args);
		case "run": {
			String port = option(args, "--port").orElse(null);
			int seconds = number("--timeout", option(args, "--timeout").orElse("0"));
			return withImage(args, image -> onBoard(image, port, seconds));
		}
		case "test":
			return test(args);
		case "ports":
			none(args);
			ports().print();
			return 0;
		case "eclipse":
			return eclipse(args);
		case "info":
			none(args);
			System.out.print(new String(Files.readAllBytes(home.resolve("platform.toml")), StandardCharsets.UTF_8));
			return 0;
		case "help": case "-h": case "--help":
			System.out.println(USAGE);
			return 0;
		default:
			throw new Refused("no command '" + command + "'\n" + USAGE);
		}
	}

	private int eclipse(List<String> args) throws Exception {
		Eclipse.Options with = new Eclipse.Options();
		with.port = option(args, "--port").orElse(null);
		with.debugPort = option(args, "--debug-port").orElse(null);
		with.load = option(args, "--load").orElse("");
		with.listen = number("--listen", option(args, "--listen").orElse("8000"));
		if (with.port == null && with.debugPort != null) throw new Refused("--debug-port is for a board, whose console --port names");
		if (with.port != null) ownLine(with.debugPort);
		if (with.port == null && !with.load.isEmpty()) throw new Refused("--load is for a board, whose console --port names");
		Path main = source(args, options(args, "--src"), options(args, "--no-inline"));
		with.src = src;
		for (Path p : src) with.build.addAll(List.of("--src", p.toAbsolutePath().normalize().toString()));
		for (Path p : noInline) with.build.addAll(List.of("--no-inline", p.toString()));
		Path root = root(main);
		Path project = new Eclipse(home, root, main, with).write(jars(home.resolve("lib")));
		if (project == null) throw new Refused("there is an Eclipse project around " + main + " already, and jop did not write it");
		System.out.println(project + "  is an Eclipse project: File > Import > Existing Projects into Workspace");
		return 0;
	}

	/** JUnit's tests, on JOP: Tests finds them, writes the program that calls them, and reads what became of them. */
	private int test(List<String> args) throws Exception {
		boolean onModel = args.remove("--model"), fields = args.remove("--fields");
		String port = option(args, "--port").orElse(null);
		boolean onBoard = args.remove("--board") || port != null;
		if (onModel && onBoard) throw new Refused("--model or --board, not both: they run on the one or the other");
		if (onBoard) decided();
		int limit = number("--timeout", option(args, "--timeout").orElse(onModel ? "600" : "60"));
		Path xml = option(args, "--xml").map(Paths::get).orElse(null);
		String project = option(args, "--project").orElse(null);
		List<Path> sources = new ArrayList<>(options(args, "--src")), folders = new ArrayList<>(options(args, "--tests"));
		Optional<String> program = option(args, "--program");
		if (program.isPresent()) sources.add(0, root(existing(program.get())));
		List<String> only = new ArrayList<>();
		for (String a : args) {
			if (a.startsWith("-")) throw new Refused("what is '" + a + "'?\n" + USAGE);
			if (!a.endsWith(".java")) {
				only.add(a);
				continue;
			}
			Path file = existing(a);
			if (folders.isEmpty()) folders.add(root(file));
			String pkg = packageOf(file), simple = file.getFileName().toString().replace(".java", "");
			only.add(pkg.isEmpty() ? simple : pkg + "." + simple);
		}
		if (folders.isEmpty()) throw new Refused("where are the tests? --tests <folder>");
		List<Path> files = new ArrayList<>();
		for (Path f : folders) {
			if (!Files.isDirectory(f)) throw new Refused("--tests " + f + " is not a folder");
			try (Stream<Path> all = Files.walk(f)) {
				all.filter(x -> x.toString().endsWith(".java")).sorted().forEach(files::add);
			}
		}
		if (files.isEmpty()) throw new Refused("there is no .java file in " + folders.stream().map(Path::toString).collect(Collectors.joining(", ")));
		sources.addAll(folders);
		// With its lines, and no method copied into another: a failure is to be found.
		debug = true;
		long began = System.nanoTime();
		Path work = Files.createTempDirectory("jop-test");
		// One for all rounds: it is let go of only when this program ends.
		Board board = null;
		try {
			Path classes = Files.createDirectory(work.resolve("classes"));
			compile(files, sources, List.of(), classes, "what is in " + folders.stream().map(Path::toString).collect(Collectors.joining(", ")));
			Tests tests = new Tests(classes, jars(home.resolve("lib")), only);
			if (!tests.any()) throw new Refused("there is no test" + (only.isEmpty() ? "" : " of " + String.join(", ", only)) + " in " + folders.stream().map(Path::toString).collect(Collectors.joining(", ")));
			OutputStream said = fields ? System.err : System.out;
			for (int round = 1; !tests.todo().isEmpty(); ++round) {
				Path here = Files.createDirectory(work.resolve("round" + round)), out = Files.createDirectory(here.resolve("classes"));
				List<Path> calls = new ArrayList<>();
				for (Map.Entry<String, String> f : tests.program().entrySet()) {
					Path to = here.resolve("src").resolve(f.getKey());
					Files.createDirectories(to.getParent());
					calls.add(Files.writeString(to, f.getValue()));
				}
				compile(calls, List.of(), List.of(classes), out, "the program that calls the tests");
				try (Stream<Path> all = Files.walk(classes)) {
					for (Path c : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
						Path to = out.resolve(classes.relativize(c).toString());
						Files.createDirectories(to.getParent());
						Files.copy(c, to);
					}
				}
				Path image = here.resolve("tests.jop");
				link(here, out, Tests.MAIN, Tests.MAIN, image);
				tests.begins(new Symbols(image));
				if (onBoard) {
					int[] words = Board.image(image);
					if (port == null) port = ports().console();
					if (board == null) board = new Board(port, Integer.parseInt(fact("console-baud")));
					board.reset();
					board.load(words);
					Ports.keep(fact("board"), system(), port, null);
					tests.waits();
					board.listen(b -> tests.heard(b, said), () -> tests.done(limit));
				} else {
					List<String> command = onModel ? new ArrayList<>(List.of(modelProgram(), image.toString())) : simulator(image, "0");
					Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(new java.io.File(System.getProperty("os.name").startsWith("Windows") ? "NUL" : "/dev/null"))).start();
					Thread reads = new Thread(() -> {
						byte[] b = new byte[4096];
						try (InputStream in = p.getInputStream()) {
							for (int n; (n = in.read(b)) > 0;) for (int i = 0; i < n; ++i) tests.heard(b[i] & 0xff, said);
						} catch (IOException e) {
							// It is stopped.
						}
					}, "reads");
					reads.start();
					while (!tests.done(limit) && p.isAlive()) p.waitFor(50, TimeUnit.MILLISECONDS);
					if (!p.waitFor(tests.over() ? 2000 : 0, TimeUnit.MILLISECONDS)) p.destroyForcibly();
					reads.join();
				}
				said.flush();
				String stuck = tests.after(limit);
				if (stuck != null) throw new Refused(stuck);
			}
			List<Tests.Test> results = tests.results();
			if (xml != null) Files.writeString(xml, Tests.xml(results, project));
			if (fields) for (Tests.Test t : results) System.out.println(Tests.fields(t));
			else System.out.println(Tests.shown(results, onBoard ? "on the board" : onModel ? "in hardware simulation" : "in the simulator", (System.nanoTime() - began) / 1e9));
			return results.stream().anyMatch(Tests.Test::bad) ? 1 : 0;
		} catch (Tests.Wrong e) {
			throw new Refused(e.getMessage());
		} finally {
			if (board != null) board.close();
			delete(work);
		}
	}

	private interface Use {
		int of(Path image) throws Exception;
	}

	/** The image named, or one built for the occasion from the source file named. */
	private int withImage(List<String> args, Use use) throws Exception {
		List<Path> src = options(args, "--src");
		List<Path> noInline = options(args, "--no-inline");
		if (args.size() == 1 && args.get(0).endsWith(".jop")) return use.of(existing(args.get(0)));
		Path image = Files.createTempFile("jop", ".jop");
		try {
			build(source(args, src, noInline), image);
			return use.of(image);
		} finally {
			Files.deleteIfExists(image);
			Files.deleteIfExists(beside(image));
		}
	}

	// ---- arguments ----

	private static int number(String option, String value) {
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			throw new Refused(option + " takes a whole number, not '" + value + "'");
		}
	}

	private static java.util.Optional<String> option(List<String> args, String name) {
		int i = args.indexOf(name);
		if (i < 0) return java.util.Optional.empty();
		if (i + 1 == args.size()) throw new Refused(name + " needs a value");
		args.remove(i);
		return java.util.Optional.of(args.remove(i));
	}

	private static List<Path> options(List<String> args, String name) {
		List<Path> all = new ArrayList<>();
		while (args.contains(name)) all.add(Paths.get(option(args, name).get()));
		return all;
	}

	private static void none(List<String> args) {
		if (!args.isEmpty()) throw new Refused("what is '" + args.get(0) + "'?\n" + USAGE);
	}

	private static Path existing(String name) {
		Path p = Paths.get(name);
		if (!Files.isRegularFile(p)) throw new Refused("no file " + name);
		return p;
	}

	// ---- building ----

	private List<Path> src;
	private List<Path> noInline;
	private boolean debug;

	/** What a debugger needs to know of an image, which the linker writes beside it. */
	private static Path beside(Path image) {
		return image.resolveSibling(image.getFileName() + ".debug");
	}

	private Path source(List<String> args, List<Path> src, List<Path> noInline) {
		if (args.isEmpty()) throw new Refused("which program? Name the source file with its main method");
		String name = args.remove(0);
		none(args);
		if (!name.endsWith(".java")) throw new Refused(name + " is not a .java file");
		for (Path p : src) if (!Files.isDirectory(p)) throw new Refused("--src " + p + " is not a folder");
		this.src = src;
		this.noInline = noInline;
		return existing(name);
	}

	private String built(Path main, Path out) throws Exception {
		if (out == null) out = Paths.get(main.getFileName().toString().replace(".java", ".jop"));
		build(main, out);
		return out + "  " + Files.size(out) / 1024 + " KB";
	}

	private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

	private static String packageOf(Path main) throws IOException {
		Matcher m = PACKAGE.matcher(new String(Files.readAllBytes(main), StandardCharsets.UTF_8));
		return m.find() ? m.group(1) : "";
	}

	/** The folder its packages start in. */
	private static Path root(Path main) throws IOException {
		String pkg = packageOf(main);
		Path root = main.toAbsolutePath().normalize().getParent();
		if (!pkg.isEmpty()) {
			Path folders = Paths.get(pkg.replace('.', '/'));
			if (!root.endsWith(folders)) throw new Refused(main + " is in package " + pkg + ", so it belongs in a folder " + folders);
			for (int i = 0; i < folders.getNameCount(); ++i) root = root.getParent();
		}
		return root;
	}

	/** Why, if it is for a device that this design does not have: its driver is not in the library then. */
	private String absent(String errors) throws IOException {
		Path table = home.resolve("absent.tsv");
		if (!Files.isRegularFile(table)) return "";
		for (String line : Files.readAllLines(table, StandardCharsets.UTF_8)) {
			String[] f = line.split("\t");
			boolean all = f[0].endsWith(".");
			String name = all ? f[0].substring(0, f[0].length() - 1) : f[0].substring(f[0].lastIndexOf('.') + 1);
			// javac names what it cannot find: "package java.net does not exist", "symbol:   class EthMac".
			if (Pattern.compile("(package |class |variable |import )" + Pattern.quote(name) + "\\b").matcher(errors).find()
					|| errors.contains(f[0] + (all ? "" : ";"))) {
				return ": this design has no " + f[1] + ", which " + (all ? name : f[0]) + " is for. jop settings says what it can have";
			}
		}
		return "";
	}

	/** Compiled against the platform's library, with what they use from the folders of sources; with `beside`, compiled before. */
	private void compile(List<Path> files, List<Path> sources, List<Path> beside, Path classes, String what) throws IOException {
		JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
		if (javac == null) throw new Refused("this Java has no compiler: a JDK is needed, not a JRE");
		List<Path> libraries = new ArrayList<>(beside);
		libraries.addAll(jars(home.resolve("lib")));
		// No platform classes: the runtime is the whole Java library a program sees.
		// -g for the names of the local variables, which javac leaves out by itself.
		List<String> args = new ArrayList<>(List.of(debug ? "-g" : "-g:source,lines", "-source", "8", "-target", "8", "-bootclasspath", "", "-encoding", "UTF-8",
			"-Xlint:-options", "-classpath", path(libraries), "-sourcepath", path(sources), "-d", classes.toString()));
		for (Path f : files) args.add(f.toString());
		ByteArrayOutputStream said = new ByteArrayOutputStream();
		int rc = javac.run(null, null, said, args.toArray(String[]::new));
		System.err.write(said.toByteArray());
		if (rc != 0) throw new Refused(what + " does not compile" + absent(said.toString(StandardCharsets.UTF_8)));
	}

	private void build(Path main, Path out) throws Exception {
		String pkg = packageOf(main);
		String simple = main.getFileName().toString().replace(".java", "");
		String name = pkg.isEmpty() ? simple : pkg + "." + simple;
		Path root = root(main);

		Path work = Files.createTempDirectory("jop-build");
		try {
			Path classes = Files.createDirectory(work.resolve("classes"));
			List<Path> sources = new ArrayList<>(List.of(root));
			sources.addAll(src);
			compile(List.of(main), sources, List.of(), classes, main.toString());
			link(work, classes, name, simple, out);
		} finally {
			delete(work);
		}
	}

	/** One image, of these classes and the platform's library. */
	private void link(Path work, Path classes, String name, String simple, Path out) throws Exception {
		for (Path library : jars(home.resolve("lib"))) unpack(library, classes);

		List<String> flags = Files.readAllLines(tools.resolve("linker.flags"), StandardCharsets.UTF_8).stream()
			.map(f -> f.replace("@tools@", tools.toString())).collect(Collectors.toList());
		// A method copied into its caller has no frame of its own to look at.
		if (debug) flags.removeIf(f -> f.startsWith("-Djop.inline"));
		else if (!noInline.isEmpty()) flags.add("-Djop.inline.exclude=" + noInline.stream().map(Path::toString).collect(Collectors.joining(",")));
		List<Path> linker = jars(tools.resolve("linker"));
		Path image = work.resolve(simple + ".jop");
		java(work, "the linker", flags, linker, "com.jopdesign.build.PreLinker",
			"-c", classes.toString(), "-o", work.resolve("pp").toString(), name.replace('.', '/'));
		List<String> second = new ArrayList<>(flags);
		second.add("-Dmgci=false");
		java(work, "the linker", second, linker, "com.jopdesign.build.JOPizer",
			"-cp", work.resolve("pp/classes").toString(), "-o", image.toString(), name);
		if (!Files.isRegularFile(image)) throw new Refused("the linker made no image");
		Files.copy(image, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		if (debug) Files.copy(beside(image), beside(out), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	/** Runs a tool, whose output is shown only if it fails. */
	private static void java(Path work, String what, List<String> flags, List<Path> jars, String main, String... args) throws Exception {
		List<String> command = new ArrayList<>(List.of(java()));
		command.addAll(flags);
		command.addAll(List.of("-classpath", path(jars), main));
		command.addAll(List.of(args));
		Path log = work.resolve("tool.log");
		int rc = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start().waitFor();
		if (rc != 0) {
			System.err.write(Files.readAllBytes(log));
			System.err.flush();
			throw new Refused(what + " refused the program (above)");
		}
	}

	// ---- running ----

	/** The simulator with this platform's clock, cores and memory. */
	private int simulate(Path image, String max) throws Exception {
		return new ProcessBuilder(simulator(image, max)).inheritIO().start().waitFor();
	}

	private List<String> simulator(Path image, String max) throws IOException {
		List<String> command = new ArrayList<>(List.of(java(), "-Djopsim.quiet=true"));
		command.addAll(Files.readAllLines(tools.resolve("simulator.flags"), StandardCharsets.UTF_8));
		command.addAll(List.of("-cp", tools.resolve("jopsim.jar").toString(), "com.jopdesign.tools.JopSim", image.toString(), max));
		return command;
	}

	private String modelProgram() {
		Path program = home.resolve("model/jop-model");
		if (!Files.isRegularFile(program)) {
			throw new Refused("this platform was made without hardware simulation. Whoever makes it adds MODEL=yes to make platform; jop sim needs none");
		}
		return program.toString();
	}

	/** On the design itself, simulated: its end is the program's, or for a board whoever stops it. */
	private int model(List<String> args, List<String> more, Started how) throws Exception {
		List<String> command = new ArrayList<>(List.of(modelProgram()));
		command.addAll(more);
		for (String o : new String[] { "--console", "--debug-line", "--cycles" }) {
			option(args, o).ifPresent(v -> command.addAll(List.of(o, v)));
		}
		if (args.remove("--board")) {
			none(args);
			if (!command.contains("--console")) throw new Refused("--console <name>: where is the board's serial port to be?");
			command.add("--board");
			return how.run(command);
		}
		return withImage(args, image -> {
			command.add(1, image.toAbsolutePath().toString());
			return how.run(command);
		});
	}

	private interface Started {
		int run(List<String> command) throws Exception;
	}

	/** Its microcode, step by step. */
	private int microcode(List<String> args) throws Exception {
		Path model = Paths.get(modelProgram()).getParent();
		String port = option(args, "--listen").orElse(null);
		Socket program = null;
		if (port != null) {
			try (ServerSocket server = new ServerSocket(number("--listen", port), 1, InetAddress.getLoopbackAddress())) {
				System.out.println("Listening on port " + server.getLocalPort());
				program = server.accept();
				program.setTcpNoDelay(true);
			}
		}
		Microcode shown = new Microcode(model.resolve(args.contains("--board") ? "serial/jvm.map" : "simulation/jvm.map"), model.resolve("microcode"), program);
		try (ServerSocket door = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			return model(args, List.of("--steps", Integer.toString(door.getLocalPort())), command -> {
				Process design = new ProcessBuilder(command).inheritIO().redirectInput(ProcessBuilder.Redirect.PIPE).start();
				Runtime.getRuntime().addShutdownHook(new Thread(design::destroy));
				door.setSoTimeout(60_000);
				try (Socket s = door.accept()) {
					s.setTcpNoDelay(true);
					return shown.serve(s);
				} catch (SocketTimeoutException e) {
					throw new Refused("the hardware simulation does not start");
				} finally {
					if (!design.waitFor(1, TimeUnit.SECONDS)) design.destroy();
				}
			});
		}
	}

	private int started(List<String> command) throws Exception {
		Process p = new ProcessBuilder(command).inheritIO().start();
		// It removes the serial port's name when it is told to stop.
		Runtime.getRuntime().addShutdownHook(new Thread(p::destroy));
		return p.waitFor();
	}

	/** The simulator halted at the program's start, with the debugger's end between it
	 *  and whoever attaches. */
	private int debug(Path image, int port, List<String> model, int microcode) throws Exception {
		Debugger debugger = new Debugger(new Symbols(image));
		try (ServerSocket door = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
				ServerSocket steps = microcode == 0 ? null : new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
				ServerSocket looks = microcode == 0 ? null : new ServerSocket(microcode, 1, InetAddress.getLoopbackAddress())) {
			List<String> command = new ArrayList<>(List.of(java(), "-Djopsim.quiet=true", "-Djopsim.debug=" + door.getLocalPort()));
			command.addAll(Files.readAllLines(tools.resolve("simulator.flags"), StandardCharsets.UTF_8));
			command.addAll(List.of("-cp", tools.resolve("jopsim.jar").toString(), "com.jopdesign.tools.JopSim", image.toString()));
			// The design itself in its place; or for the repository's own tests another program.
			String other = System.getenv("JOP_SIMULATOR");
			if (model != null || other != null) {
				command = new ArrayList<>(model != null ? model : List.of(other));
				command.addAll(1, List.of(image.toAbsolutePath().toString(), Integer.toString(door.getLocalPort())));
				if (steps != null) command.addAll(List.of("--steps", Integer.toString(steps.getLocalPort())));
			}
			Process simulator = new ProcessBuilder(command).inheritIO().start();
			Runtime.getRuntime().addShutdownHook(new Thread(simulator::destroy));
			door.setSoTimeout(model == null && other == null ? 20_000 : 300_000);
			try (Socket jop = door.accept(); ServerSocket server = Debugger.listen(port)) {
				jop.setTcpNoDelay(true);
				if (steps != null) {
					Socket s = steps.accept();
					s.setTcpNoDelay(true);
					Path folder = home.resolve("model");
					new MicrocodeBeside(folder.resolve("simulation/jvm.map"), folder.resolve("microcode"), debugger, looks).begin(s);
				}
				debugger.serve(new Target(jop.getInputStream(), jop.getOutputStream(), debugger, debugger::stands), server);
			} catch (SocketTimeoutException e) {
				throw new Refused("the simulator does not start");
			} finally {
				if (!simulator.waitFor(1, TimeUnit.SECONDS)) simulator.destroy();
			}
			return 0;
		}
	}

	/**
	 * The same on a board. The debugger shares the console's line, and the boot loader takes
	 * a program over that line as well: so the cores are asked to halt, which they do at
	 * their first bytecode; then the line is the boot loader's until it has the program.
	 */
	private int debugOnBoard(Path file, String named, String line2, int listen) throws Exception {
		decided();
		if (!Pattern.compile("(?m)^debug-breakpoints = ").matcher(Files.readString(home.resolve("platform.toml"))).find()) {
			throw new Refused("this platform's design has no part for a debugger. Whoever makes it adds debug to the preset, "
				+ "as in JOP_PRESET=\"" + fact("preset") + " debug\"; without, jop debug works in the simulator, with no --port");
		}
		String port = named, own = line2;
		if (named != null && !has("debug-line") || line2 != null) ownLine(line2);
		if (port == null || own == null && has("debug-line")) {
			Ports there = ports();
			if (port == null) port = there.console();
			if (own == null && has("debug-line")) own = there.debugger(port);
		}
		Debugger debugger = new Debugger(new Symbols(file));
		int[] image = Board.image(file);
		int baud = Integer.parseInt(fact("console-baud"));
		if (own != null) return debugOnTwoLines(debugger, image, port, own, baud, listen);
		try (Board board = new Board(port, baud)) {
			board.reset();
			try (Board.Line line = board.debugger()) {
				new Target(line, line.out, new Target.Listener() {
					@Override
					public void halted(int core, int why) {
						// All of them, and not yet at anything.
					}

					@Override
					public void gone() {
						// The line is closed; so it should be.
					}
				}).leave();
			} catch (Target.Refusal e) {
				throw new Refused(e.getMessage() + ". Is the FPGA loaded with this platform's design, and is " + port + " its console?");
			}
			board.load(image);
			Ports.keep(fact("board"), system(), port, null);
			try (Board.Line line = board.debugger()) {
				Target target = new Target(line, line.out, debugger);
				target.awaitStart();
				try (ServerSocket server = Debugger.listen(listen)) {
					debugger.serve(target, server);
				}
			}
			return 0;
		}
	}

	/** Whether --debug-port was given and the design's debugger has a line of its own: both or neither. */
	private void ownLine(String debugPort) throws IOException {
		Matcher m = Pattern.compile("(?m)^debug-line = \"(.*)\"$").matcher(Files.readString(home.resolve("platform.toml")));
		boolean has = m.find();
		if (has && debugPort == null) {
			throw new Refused("this design's debugger has a serial line of its own, " + m.group(1)
				+ " on the board: which port is it? --debug-port <port>" + Board.present());
		}
		if (!has && debugPort != null) throw new Refused("this design's debugger has no line of its own; it shares the console's, so leave out --debug-port");
	}

	/**
	 * The console on one line, the debugger on another. So the cores stay halted by the one
	 * while the boot loader takes the program by the other, and what the program prints comes
	 * as it is.
	 */
	private int debugOnTwoLines(Debugger debugger, int[] image, String port, String own, int baud, int listen) throws Exception {
		if (Files.exists(Paths.get(own)) && Files.exists(Paths.get(port)) && Files.isSameFile(Paths.get(port), Paths.get(own))) {
			throw new Refused("--port and --debug-port are the same port: the console is on the one, the debugger on the other");
		}
		try (Board console = new Board(port, baud); Board lineOf = new Board(own, baud)) {
			console.reset();
			try (Board.Line line = lineOf.line()) {
				Target target;
				try {
					target = new Target(line, line.out, debugger);
				} catch (Target.Refusal e) {
					throw new Refused(e.getMessage() + ". Is the FPGA loaded with this platform's design, and is " + own + " its debugger's line?");
				}
				console.load(image);
				Ports.keep(fact("board"), system(), port, own);
				target.awaitStart();
				Thread prints = new Thread(() -> {
					try {
						// The program is over: nothing answers the debugger any more.
						if (console.console(0)) line.end();
					} catch (Board.Trouble | InterruptedException e) {
						System.err.println("jop: " + e.getMessage());
						line.end();
					}
				}, "prints");
				prints.setDaemon(true);
				prints.start();
				try (ServerSocket server = Debugger.listen(listen)) {
					debugger.serve(target, server);
				}
			}
			return 0;
		}
	}

	/** The first value platform.toml gives this key. */
	private String fact(String key) throws IOException {
		Matcher m = Pattern.compile("(?m)^" + key + " = \"?([^\"\\n]*)\"?$").matcher(
			new String(Files.readAllBytes(home.resolve("platform.toml")), StandardCharsets.UTF_8));
		if (!m.find()) throw new Refused("this platform has no " + key);
		return m.group(1);
	}

	private boolean has(String key) throws IOException {
		return Pattern.compile("(?m)^" + key + " = ").matcher(Files.readString(home.resolve("platform.toml"))).find();
	}

	/** The names of the systems that a platform's design has on its one FPGA. */
	static List<String> systems(Path platform) throws IOException {
		List<String> all = new ArrayList<>();
		for (Matcher m = Pattern.compile("(?m)^\\[\\[systems\\]\\]\\nname = \"(.*)\"$").matcher(Files.readString(platform.resolve("platform.toml"))); m.find();) all.add(m.group(1));
		return all;
	}

	/** The one of several that this platform is for; null if there is only one, or nobody has said. */
	private String system() throws IOException {
		return systems(home).size() > 1 && has("system") ? fact("system") : null;
	}

	/** A program runs on one of them, with that one's constants, and its console is that one's. */
	private void decided() throws IOException {
		List<String> all = systems(home);
		if (all.size() > 1 && system() == null) {
			throw new Refused("this design has " + all.size() + " systems, " + String.join(" and ", all) + ", and this platform is for none of them in particular. Whoever makes it adds JOP_SYSTEM="
				+ all.get(0) + " to make platform; in a project, system = \"" + all.get(0) + "\" in jop.toml");
		}
	}

	private Ports ports() throws IOException, InterruptedException {
		List<String> others = new ArrayList<>(systems(home));
		others.remove(system());
		// The console's part is the first system's UART's.
		Matcher m = Pattern.compile("(?m)^type = \"uart\"\\npart = \"(.*)\"$").matcher(Files.readString(home.resolve("platform.toml")));
		return new Ports(Integer.parseInt(fact("console-baud")), fact("board"), m.find() ? m.group(1) : "", system(), others);
	}

	private int onBoard(Path file, String named, int seconds) throws Exception {
		decided();
		int[] image = Board.image(file);
		String port = named == null ? ports().console() : named;
		int baud = Integer.parseInt(fact("console-baud"));
		try (Board board = new Board(port, baud)) {
			board.reset();
			long began = System.nanoTime();
			board.load(image);
			Ports.keep(fact("board"), system(), port, null);
			System.err.printf("jop: %d KB in %.1f s%n", image.length / 256, (System.nanoTime() - began) / 1e9);
			if (board.console(seconds)) return 0;
			System.err.println("jop: stopped listening after " + seconds + " s");
			return 0;
		}
	}

	/** The programmer has an FPGA of this kind, and there is nothing to compare it with. */
	static final String NOT_BUILT = "this design is not built";

	/** What Eclipse asks before a run on the board: `built`, and `board`, whether it has that; each with yes, no, or unknown and why. */
	private int fpga(List<String> args) throws Exception {
		String fingerprint = option(args, "--fingerprint").orElse(null), timing = option(args, "--timing").orElse("");
		none(args);
		System.out.println("built\t" + (fingerprint == null ? "no" : timing.equals("met") ? "yes" : "missed"));
		String has;
		try {
			Programmer p = Programmer.of(Long.parseLong(fact("fpga-idcode"), 16), fact("board"), null);
			has = fingerprint == null ? "unknown\t" + NOT_BUILT : p.holds(fingerprint, fact("fpga")) ? "yes" : "no";
		} catch (Programmer.Trouble e) {
			has = "unknown\t" + e.getMessage().replace("\n", "\\n");
		}
		System.out.println("board\t" + has);
		return 0;
	}

	/**
	 * Through the programmer that has the design's chip. A board that has been loaded comes up and
	 * waits for a program: the port on which one does that did not before is its console, and
	 * is remembered.
	 */
	private int loadFound(Path design, String named, String fingerprint, boolean ifNeeded) throws Exception {
		String board = fact("board");
		Programmer p;
		try {
			p = Programmer.of(Long.parseLong(fact("fpga-idcode"), 16), board, named);
			if (ifNeeded && fingerprint != null && p.holds(fingerprint, fact("fpga"))) return 0;
		} catch (Programmer.Trouble e) {
			if (!ifNeeded) throw e;
			// Nobody has said that it is to be loaded: whether the board has the design is not known, and no more.
			System.err.println("jop: whether the board has this design is not known: " + e.getMessage().lines().findFirst().orElse(""));
			return 0;
		}
		if (ifNeeded) System.err.println("jop: the board has another design, or one from before they could be told apart");
		// Somebody else's, which was heard only once, is not to come up later: it was there.
		List<String> before = ports().perhaps();
		System.err.println("jop: loading " + design.getFileName() + " through " + p);
		p.load(design, board);
		int consoles = systems(home).size();
		// The one can be ready before the other.
		java.util.Set<String> heard = new java.util.TreeSet<>();
		// A DDR3 memory takes some seconds to be ready.
		for (long end = System.nanoTime() + 15_000_000_000L; System.nanoTime() < end;) {
			Ports there = ports();
			List<String> now = new ArrayList<>(there.waiting());
			now.removeAll(before);
			now.forEach(n -> heard.add(there.shown(n)));
			if (consoles > 1 && heard.size() == consoles) {
				System.err.println("jop: loaded. Its systems, " + String.join(" and ", systems(home)) + ", wait for a program each, on:" + heard.stream().map(h -> "\n  " + h).collect(Collectors.joining()));
				return 0;
			}
			if (consoles == 1 && now.size() == 1) {
				Ports.keep(board, null, now.get(0), null);
				System.err.println("jop: the board waits for a program on " + there.shown(now.get(0)));
				return 0;
			}
		}
		if (consoles > 1 && !heard.isEmpty()) {
			System.err.println("jop: loaded. Of its systems, " + String.join(" and ", systems(home)) + ", not each is heard; only on:" + heard.stream().map(h -> "\n  " + h).collect(Collectors.joining()));
			return 0;
		}
		System.err.println("jop: loaded. The board is not heard on any port" + (before.isEmpty() ? "" : " on which none was before") + "; jop run says more");
		return 0;
	}

	private int load(List<String> options) throws Exception {
		Path fpga = home.resolve("fpga");
		Path design = null;
		if (Files.isDirectory(fpga)) {
			try (DirectoryStream<Path> d = Files.newDirectoryStream(fpga, "design.*")) {
				for (Path p : d) design = p;
			}
		}
		design = option(options, "--design").map(Paths::get).orElse(design);
		String fingerprint = option(options, "--fingerprint").orElse(null);
		boolean ifNeeded = options.remove("--if-needed");
		if (design == null) throw new Refused("this platform was made without its FPGA design: only build and sim work");
		if (!Files.isRegularFile(design)) throw new Refused("there is no " + design);
		String programmer = option(options, "--programmer").orElse(null);
		if (options.isEmpty()) return loadFound(design, programmer, fingerprint, ifNeeded);
		rightFpga(options);
		List<String> command = loader(options, design.toString());
		int rc = new ProcessBuilder(command).inheritIO().start().waitFor();
		if (rc != 0) throw new Refused("openFPGALoader could not load the FPGA (above)");
		return 0;
	}

	private static List<String> loader(List<String> options, String what) {
		List<String> command = new ArrayList<>(List.of("openFPGALoader"));
		command.addAll(options);
		command.add(what);
		return command;
	}

	/** Refuses unless the FPGA these options reach is this platform's. openFPGALoader
	 *  sends a design to whatever answers, and says "Done"; and with two cables of one
	 *  kind it can take the other one. */
	private void rightFpga(List<String> options) throws Exception {
		Process p;
		try {
			p = new ProcessBuilder(loader(options, "--detect")).redirectErrorStream(true).start();
		} catch (IOException e) {
			throw new Refused("openFPGALoader is not installed: it is what loads the FPGA");
		}
		String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		p.waitFor();
		Matcher m = Pattern.compile("idcode\\s+0x([0-9a-fA-F]+)").matcher(said);
		if (!m.find()) {
			throw new Refused("no FPGA answers. Is the board on, and are these the options for its cable? openFPGALoader says:\n" + said.trim());
		}
		long found = Long.parseLong(m.group(1), 16);
		long wanted = Long.parseLong(fact("fpga-idcode"), 16);
		if ((found & 0x0fffffffL) != (wanted & 0x0fffffffL)) {		// the top four bits are its revision
			Matcher model = Pattern.compile("model\\s+(\\S+)").matcher(said);
			throw new Refused("the FPGA on that cable is another one" + (model.find() ? ", " + model.group(1) : "") + String.format(" (it answers %08x). This platform is for %s (%08x)", found, fact("fpga"), wanted)
				+ ". Nothing was sent to it. With several cables attached, the options must say which.");
		}
	}

	// ---- files ----

	/** The Java this runs on. */
	private static String java() {
		return Paths.get(System.getProperty("java.home"), "bin", "java").toString();
	}

	private static List<Path> jars(Path folder) throws IOException {
		List<Path> all = new ArrayList<>();
		try (DirectoryStream<Path> d = Files.newDirectoryStream(folder, "*.jar")) {
			d.forEach(all::add);
		}
		Collections.sort(all);
		return all;
	}

	private static String path(List<Path> parts) {
		return parts.stream().map(Path::toString).collect(Collectors.joining(java.io.File.pathSeparator));
	}

	private static void unpack(Path jar, Path to) throws IOException {
		try (JarFile j = new JarFile(jar.toFile())) {
			for (JarEntry e : Collections.list(j.entries())) {
				if (!e.getName().endsWith(".class")) continue;
				Path file = to.resolve(e.getName()).normalize();
				if (!file.startsWith(to)) throw new Refused(jar + " has an entry outside its folder: " + e.getName());
				if (Files.exists(file)) continue;		// the program's own class stands
				Files.createDirectories(file.getParent());
				try (InputStream in = j.getInputStream(e)) {
					Files.copy(in, file);
				}
			}
		}
	}

	private static void delete(Path folder) throws IOException {
		try (Stream<Path> all = Files.walk(folder)) {
			all.sorted(Comparator.reverseOrder()).forEach(p -> {
				try {
					Files.delete(p);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
		}
	}
}
