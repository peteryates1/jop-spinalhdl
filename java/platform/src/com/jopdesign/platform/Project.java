// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A project for JOP (status item 231): a folder with a jop.toml, which says which design its
 * programs are for. The platform of that design, with the design as a program to simulate it
 * on, is made in the project's .jop when there is none, when jop.toml asks for another, and
 * when the repository has changed since; and the command goes to that platform's own jop.
 *
 * WHAT MAKING ONE TAKES is the repository's Makefile's business, not this class's: it runs
 * `make platform`. What is out of date is judged by time alone, over everything a platform
 * is made of; so a change that does not matter makes it again, and none is missed.
 */
final class Project {

	private static final String FILE = "jop.toml";

	private static final String USAGE = String.join("\n",
		"usage: jop init <preset> [<switch>...]   writes a jop.toml here for a design of the repository",
		"       jop presets [--about]             which there are, by board; and what each is, and which program",
		"                                         last ran on its board, and when",
		"       jop design [<name>.toml]          gives the project a design of its own, to be changed: a file",
		"                                         that begins as the preset's",
		"",
		"and in a folder with a jop.toml, or below one:",
		"       jop make                          makes its platform, if there is something new",
		"       jop settings                      the switches it can have, and what each is at",
		"       jop build|sim|model|microcode|debug ...   with the program jop.toml names, or another",
		"       jop test ...                      the tests in its folder test; --model or --board elsewhere",
		"       jop bitstream                     builds its design for the FPGA, with the maker's tools",
		"       jop load [--programmer <number>]  loads that into the board's FPGA, until the power goes",
		"       jop fpga                          whether it is built, and whether the board has it",
		"       jop run ...                       on the board; builds its design if nobody has, and loads it if the",
		"                                         board has another one; with --as-it-is it does neither",
		"       jop debug --board                 the same, for a debugger",
		"       jop <any other command>           as the platform's own jop has it: jop platform help",
		"",
		"jop.toml:",
		"  preset = \"xc7k325tDdr3\"            # the design",
		"  design = \"design.toml\"             # or one of its own, in place of a preset",
		"  switches = [\"cores=2\"]             # what is changed in it",
		"  main = \"src/Hello.java\"            # the program",
		"  src = [\"../library/src\"]           # folders with more of its classes",
		"  system = \"sdr\"                    # of a design with two, each with its own console: the program's",
		"  test = \"test\"                      # the folder with its JUnit 5 tests; this one if nothing is said",
		"  port = \"/dev/ttyACM0\"              # the board's console; without, jop finds it, or asks",
		"  debug-port = \"/dev/ttyACM1\"        # its debugger's line, if it has one of its own");

	/** A mistake of the user's, told in one line. */
	static final class Refused extends RuntimeException {
		private static final long serialVersionUID = 1;

		Refused(String why) {
			super(why);
		}
	}

	private static final List<String> KEYS = List.of("preset", "design", "switches", "main", "src", "system", "test", "port", "debug-port");
	private static final List<String> LISTS = List.of("switches", "src");

	private final Path repository;
	private final Path folder;
	private final Map<String, List<String>> says;

	private Project(Path repository, Path folder) throws IOException {
		this.repository = repository;
		this.folder = folder;
		this.says = read(folder.resolve(FILE));
	}

	public static void main(String[] args) throws Exception {
		try {
			Path repository = Paths.get(System.getProperty("jop.repository"));
			List<String> rest = new ArrayList<>(List.of(args));
			System.exit(run(repository, Paths.get("").toAbsolutePath(), rest));
		} catch (Refused e) {
			System.err.println("jop: " + e.getMessage());
			System.exit(1);
		}
	}

