#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
"""The projects `jop eclipse` writes, in Eclipse itself (status item 224, step 5.7).

    check-eclipse.py <platform folder> <eclipse folder> [--port <serial port>]

Eclipse is started on a screen nobody sees, with java/platform/test/eclipse/Driver.java
inside it, which does what someone at the keyboard would: imports a project, looks at the
errors, starts the launches, sets breakpoints, steps, reads and changes variables. What it
finds is compared with what is written here. The driver is a plug-in for this test alone:
it is in a configuration of its own, and the Eclipse given is only read.

PROVED RED 2026-12-28 with each of these left out of what jop eclipse writes: the
encoding, the filter for other files, the Java level, JAVA_HOME, the wait for jop debug,
the parts of the group and that they are not shown, quotes, the working folder, the
library's source, the menus, the right to end the program, what a flat project excludes,
the refusal to write over another's project; and with the type of a constant string's
characters taken from its handle, which has none.

With --port the program is run and debugged on the board whose console that is, which has
to hold the platform's design.
"""
import glob
import os
import re
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.realpath(__file__))
TESTS = os.path.normpath(os.path.join(HERE, "../../java/platform/test"))


def bundles(eclipse):
    """Every plug-in of this Eclipse, some in two versions: (name, version) -> (path, start level, started)."""
    info = os.path.join(eclipse, "configuration/org.eclipse.equinox.simpleconfigurator/bundles.info")
    found = {}
    for line in open(info):
        if line.startswith("#") or not line.strip():
            continue
        name, version, where, level, started = line.strip().split(",")
        # What updates Eclipse asks things at a time of its own.
        if name.startswith("org.eclipse.oomph") or name == "org.eclipse.equinox.p2.ui.sdk.scheduler":
            continue
        # What is relative is so to the Eclipse folder as it was named at its making: /opt or a link to it.
        path = os.path.normpath(os.path.join(eclipse, where.replace("file:", "")))
        found[name, version] = (path, level, started)
    return found


def prepare(eclipse, work):
    """A configuration of its own, with the driver beside Eclipse's plug-ins; Eclipse's folder is left alone."""
    all_of = bundles(eclipse)
    one = {name: where for (name, _), (where, _, _) in all_of.items()}
    path = []
    for where, _, _ in all_of.values():
        if os.path.isdir(where):
            path += [where] + glob.glob(where + "/*.jar")
        else:
            path.append(where)
    classes = os.path.join(work, "classes")
    os.makedirs(classes)
    subprocess.run(["javac", "--release", "17", "-proc:none", "-nowarn", "-cp", ":".join(path), "-d", classes,
                    os.path.join(TESTS, "eclipse/Driver.java")], check=True)
    jar = os.path.join(work, "driver_1.0.0.jar")
    needs = "org.eclipse.ui org.eclipse.core.runtime org.eclipse.core.resources org.eclipse.debug.core org.eclipse.debug.ui org.eclipse.ui.console org.eclipse.jdt.core org.eclipse.jdt.debug org.eclipse.swt org.eclipse.jface org.eclipse.jface.text org.eclipse.text".split()
    with zipfile.ZipFile(jar, "w") as z:
        z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nBundle-ManifestVersion: 2\nBundle-SymbolicName: driver;singleton:=true\n"
                   "Bundle-Version: 1.0.0\nBundle-RequiredExecutionEnvironment: JavaSE-17\nRequire-Bundle: " + ",\n ".join(needs) + "\n")
        z.writestr("plugin.xml", '<?xml version="1.0"?><?eclipse version="3.4"?><plugin><extension point="org.eclipse.ui.startup"><startup class="driver.Driver"/></extension></plugin>')
        for c in glob.glob(classes + "/driver/*.class"):
            z.write(c, "driver/" + os.path.basename(c))
    conf = os.path.join(work, "configuration")
    inner = os.path.join(conf, "org.eclipse.equinox.simpleconfigurator")
    os.makedirs(inner)
    with open(os.path.join(inner, "bundles.info"), "w") as f:
        f.write("#version=1\n")
        for (name, version), (where, level, started) in all_of.items():
            f.write(f"{name},{version},file:{where},{level},{started}\n")
        f.write(f"driver,1.0.0,file:{jar},4,false\n")
    osgi = one["org.eclipse.osgi"]
    with open(os.path.join(conf, "config.ini"), "w") as f:
        f.write("eclipse.application=org.eclipse.ui.ide.workbench\neclipse.product=org.eclipse.platform.ide\nosgi.bundles.defaultStartLevel=4\n"
                f"osgi.framework=file\\:{osgi}\nosgi.bundles=reference\\:file\\:{one['org.eclipse.equinox.simpleconfigurator']}@1\\:start\n"
                f"org.eclipse.equinox.simpleconfigurator.configUrl=file\\:{inner}/bundles.info\n"
                "osgi.framework.extensions=" + (f"reference\\:file\\:{one['org.eclipse.osgi.compatibility.state']}" if "org.eclipse.osgi.compatibility.state" in one else "") + "\n")
    return conf, one["org.eclipse.equinox.launcher"]


