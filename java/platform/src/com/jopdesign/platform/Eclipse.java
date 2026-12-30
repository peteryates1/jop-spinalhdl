// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes an Eclipse project around a program (status item 224, step 5.7). Eclipse needs
 * nothing installed for it: the project has the platform's library where another has a
 * JRE, so the editor knows what JOP has and marks what it has not; and its launches are
 * ordinary ones, of this platform's command and of Eclipse's debugger.
 */
final class Eclipse {

	/** Of the .project files written here, which another run may write anew. */
	private static final String MARK = "Written by jop eclipse";

	/** Where Eclipse puts the classes it compiles. It empties that folder when it cleans the
	 *  project, so it must be one nobody has; and nothing reads them: jop build compiles. */
	private static final String OUTPUT = ".eclipse-classes";

	private static final String LAUNCHES = "launches";

	/** What a launch passes on to the command besides the program. */
	static final class Options {
		/** Further source folders, and what goes with them on the command line. */
		List<Path> src = new ArrayList<>();
		List<String> build = new ArrayList<>();
		/** The board's console, or null for the simulator alone. */
		String port;
		/** The debugger's own line, if the design has one. */
		String debugPort;
		/** openFPGALoader's options, as one line. */
		String load = "";
		int listen = 8000;
	}

	private final Path home;
	private final Options options;
	private final Path project;
	private final Path root;
	private final String name;
	private final String program;
	private final String main;

	/** @param root the folder the program's packages start in */
	Eclipse(Path home, Path root, Path main, Options options) {
		this.home = home.toAbsolutePath().normalize();
		this.root = root;
		this.options = options;
		// The usual layout has the sources in src/, and the project around it.
		this.project = root.endsWith("src") && root.getParent().getFileName() != null ? root.getParent() : root;
		this.name = project.getFileName() == null ? "jop" : project.getFileName().toString();
		this.main = slashes(project.relativize(main.toAbsolutePath().normalize()));
		this.program = main.getFileName().toString().replace(".java", "");
	}

	/** The project's folder, or null if there is a project already that was not written here. */
	Path write(List<Path> libraries) throws IOException {
		Path description = project.resolve(".project");
		if (Files.exists(description) && !read(description).contains(MARK)) return null;
		Files.createDirectories(project.resolve(".settings"));
		Files.createDirectories(project.resolve(LAUNCHES));

		StringBuilder classpath = new StringBuilder("<classpath>\n");
		StringBuilder links = new StringBuilder();
		// Eclipse has no source folder inside another unless that one leaves it out.
		StringBuilder out = new StringBuilder();
		if (root.equals(project)) {
			exclude(out, OUTPUT);
			exclude(out, LAUNCHES);
		}
		StringBuilder further = new StringBuilder();
		for (Path given : options.src) {
			Path folder = given.toAbsolutePath().normalize();
			if (folder.equals(root)) continue;
			String path;
			if (folder.startsWith(project)) {
				path = slashes(project.relativize(folder));
				if (folder.startsWith(root)) exclude(out, slashes(root.relativize(folder)));
			} else {
				path = folder.getFileName() + "-" + Integer.toHexString(folder.toString().hashCode());
				links.append("\t\t<link>\n\t\t\t<name>").append(xml(path)).append("</name>\n\t\t\t<type>2</type>\n\t\t\t<location>")
					.append(xml(slashes(folder))).append("</location>\n\t\t</link>\n");
				if (root.equals(project)) exclude(out, path);
			}
			further.append("\t<classpathentry kind=\"src\" path=\"").append(xml(path)).append("\"/>\n");
		}
		classpath.append("\t<classpathentry ").append(out.length() > 0 ? "excluding=\"" + xml(out.toString()) + "\" " : "")
			.append("kind=\"src\" path=\"").append(root.equals(project) ? "" : "src").append("\"/>\n").append(further);
		// In the place of a JRE. java.lang is in the first.
		for (Path library : libraries) {
			classpath.append("\t<classpathentry kind=\"lib\" path=\"").append(xml(slashes(library.toAbsolutePath().normalize())))
				.append("\" sourcepath=\"").append(xml(slashes(home.resolve("src.zip")))).append("\"/>\n");
		}
		classpath.append("\t<classpathentry kind=\"output\" path=\"" + OUTPUT + "\"/>\n</classpath>\n");

		put(description, "<projectDescription>\n\t<name>" + xml(name) + "</name>\n\t<comment>" + MARK + ", for " + xml(home.toString()) + "</comment>\n"
			+ "\t<projects/>\n\t<buildSpec>\n\t\t<buildCommand>\n\t\t\t<name>org.eclipse.jdt.core.javabuilder</name>\n\t\t\t<arguments/>\n\t\t</buildCommand>\n\t</buildSpec>\n"
			+ "\t<natures>\n\t\t<nature>org.eclipse.jdt.core.javanature</nature>\n\t</natures>\n"
			+ (links.length() > 0 ? "\t<linkedResources>\n" + links + "\t</linkedResources>\n" : "") + "</projectDescription>\n");
		put(project.resolve(".classpath"), classpath.toString());
		Files.write(project.resolve(".settings/org.eclipse.jdt.core.prefs"), String.join("\n",
			"eclipse.preferences.version=1",
			"org.eclipse.jdt.core.builder.resourceCopyExclusionFilter=*",
			"org.eclipse.jdt.core.compiler.codegen.targetPlatform=1.8",
			"org.eclipse.jdt.core.compiler.source=1.8", "").getBytes(StandardCharsets.UTF_8));

		// As jop build reads them.
		Files.write(project.resolve(".settings/org.eclipse.core.resources.prefs"),
			"eclipse.preferences.version=1\nencoding/<project>=UTF-8\n".getBytes(StandardCharsets.UTF_8));

		String what = name + " " + program;
		command(what + " build", "build", "-o", program + ".jop");
		command(what + " simulate", "sim");
		debug(what + " debug in the simulator");
		if (options.port != null) {
			if (Files.isDirectory(home.resolve("fpga"))) tool(name + " load the FPGA", "load" + (options.load.isEmpty() ? "" : " " + options.load), true);
			command(what + " run on the board", "run", "--port", options.port);
			if (options.debugPort == null) debug(what + " debug on the board", "--port", options.port);
			else debug(what + " debug on the board", "--port", options.port, "--debug-port", options.debugPort);
		}
		return project;
	}