	private static int run(Path repository, Path here, List<String> args) throws Exception {
		String command = args.isEmpty() ? "help" : args.get(0);
		switch (command) {
		case "help": case "-h": case "--help":
			System.out.println(USAGE);
			return 0;
		case "presets":
			Map<String, String> about = args.contains("--about") ? about(repository) : null;
			for (Map.Entry<String, List<String>> b : presets(repository).entrySet()) {
				System.out.println(b.getKey());
				for (String p : b.getValue()) System.out.println("  " + (about == null ? p : String.format("%-26s", p) + about.getOrDefault(p, "\t\t")));
			}
			return 0;
		case "init":
			return init(repository, here, args.subList(1, args.size()));
		default:
		}
		Path folder = here;
		while (folder != null && !Files.isRegularFile(folder.resolve(FILE))) folder = folder.getParent();
		if (folder == null) throw new Refused("no " + FILE + " here or above: jop init <preset> writes one, and jop presets lists them");
		Project project = new Project(repository, folder);
		if (command.equals("design")) return project.design(args.size() > 1 ? args.get(1) : "design.toml");
		if (command.equals("bitstream")) return project.bitstream();
		Path platform = project.platform();
		if ((command.equals("model") || command.equals("microcode") || args.contains("--model")) && !simulates(platform)) {
			throw new Refused("hardware simulation needs Verilator, which is not installed; install it, and this runs. jop sim needs none");
		}
		if (command.equals("make")) {
			System.out.println(platform);
			return 0;
		}
		if (command.equals("settings")) {
			settings(Files.readAllLines(platform.resolve("settings.tsv")));
			return 0;
		}
		if (command.equals("load") && !args.contains("--design") && args.stream().skip(1).noneMatch(a -> a.startsWith("-") && !List.of("--programmer", "--anyway").contains(a))) {
			args.addAll(project.toLoad(platform, args.remove("--anyway")));
		}
		List<String> line = new ArrayList<>(List.of(platform.resolve("jop").toString()));
		if (command.equals("fpga")) {
			Properties built = project.built(platform);
			line.addAll(args);
			if (built != null) line.addAll(List.of("--fingerprint", built.getProperty("fingerprint"), "--timing", built.getProperty("timing")));
			int rc = new ProcessBuilder(line).directory(here.toFile()).inheritIO().start().waitFor();
			// A line of its own, which a plugin that does not know it passes over.
			if (rc == 0 && built != null) System.out.println("repository\t" + (project.isOlder(platform) ? "changed\t" + OLDER : "unchanged"));
			return rc;
		}
		List<String> completed = command.equals("platform") ? args.subList(1, args.size()) : project.completed(args);
		// On a board: with this design in it. --as-it-is runs on whatever it has.
		boolean board = command.equals("run") || List.of("debug", "test").contains(command) && completed.contains("--board") || completed.contains("--port");
		boolean asItIs = completed.remove("--as-it-is");
		if (board && project.one("system") == null) {
			List<String> systems = Jop.systems(platform);
			if (systems.size() > 1) throw new Refused("this design has " + systems.size() + " systems, " + String.join(" and ", systems) + ", each with a console of its own. Say in "
				+ project.folder.resolve(FILE) + " which one the program is for: system = \"" + systems.get(0) + "\"");
		}
		if (board && !asItIs && !project.onPseudoTerminal(completed)) {
			Properties built = project.built(platform);
			if (built == null) {
				String no = project.noBoard(platform);
				if (no == null) {
					System.err.println("jop: this design has not been built for the FPGA yet, which is done now. To run on what the board has: --as-it-is");
					project.bitstream();
					project.toLoad(platform, false);
					built = project.built(platform);
				} else {
					System.err.println("jop: this design has not been built for the FPGA yet, and is not loaded: " + no);
				}
			}
			List<String> check = new ArrayList<>(List.of(platform.resolve("jop").toString(), "load", "--if-needed"));
			if (built != null && "met".equals(built.getProperty("timing"))) {
				if (project.isOlder(platform)) System.err.println("jop: " + OLDER);
				check.addAll(List.of("--design", built.getProperty("file"), "--fingerprint", built.getProperty("fingerprint")));
				int rc = new ProcessBuilder(check).directory(here.toFile()).inheritIO().start().waitFor();
				if (rc != 0) return rc;
			}
		}
		line.addAll(completed);
		return new ProcessBuilder(line).directory(here.toFile()).inheritIO().start().waitFor();
	}

	private static final Pattern ROW = Pattern.compile("\\| `(\\w+)` \\| ([^|]+) \\| ([^|]+) \\| ([^|]+) \\| ([^|]+) \\| (.*) \\|");