def fail(what):
    print(f"FAIL: {what}")
    sys.exit(1)


# An act of the driver's, and under it, set in, what it has to answer: all of it, unless
# it begins with "...", which stands for lines before it. @name is a line of Debuggee.java.
SESSION = """
newest
menu org.eclipse.debug.ui.launchGroup.debug
import WORK/my hello
compile
  error Bad.java:3 java.io.File cannot be resolved to a type
  error Bad.java:4 var cannot be resolved to a type
source java.lang.StringBuilder
  there
launches
  my hello Bad build [Program]
  my hello Bad debug in the simulator [Launch Group]
  my hello Bad simulate [Program]
  my hello Debuggee build [Program]
  my hello Debuggee debug in the simulator [Launch Group]
  my hello Debuggee simulate [Program]
  my hello Forever build [Program]
  my hello Forever debug in the simulator [Launch Group]
  my hello Forever simulate [Program]
context debug launches/my hello Debuggee debug in the simulator.launch
  &1 my hello Debuggee debug in the simulator
  De&bug Configurations...
context run launches/my hello Debuggee simulate.launch
  &1 my hello Debuggee simulate
  Ru&n Configurations...
menu org.eclipse.debug.ui.launchGroup.debug
  my hello Bad debug in the simulator
  my hello Debuggee debug in the simulator
  my hello Forever debug in the simulator
menu org.eclipse.ui.externaltools.launchGroup
  my hello Bad build
  my hello Bad simulate
  my hello Debuggee build
  my hello Debuggee simulate
  my hello Forever build
  my hello Forever simulate
run my hello Debuggee build
ended
  Debuggee.jop  SIZE KB
  exit 0
run my hello Debuggee simulate
ended
  ...
  Debuggee
  factorial 24
  locals 301
  area 25
  22
  end 0

  JVM exit!
  exit 0
# the variables of every type, and the editor on the line
break demo.Debuggee @locals
debug my hello Debuggee debug in the simulator
stopped
  at demo.Debuggee.locals:@locals in main
editor Debuggee.java
  Debuggee.java
frames
  demo.Debuggee.locals:@locals File
  demo.Debuggee.main:@call File
variables deep
  long big = 1099511627776
  int count = 3
  java.lang.String text = static text
    CASE_INSENSITIVE_ORDER =  (id)
    value =  (id)
  int i = 7
  long l = -3
  boolean z = true
  java.lang.String s = hello
    CASE_INSENSITIVE_ORDER =  (id)
    value =  (id)
  byte b = -5
  char c = x
  short h = 1234
  float f = 1.5
  double d = -2.25
  int[] numbers =  (id)
    [0] = 1
    [1] = 2
    [2] = 3
    [3] = 40000
  java.lang.String[] words =  (id)
    [0] = one
    [1] = null
    [2] = three
  long[] longs =  (id)
    [0] = -3
    [1] = -1
  boolean[] flags =  (id)
    [0] = true
    [1] = false
  java.lang.Object nothing = null
  demo.Debuggee$Shape shape =  (id)
    half = 3.5
    label = square
    side = 7
    volume = 343
# steps, a changed variable, and the library's source
over
  at demo.Debuggee.main:@call in main
over
  at demo.Debuggee.main:@printed in main
set n 5
into
  at java.lang.StringBuilder.<init>:LINE in main
editor StringBuilder.class
  StringBuilder.class
return
  at demo.Debuggee.main:@printed in main
# a condition, which Eclipse works out itself; and an exception
nobreaks
condition demo.Debuggee @loop i == 3
catch java.lang.ArrayIndexOutOfBoundsException
go
stopped
  at demo.Debuggee.loop:@loop in main
variables
  long big = 1099511627776
  int count = 3
  java.lang.String text = static text
  int sum = 3
  int i = 3
go
stopped
  at demo.Debuggee.index:@bounds in main
nobreaks
go
ended
  ...
  factorial 24
  locals 5
  area 25
  22
  end 0

  JVM exit!
  exit 0
# one that does not end by itself: Eclipse's red button, and its pause
run my hello Forever simulate
says begun
terminate
debug my hello Forever debug in the simulator
says begun
suspend
  at demo.Forever.main:LINE in main
kill
ended
  ...
  begun
  exit 0
# one that does not compile: nothing to attach to, and nothing hangs
debug my hello Bad debug in the simulator
ended
  ...
  jop: src/demo/Bad.java does not compile
  exit 1
# the other shape: the packages' folder is the project, with a source folder in it and one beside it
import WORK/flat
compile
run flat Main simulate
ended
  ...
  inside and outside

  JVM exit!
  exit 0
"""