	private static void exclude(StringBuilder all, String folder) {
		all.append(all.length() > 0 ? "|" : "").append(folder).append('/');
	}

	/** A launch of the platform's command with this program. */
	private void command(String title, String command, String... args) throws IOException {
		tool(title, arguments(command, args), true);
	}

	private String arguments(String command, String... args) {
		StringBuilder line = new StringBuilder(command).append(' ').append(quoted(main));
		for (String a : options.build) line.append(' ').append(quoted(a));
		for (String a : args) line.append(' ').append(quoted(a));
		return line.toString();
	}

	/**
	 * Debugging takes two: jop debug, which waits for a debugger, and Eclipse's. The launch
	 * is a group that starts the one, and the other when the first says it waits. The two
	 * are not in Eclipse's menus.
	 */
	private void debug(String title, String... args) throws IOException {
		String waits = title + " (jop debug)";
		String attaches = title + " (attach)";
		List<String> all = new ArrayList<>(List.of(args));
		if (options.listen != 8000) all.addAll(List.of("--listen", Integer.toString(options.listen)));
		tool(waits, arguments("debug", all.toArray(new String[0])), false);
		put(launch(attaches), "<launchConfiguration type=\"org.eclipse.jdt.launching.remoteJavaApplication\">\n"
			+ flag("org.eclipse.debug.ui.private", true)
			+ flag("org.eclipse.jdt.launching.ALLOW_TERMINATE", true)
			+ map("org.eclipse.jdt.launching.CONNECT_MAP", "hostname", "localhost", "port", Integer.toString(options.listen))
			+ text("org.eclipse.jdt.launching.PROJECT_ATTR", name)
			+ "</launchConfiguration>\n");
		put(launch(title), "<launchConfiguration type=\"org.eclipse.debug.core.groups.GroupLaunchConfigurationType\">\n"
			+ element(0, waits, "run", "OUTPUT_REGEXP", "Listening for transport")
			+ element(1, attaches, "debug", "NONE", "")
			+ list("org.eclipse.debug.ui.favoriteGroups", "org.eclipse.debug.ui.launchGroup.debug")
			+ "</launchConfiguration>\n");
	}

	private static String element(int i, String name, String mode, String action, String parameter) {
		String of = "org.eclipse.debug.core.launchGroup." + i + ".";
		return text(of + "action", action) + (parameter.isEmpty() ? "" : text(of + "actionParam", parameter))
			+ flag(of + "enabled", true) + text(of + "mode", mode) + text(of + "name", name);
	}

	private void tool(String title, String arguments, boolean shown) throws IOException {
		boolean windows = java.io.File.separatorChar == '\\';
		put(launch(title), "<launchConfiguration type=\"org.eclipse.ui.externaltools.ProgramLaunchConfigurationType\">\n"
			+ (shown ? list("org.eclipse.debug.ui.favoriteGroups", "org.eclipse.ui.externaltools.launchGroup") : flag("org.eclipse.debug.ui.private", true))
			// The Java this runs on: an Eclipse started from a menu may know of none.
			+ map("org.eclipse.debug.core.environmentVariables", "JAVA_HOME", System.getProperty("java.home"))
			+ text("org.eclipse.ui.externaltools.ATTR_LOCATION", home.resolve(windows ? "jop.bat" : "jop").toString())
			+ text("org.eclipse.ui.externaltools.ATTR_TOOL_ARGUMENTS", arguments)
			+ text("org.eclipse.ui.externaltools.ATTR_WORKING_DIRECTORY", "${workspace_loc:/" + name + "}")
			+ "</launchConfiguration>\n");
	}

	private Path launch(String title) {
		return project.resolve(LAUNCHES).resolve(title + ".launch");
	}

	private static String text(String key, String value) {
		return "\t<stringAttribute key=\"" + key + "\" value=\"" + xml(value) + "\"/>\n";
	}

	private static String flag(String key, boolean value) {
		return "\t<booleanAttribute key=\"" + key + "\" value=\"" + value + "\"/>\n";
	}

	private static String list(String key, String value) {
		return "\t<listAttribute key=\"" + key + "\">\n\t\t<listEntry value=\"" + xml(value) + "\"/>\n\t</listAttribute>\n";
	}

	private static String map(String key, String... entries) {
		StringBuilder all = new StringBuilder("\t<mapAttribute key=\"" + key + "\">\n");
		for (int i = 0; i < entries.length; i += 2) all.append("\t\t<mapEntry key=\"").append(entries[i]).append("\" value=\"").append(xml(entries[i + 1])).append("\"/>\n");
		return all + "\t</mapAttribute>\n";
	}

	private static String quoted(String argument) {
		return argument.contains(" ") ? '"' + argument + '"' : argument;
	}

	private static String slashes(Path p) {
		return p.toString().replace('\\', '/');
	}

	private static String xml(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	private static String read(Path file) throws IOException {
		return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
	}

	private static void put(Path file, String body) throws IOException {
		Files.write(file, ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + body).getBytes(StandardCharsets.UTF_8));
	}
}