	/** For each preset, after a tab each: memory, clock and cores; what ran on its board; what it is. From the page that check-docs-facts.py holds to the presets. */
	private static Map<String, String> about(Path repository) throws IOException {
		Map<String, String> all = new LinkedHashMap<>();
		for (String line : Files.readAllLines(repository.resolve("docs/architecture/system-configuration.md"))) {
			Matcher m = ROW.matcher(line);
			if (!m.matches()) continue;
			String what = m.group(6).replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1").replaceAll("[`*]", "");
			all.put(m.group(1), String.format("\t%-28s\t%-26s\t%s", m.group(2) + ", " + m.group(3) + " MHz, " + m.group(4) + (m.group(4).equals("1") ? " core" : " cores"), m.group(5), what));
		}
		return all;
	}

	/** The presets there are, by the boards they are for. */
	private static Map<String, List<String>> presets(Path repository) throws IOException {
		Map<String, List<String>> all = new LinkedHashMap<>();
		try (Stream<Path> files = Files.walk(repository.resolve("presets"), 2)) {
			files.filter(f -> f.toString().endsWith(".toml")).sorted().forEach(f ->
				all.computeIfAbsent(f.getParent().getFileName().toString(), k -> new ArrayList<>())
					.add(f.getFileName().toString().replace(".toml", "")));
		}
		return all;
	}

	private static int init(Path repository, Path here, List<String> args) throws IOException {
		if (args.isEmpty()) throw new Refused("for which design? jop init <preset> [<switch>...]; jop presets lists them");
		Path file = here.resolve(FILE);
		if (Files.exists(file)) throw new Refused(file + " is there already");
		known(repository, args.get(0));
		StringBuilder text = new StringBuilder("# A project for JOP; `jop help` says what can be in here.\npreset = " + quoted(args.get(0)) + "\n");
		if (args.size() > 1) text.append("switches = [").append(args.subList(1, args.size()).stream().map(Project::quoted).collect(Collectors.joining(", "))).append("]\n");
		// The program, if there is one to be seen.
		List<Path> mains;
		try (Stream<Path> files = Files.walk(here, 8)) {
			mains = files.filter(f -> f.toString().endsWith(".java") && isMain(f)).limit(2).toList();
		}
		if (mains.size() == 1) text.append("main = ").append(quoted(here.relativize(mains.get(0)).toString())).append("\n");
		Files.writeString(file, text);
		System.out.println(file + (mains.size() == 1 ? "" : "  names no program yet: add main = \"<file>.java\""));
		return 0;
	}

	/** What jop.config.SwitchSettings has written, for reading. */
	private static void settings(List<String> lines) {
		System.out.println("For jop.toml: switches = [\"cores=2\", ...]; one that is only yes or no is its name alone.");
		for (String line : lines) {
			if (line.startsWith("#")) continue;
			String[] f = line.split("\t", -1);
			String at = String.format("%-10s %-12s", f[0], f[3]) + (f[2].equals(f[3]) ? "" : " (else " + f[2] + ")");
			String can = !f[7].isEmpty() ? "cannot be set: " + f[7] : f[5] + (f[4].equals("yes") ? (f[5].isEmpty() ? "" : ", ") + "or another" : "");
			System.out.println("\n" + at + "  " + can + "\n    " + f[1] + ". " + f[6] + ".");
		}
	}

	private static final Pattern MAIN = Pattern.compile("\\bstatic\\s+(final\\s+)?void\\s+main\\s*\\(");

	private static boolean isMain(Path f) {
		try {
			return MAIN.matcher(Files.readString(f)).find();
		} catch (IOException e) {
			return false;
		}
	}

	private static void known(Path repository, String preset) throws IOException {
		if (presets(repository).values().stream().noneMatch(p -> p.contains(preset))) {
			throw new Refused("the repository has no preset " + preset + "; jop presets lists them");
		}
	}

	private static String quoted(String s) {
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	// ---- jop.toml: a key, and a string or a list of strings ----

	private static final Pattern LINE = Pattern.compile("([\\w-]+)\\s*=\\s*(\\[.*\\]|\"(?:[^\"\\\\]|\\\\.)*\")\\s*(#.*)?");
	private static final Pattern STRING = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

	private static Map<String, List<String>> read(Path file) throws IOException {
		Map<String, List<String>> all = new LinkedHashMap<>();
		int number = 0;
		for (String line : Files.readAllLines(file)) {
			++number;
			String at = file + ":" + number + ": ";
			line = line.strip();
			if (line.isEmpty() || line.startsWith("#")) continue;
			Matcher m = LINE.matcher(line);
			if (!m.matches()) throw new Refused(at + "a line is <key> = \"<text>\" or <key> = [\"<text>\", ...]");
			String key = m.group(1);
			if (!KEYS.contains(key)) throw new Refused(at + "there is no '" + key + "'; there are " + String.join(", ", KEYS));
			if (all.containsKey(key)) throw new Refused(at + key + " is there twice");
			if (m.group(2).startsWith("[") != LISTS.contains(key)) throw new Refused(at + key + (LISTS.contains(key) ? " is a list, in [ ]" : " is one, not a list"));
			List<String> values = new ArrayList<>();
			for (Matcher s = STRING.matcher(m.group(2)); s.find();) values.add(s.group(1).replaceAll("\\\\(.)", "$1"));
			all.put(key, values);
		}
		if (all.containsKey("preset") && all.containsKey("design")) throw new Refused(file + ": a preset or a design, not both");
		if (!all.containsKey("preset") && !all.containsKey("design")) throw new Refused(file + " names no preset and no design");
		return all;
	}

	private String one(String key) {
		return says.containsKey(key) ? says.get(key).get(0) : null;
	}

	/** The command with what jop.toml says and the command line leaves out. */
	private List<String> completed(List<String> args) {
		List<String> all = new ArrayList<>(args);
		String command = all.get(0);
		boolean onBoard = command.equals("run") || List.of("debug", "test").contains(command) && all.contains("--board");
		if (onBoard && !all.contains("--port") && one("port") != null) {
			all.addAll(List.of("--port", one("port")));
			if (command.equals("debug") && one("debug-port") != null && !all.contains("--debug-port")) all.addAll(List.of("--debug-port", one("debug-port")));
		}
		if (command.equals("test") && !all.contains("--tests")) {
			Path tests = folder.resolve(one("test") == null ? "test" : one("test"));
			if (!Files.isDirectory(tests)) throw new Refused("the project's tests are in " + tests + ", or where test = \"...\" says, and there is no such folder");
			all.addAll(List.of("--tests", tests.toString()));
			if (one("main") != null) all.addAll(List.of("--program", folder.resolve(one("main")).toString()));
			for (String s : says.getOrDefault("src", List.of())) all.addAll(List.of("--src", folder.resolve(s).normalize().toString()));
		}
		boolean program = List.of("build", "sim", "model", "microcode", "debug", "run", "eclipse").contains(command) && (!all.contains("--board") || command.equals("debug"));
		if (program && all.stream().noneMatch(a -> a.endsWith(".java") || a.endsWith(".jop"))) {
			if (one("main") == null) throw new Refused("which program? main = \"...\" in " + folder.resolve(FILE) + ", or name it");
			all.add(1, folder.resolve(one("main")).toString());
			for (String s : says.getOrDefault("src", List.of())) all.addAll(List.of("--src", folder.resolve(s).normalize().toString()));
		}
		return all;
	}

	// ---- a design of its own ----

	/** From the preset jop.toml names to a copy of its file, which jop.toml then names. */
	private int design(String name) throws IOException {
		if (one("design") != null) throw new Refused("the project has a design of its own already: " + folder.resolve(one("design")));
		if (!OWN.matcher(name).matches()) throw new Refused(name + ": a design's file is called <name>.toml, of letters, digits and _");
		known(repository, one("preset"));
		Path file = folder.resolve(name);
		if (Files.exists(file)) throw new Refused(file + " is there already");
		Path preset;
		try (Stream<Path> files = Files.walk(repository.resolve("presets"), 2)) {
			preset = files.filter(f -> f.endsWith(one("preset") + ".toml")).findFirst().get();
		}
		Files.write(file, Files.readAllBytes(preset));
		Path toml = folder.resolve(FILE);
		Files.writeString(toml, Files.readString(toml).replaceFirst("(?m)^\\s*preset\\s*=\\s*\"[^\"]*\"", Matcher.quoteReplacement("design = " + quoted(name))));
		System.out.println(file);
		return 0;
	}

	private static final Pattern OWN = Pattern.compile("[A-Za-z]\\w*\\.toml");

	/**
	 * The design's file as the build is given it: a copy with the project in its name, which is
	 * the name of what is built, in a repository that other projects have a design.toml for too.
	 */
	private Path given(Path own) throws IOException {
		Path file = folder.resolve(one("design"));
		if (!Files.isRegularFile(file)) throw new Refused(file + " is not there; jop design writes one, if jop.toml names a preset");
		String name = file.getFileName().toString();
		if (!OWN.matcher(name).matches()) throw new Refused(name + ": a design's file is called <name>.toml, of letters, digits and _");
		Path copy = own.resolve("design").resolve(name.replace(".toml", String.format("_%08x.toml", file.toRealPath().toString().hashCode())));
		byte[] text = Files.readAllBytes(file);
		if (!Files.exists(copy) || !java.util.Arrays.equals(text, Files.readAllBytes(copy))) {
			Files.createDirectories(copy.getParent());
			Files.write(copy, text);
		}
		return copy;
	}

	// ---- its FPGA design ----

	/** make's words for this project's design, by the one recipe that there is for every design. */
	private ProcessBuilder recipe(String... goals) throws IOException {
		Path given = one("design") == null ? null : given(folder.resolve(".jop"));
		if (given == null) known(repository, one("preset"));
		List<String> line = new ArrayList<>(List.of("make", "--no-print-directory", "-C", repository.resolve("fpga/design").toString()));
		line.addAll(List.of(goals));
		line.add("CFG=" + called(given));
		ProcessBuilder make = new ProcessBuilder(line);
		if (given != null) make.environment().put("JOP_DESIGN", given.toString()); else make.environment().remove("JOP_DESIGN");
		return make;
	}

	/** Its preset, or its own file's name, and its switches. */
	private String called(Path given) {
		return ((given == null ? one("preset") : given.getFileName().toString().replace(".toml", "")) + " " + String.join(" ", switches())).trim();
	}

	/** One that is only set is its name alone. Written as jop settings shows it, debug=yes, it is the same design. */
	private List<String> switches() {
		List<String> all = new ArrayList<>();
		for (String s : says.getOrDefault("switches", List.of())) {
			if (s.endsWith("=no")) throw new Refused(FILE + ": " + s + ": take " + s.substring(0, s.length() - 3) + " out of the switches, and it is at the design's own");
			all.add(s.endsWith("=yes") ? s.substring(0, s.length() - 4) : s);
		}
		return all;
	}

	/** What the scripts of fpga/ say of a program that is not there. */
	private static final Pattern MISSING = Pattern.compile("(?:find_tool|on_a_screen|make_ip): (.*)");

	/** Built by the FPGA maker's tools: half an hour, where the rest takes a minute. */
	private int bitstream() throws Exception {
		System.err.println("jop: building the FPGA design of " + called(one("design") == null ? null : given(folder.resolve(".jop"))) + "; ten to thirty minutes, if there is something new");
		Process make = recipe("bitstream").inheritIO().redirectError(ProcessBuilder.Redirect.PIPE).start();
		// What is missing on this computer is said in one line by what looked for it, and make has more to say after that.
		String missing = null;
		try (var said = make.errorReader()) {
			for (String line; (line = said.readLine()) != null;) {
				System.err.println(line);
				Matcher m = MISSING.matcher(line);
				if (m.matches()) missing = m.group(1);
			}
		}
		if (make.waitFor() == 0) return 0;
		throw new Refused(missing != null ? missing : "the design is not built; what the tools say is above");
	}

	/** A simulated board, which has its design for good. */
	private boolean onPseudoTerminal(List<String> args) throws IOException {
		int i = args.indexOf("--port");
		if (i < 0 || i + 1 == args.size()) return false;
		Path p = Path.of(args.get(i + 1));
		return Files.exists(p) && p.toRealPath().startsWith("/dev/pts");
	}

	/** build/<config>, where fpga/design builds this design. */
	private Path builtIn(Path platform) {
		// The platform's folder has the design's name, as build/ has.
		return repository.resolve("build").resolve(platform.getFileName().toString().replaceFirst("^jop-", ""));
	}

	private static final String OLDER = "the repository has changed since this design was built; jop bitstream builds it again, if it is another design";

	/** What a design for the FPGA is made from, with what is written by hand for its board (design.mk). Not its Java, which
	 *  a platform is made of as well: that is in a bitstream only if its memory is block RAM. */
	private static final List<String> DESIGN = List.of("spinalhdl/src/main", "hardware/src/main", "boards", "presets", "components", "asm",
		"java/tools/src/com/jopdesign/tools/Jopa.java", "fpga/design", "fpga/closure.mk", "fpga/scripts/fingerprint.py");
	private static final List<String> EMBEDDED = List.of("java/runtime", "java/tools/src", "java/apps");

	/**
	 * Whether something that a design is made from is newer than what was built of it. That it would be another design now
	 * is not known by this, and is asked of sbt by jop bitstream: in half a minute, which is too long for every run.
	 * What is built has the time at which building it began (fpga/design/Makefile).
	 */
	private boolean isOlder(Path platform) throws IOException {
		Path at = builtIn(platform);
		List<String> parts = new ArrayList<>(DESIGN);
		for (String f : named(at.resolve("design.mk"), "BY_HAND")) parts.add(f.replace("$(REPO_ROOT)/", ""));
		if (!named(at.resolve("rtl/embedded-image.mk"), "JOP_EMBEDDED_IMAGE").isEmpty()) parts.addAll(EMBEDDED);
		long newest = newest(parts);
		if (one("design") != null) newest = Math.max(newest, changed(given(folder.resolve(".jop"))));
		return newest > changed(at.resolve("bitstream.properties"));
	}

	/** The words that a makefile's line gives this name. */
	private static List<String> named(Path makefile, String name) throws IOException {
		if (!Files.isRegularFile(makefile)) return List.of();
		Matcher m = Pattern.compile("(?m)^" + name + "\\s*:?=[ \\t]*(\\S.*)$").matcher(Files.readString(makefile));
		return m.find() ? List.of(m.group(1).trim().split("\\s+")) : List.of();
	}

	/** What fpga/design has built of this design, bitstream.properties, or null: its file, fingerprint and timing. */
	private Properties built(Path platform) throws IOException {
		Path is = builtIn(platform).resolve("bitstream.properties");
		if (!Files.isRegularFile(is)) return null;
		Properties p = new Properties();
		try (var in = Files.newBufferedReader(is)) { p.load(in); }
		return Files.isRegularFile(Path.of(p.getProperty("file", "none"))) ? p : null;
	}

	/** Why no board can be loaded with this design, or null if one can: then it is worth half an hour to build it. */
	private String noBoard(Path platform) throws Exception {
		Process p = new ProcessBuilder(platform.resolve("jop").toString(), "fpga").redirectError(ProcessBuilder.Redirect.INHERIT).start();
		String said = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		p.waitFor();
		Matcher m = Pattern.compile("(?m)^board\tunknown\t(.*?)(\\\\n.*)?$").matcher(said);
		return !m.find() ? "its board cannot be asked" : m.group(1).equals(Jop.NOT_BUILT) ? null : m.group(1);
	}

	/** For jop load, and for a run on a board that has another design. */
	private List<String> toLoad(Path platform, boolean anyway) throws IOException {
		Properties p = built(platform);
		if (p == null) throw new Refused("this design has not been built for the FPGA yet: jop bitstream does it, in ten to thirty minutes");
		if (!"met".equals(p.getProperty("timing"))) {
			String why = "this design misses its timing (" + p.getProperty("slack", "") + "): it may compute wrongly, or not start";
			if (!anyway) throw new Refused(why + ". jop load --anyway loads it all the same");
			System.err.println("jop: " + why);
		}
		if (isOlder(platform)) System.err.println("jop: " + OLDER);
		return List.of("--design", p.getProperty("file"), "--fingerprint", p.getProperty("fingerprint"));
	}

	// ---- its platform ----

	/** All that a platform is made of. */
	private static final List<String> PARTS = List.of("spinalhdl/src/main", "hardware/src/main", "boards", "presets", "components", "asm/src",
		"java/runtime", "java/fat32", "java/net", "java/junit", "java/tools/src", "java/platform", "java/Makefile", "java/config.mk", "java/platform.mk", "java/model.mk", "fpga/scripts/platform_library.py", "fpga/scripts/platform_design.py", "build.sbt");

	/** When the newest file in these was changed. */
	private long newest(List<String> parts) throws IOException {
		long newest = 0;
		for (String part : parts) {
			Path p = repository.resolve(part);
			if (!Files.exists(p)) continue;
			try (Stream<Path> files = Files.find(p, 99, (f, a) -> a.isRegularFile() && !f.toString().contains(File.separator + "target" + File.separator))) {
				newest = Math.max(newest, files.mapToLong(Project::changed).max().orElse(0));
			} catch (UncheckedIOException e) {
				throw e.getCause();
			}
		}
		return newest;
	}

	private static long changed(Path f) {
		try {
			return Files.readAttributes(f, BasicFileAttributes.class).lastModifiedTime().toMillis();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private Path platform() throws Exception {
		Path own = folder.resolve(".jop");
		Path given = one("design") == null ? null : given(own);
		if (given == null) known(repository, one("preset"));
		String design = called(given);
		Path record = own.resolve("made.properties");
		Properties made = new Properties();
		if (Files.exists(record)) try (var in = Files.newBufferedReader(record)) { made.load(in); }
		// Before it is made: what changes meanwhile is seen the next time.
		long newest = Math.max(newest(PARTS), given == null ? 0 : changed(given));
		Path platform = own.resolve(made.getProperty("platform", "none"));
		String system = one("system") == null ? "" : one("system");
		if (design.equals(made.getProperty("design")) && system.equals(made.getProperty("system", "")) && Files.isRegularFile(platform.resolve("jop"))
			&& Long.parseLong(made.getProperty("newest", "0")) >= newest
			// Verilator can have been installed since.
			&& (simulates(platform) || !on("verilator"))) return platform;

		System.err.println("jop: making the platform of " + (given == null ? design : one("design")) + (Files.exists(record) ? ", which has changed" : "") + "; about a minute");
		Files.createDirectories(own);
		Files.writeString(own.resolve(".gitignore"), "*\n");
		boolean model = on("verilator");
		if (!model) System.err.println("jop: without hardware simulation, for Verilator is not installed");
		Path log = own.resolve("make.log");
		ProcessBuilder make = new ProcessBuilder("make", "-C", repository.resolve("java").toString(), "platform", "JOP_PRESET=" + design, "DESIGN=no", "MODEL=" + (model ? "yes" : "no"), "JOP_SYSTEM=" + system);
		if (given != null) make.environment().put("JOP_DESIGN", given.toString()); else make.environment().remove("JOP_DESIGN");
		// The microcode first, which a fresh clone has not; nothing is done if it is there.
		int rc = new ProcessBuilder("make", "-C", repository.resolve("asm").toString(), "all").redirectErrorStream(true).redirectOutput(log.toFile()).start().waitFor();
		if (rc == 0) rc = make.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start().waitFor();
		String said = Files.readString(log);
		if (given != null) said = said.replace(given.toString(), folder.resolve(one("design")).toString());
		Matcher tar = Pattern.compile("(?m)^=== (\\S+\\.tar\\.gz): .*unpacks to (\\S+)/$").matcher(said);
		if (rc != 0 || !tar.find()) {
			// What the design refuses is in its own words.
			String why = Stream.of(said.split("\n")).filter(l -> l.contains("Exception: ")).map(l -> l.replaceFirst(".*Exception: ", "").replace("requirement failed: ", "")).findFirst().orElse(null);
			throw new Refused(why != null ? why : "it cannot be made; " + log + " says why:\n" + Stream.of(said.split("\n")).skip(Math.max(0, said.split("\n").length - 8)).collect(Collectors.joining("\n")));
		}
		Path fresh = Files.createTempDirectory(own, "new");
		if (new ProcessBuilder("tar", "-C", fresh.toString(), "-xzf", tar.group(1)).inheritIO().start().waitFor() != 0) throw new Refused(tar.group(1) + " cannot be unpacked");
		Path at = own.resolve(tar.group(2));
		if (Files.exists(at)) delete(at);
		Files.move(fresh.resolve(tar.group(2)), at);
		Files.delete(fresh);
		made.setProperty("design", design);
		made.setProperty("system", system);
		made.setProperty("platform", tar.group(2));
		made.setProperty("newest", Long.toString(newest));
		try (var out = Files.newBufferedWriter(record)) { made.store(out, "what is made here, by jop"); }
		return at;
	}

	private static boolean simulates(Path platform) {
		return Files.isRegularFile(platform.resolve("model/jop-model"));
	}

	private static boolean on(String program) throws IOException, InterruptedException {
		try {
			Process p = new ProcessBuilder(program, "--version").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			return p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0;
		} catch (IOException e) {
			return false;
		}
	}

	private static void delete(Path folder) throws IOException {
		try (Stream<Path> all = Files.walk(folder)) {
			for (Path p : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
		}
	}
}