BOARD = """
import WORK/my hello
run my hello Debuggee run on the board
says JVM exit!
terminate
forget
break demo.Debuggee @locals
debug my hello Debuggee debug on the board
stopped
  at demo.Debuggee.locals:@locals in main
frames
  demo.Debuggee.locals:@locals File
  demo.Debuggee.main:@call File
over
  at demo.Debuggee.main:@call in main
over
  at demo.Debuggee.main:@printed in main
set n 5
nobreaks
condition demo.Debuggee @loop i == 3
go
stopped
  at demo.Debuggee.loop:@loop in main
nobreaks
go
ended
  ...
  factorial 24
  locals 5
  area 25
  22
  end 0

  JVM exit!
  exit 0
"""

FOREVER = """package demo;

public class Forever {
	public static void main(String[] args) {
		System.out.println("begun");
		for (int i = 0;; ++i) {
			i ^= 1;
		}
	}
}
"""


def lines(text, work, at):
    """The acts, and with each what it has to answer."""
    acts = []
    for line in text.split("\n")[1:-1]:
        line = re.sub(r"@(\w+)", lambda m: at[m.group(1)], line).replace("WORK", work)
        if line.startswith("  ") or not line:
            acts[-1][1].append(line[2:])
        elif not line.startswith("#"):
            acts.append((line, []))
    return acts


def matches(want, got):
    if want[:1] == ["..."]:
        want, got = want[1:], got[len(got) - len(want) + 1:]
    pattern = "\n".join(re.escape(w) for w in want).replace("SIZE", r"\d+").replace("LINE", r"\d+")
    return re.fullmatch(pattern, "\n".join(got)) is not None


def drive(eclipse, work, acts, seconds=900):
    conf, launcher = prepare(eclipse, work)
    script = os.path.join(work, "script")
    open(script, "w").write("\n".join(a for a, _ in acts) + "\n")
    log = open(os.path.join(work, "eclipse.log"), "w")
    # A session of its own, so that what it started goes with it.
    p = subprocess.Popen(["xvfb-run", "-a", "-s", "-screen 0 1400x900x24", "java", "-Xmx1500m", "-jar", launcher, "-configuration", conf,
                          "-install", eclipse, "-data", os.path.join(work, "ws"), "-nosplash", "-consoleLog"],
                         env=dict(os.environ, JOP_DRIVER=script, JAVA_HOME="/no/java/here"), stdout=log, stderr=log, start_new_session=True)
    try:
        p.wait(seconds)
    except subprocess.TimeoutExpired:
        os.killpg(p.pid, 15)
        print(f"  Eclipse was still there after {seconds} s")
    if not os.path.exists(script + ".out"):
        fail("Eclipse did not start the driver: " + open(log.name, errors="replace").read()[-4000:])
    answers = []
    for line in open(script + ".out", errors="replace").read().replace("\r", "").split("\n"):
        if line.startswith("> "):
            answers.append((line[2:], []))
        elif answers:
            answers[-1][1].append(line)
    checked = 0
    for i, (act, want) in enumerate(acts):
        got = [l for l in (answers[i][1] if i < len(answers) else ["nothing: it never came to it"]) if l != "OVER"]
        while got and not got[-1]:
            got.pop()
        got = [l for l in got if not re.match(r"warning .* is not used$", l)]
        if not matches(want, got):
            nl = "\n"
            fail(f"at '{act}' Eclipse has{nl}{nl.join(got)}{nl}and not{nl}{nl.join(want)}{nl}(in {work})")
        checked += len(want)
    print(f"  {len(acts)} acts, {checked} lines as expected")


def main():
    port = None
    args = sys.argv[1:]
    if "--port" in args:
        i = args.index("--port")
        port = args[i + 1]
        del args[i:i + 2]
    jop, eclipse = os.path.abspath(args[0]) + "/jop", os.path.realpath(args[1])
    work = os.path.realpath(tempfile.mkdtemp(prefix="jop-eclipse"))
    source = open(f"{TESTS}/demo/Debuggee.java").read()
    at = {m.group(1): str(n) for n, l in enumerate(source.split("\n"), 1) if (m := re.search(r"// @(\w+)$", l))}
    call = next(n for n, l in enumerate(source.split("\n"), 1) if "int n = locals(" in l)
    at.update(call=str(call), printed=str(call + 1))

    def write(name, text):
        os.makedirs(os.path.dirname(f"{work}/{name}"), exist_ok=True)
        open(f"{work}/{name}", "w").write(text)

    def project(*args, refused=None):
        r = subprocess.run([jop, "eclipse", *args], capture_output=True, text=True)
        if (r.returncode != 0) != (refused is not None) or (refused or "") not in r.stderr:
            fail(f"jop eclipse {' '.join(args)}: {r.stdout}{r.stderr}")

    # With a space in its name, as people have them.
    write("my hello/src/demo/Debuggee.java", source)
    main = f"{work}/my hello/src/demo/Debuggee.java"
    if port:
        project(main, "--port", port)
        drive(eclipse, work, lines(BOARD, work, at))
        print("PASS")
        return
    write("my hello/src/demo/Forever.java", FOREVER)
    write("my hello/src/demo/Bad.java", "package demo;\n\npublic class Bad { java.io.File f;\nvoid m() { var x = 1; }\n}\n")
    for program in ("Debuggee", "Forever", "Bad"):
        project(f"{work}/my hello/src/demo/{program}.java")
    write("flat/Main.java", "public class Main { public static void main(String[] a) { System.out.println(Inside.A + Outside.B); } }\n")
    write("flat/more/Inside.java", "public class Inside { static final String A = \"inside and \"; }\n")
    write("beside it/Outside.java", "public class Outside { static final String B = \"outside\"; }\n")
    project(f"{work}/flat/Main.java", "--src", f"{work}/flat/more", "--src", f"{work}/beside it")
    write("flat/notes.txt", "not a class\n")
    # Somebody else's project stays as it is.
    write("theirs/Main.java", "public class Main { }\n")
    write("theirs/.project", "<projectDescription><name>theirs</name></projectDescription>")
    project(f"{work}/theirs/Main.java", refused="jop did not write it")
    if sorted(os.listdir(f"{work}/theirs")) != [".project", "Main.java"]:
        fail("a project that jop did not write was written to")
    drive(eclipse, work, lines(SESSION, work, at))
    # A program's other files are not Eclipse's to copy about.
    copied = [f for _, _, names in os.walk(f"{work}/flat/.eclipse-classes") for f in names]
    if sorted(copied) != ["Inside.class", "Main.class", "Outside.class"]:
        fail(f"Eclipse's folder for classes has {copied}")
    # Nothing that Eclipse was told to stop is still running.
    left = subprocess.run(["ps", "-eo", "pid,args"], capture_output=True, text=True).stdout
    left = [l for l in left.split("\n") if work in l or (jop[:-4] in l and "JopSim" in l)]
    if left:
        fail("still running: " + "\n".join(left))
    print("PASS")


main()
