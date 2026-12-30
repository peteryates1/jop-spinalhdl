#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
"""`jop debug` against desktop Java (status item 224, step 5.5).

    check-debug.py <platform folder> [--rtl <port> [stackcache=<words>] | --model <jop-model> | --port <serial port> [--debug-port <serial port>]]

java/platform/test/demo/Debuggee.java is run twice, by the JDK and by JOP in the
simulator, each waiting for a debugger; and jdb, which every JDK has, holds the same
session with both. What jdb says has to be the same, word for word: where it stops, the
frames, the arguments and variables of every type, objects, arrays, what a step does into
and over and out of a call, an exception, and a value that was changed.

What is allowed to differ:
  numbers     of objects, and of the hash in Object.toString; and a position in the
              bytecode, unless it is a breakpoint's at a method's first: the linker writes
              i += 1, which is one instruction, as four; and a step into a lambda stops
              after its first instruction on a desktop
  lambdas     the class a JVM makes for one, which has no source, has another name. On its
              way back a step stops in it on a desktop, and here it goes on to the program
  loading     a desktop JVM loads a class when it is first used, and a breakpoint in it
              waits until then: "Deferring" and "Set deferred". JOP has every class.
  toString    of the program's objects, which jdb asks JOP to run: not yet

Where the stack is deep enough, Deep.java too: its older frames are out of the stack cache.

Then what a desktop has no counterpart for:
  cores       TwoCores.java on two: each is a thread, a breakpoint one of them comes to
              halts both, and both go on; and Halts.java stops two busy ones by hand
  leaving     a debugger that leaves takes its breakpoints with it, the program goes on,
              and another can attach
  its file    of another image is refused
  the guide   the session docs/getting-started.md prints is held as it stands there
And AsAnIde.java asks both what an IDE asks and jdb cannot, for the same answers.

With --rtl the hardware's description is simulated in JopSim's place: jop.system.JopDebugSim
waits on this port. With --model it is the preset's own hardware as a program (make -C java
model). With --port the program runs on the board whose console that is, which
has to hold the platform's design; the part with two cores needs a design that has two.
"""
import atexit
import difflib
import os
import queue
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time

HERE = os.path.dirname(os.path.realpath(__file__))
SOURCES = os.path.normpath(os.path.join(HERE, "../../java/platform/test"))
MAIN = "demo.Debuggee"
GOES = ("run", "cont", "next", "step", "stepi")

# @name is the line with that comment. A line that begins with # says what for.
SESSION = """
# a breakpoint in a method, and its frame
stop in demo.Debuggee.main
run
where
# over a call into the library, and into one of the program's
next
step
where
locals
# recursion: a step over a call to itself stays in its frame
next
step
where
next
next
where
locals
stop at demo.Debuggee:@product
cont
where
locals
# another frame than the top one
up
locals
down
step up
clear demo.Debuggee:@product
# every type of variable
stop at demo.Debuggee:@locals
cont
locals
dump shape
dump numbers
dump longs
dump flags
print numbers[3]
print words[2]
print words
print s
print demo.Debuggee.text
print demo.Debuggee.big
print demo.Debuggee.count
# changed ones
set i = 9
print i
set l = 123456789012
print l
set d = 0.5
print d
set demo.Debuggee.count = 77
print demo.Debuggee.count
set shape.label = null
set numbers[1] = -7
dump numbers
dump shape
# into an overriding method, from there into the one above it, and out again
step
where
step
where
locals
step up
step up
# a loop; next over its lines
stop at demo.Debuggee:@loop
cont
cont
locals
next
next
locals
clear demo.Debuggee:@loop
# out of the method, but there is a breakpoint on the way
stop at demo.Debuggee:@afterloop
step up
print sum
next
print demo.Debuggee.count
next
# a default method of an interface
stop in demo.Debuggee$Shape.describe
cont
where
dump this
step
locals
step up
clear demo.Debuggee$Shape.describe
# an exception: where it is thrown and will be caught, and next goes there
catch java.lang.ArrayIndexOutOfBoundsException
cont
where
locals
next
where
ignore java.lang.ArrayIndexOutOfBoundsException
next
next
# one the program throws itself, stepped across
next
where
# through the library into a lambda, twice
stop at demo.Debuggee:@lambda
cont
step
where
step
where
locals
step
step
step
# the last of what there is to say
fields demo.Debuggee$Cube
class demo.Debuggee$Cube
class demo.Debuggee$Shape
interfaces
lines demo.Debuggee
stop at demo.Debuggee:@end
cont
clear
cont
"""


def fail(what):
    print(f"FAIL: {what}")
    sys.exit(1)


def session(text, program):
    at = {m.group(1): str(n) for n, l in enumerate(open(f"{SOURCES}/demo/{program}.java"), 1) if (m := re.search(r"// @(\w+)$", l))}
    return [re.sub(r"@(\w+)", lambda m: at[m.group(1)], c) for c in text.split("\n") if c and not c.startswith("#")]


# Frames near, far and in between, and variables changed in them, that the sum then shows.
DEEP = """
stop at demo.Deep:@bottom
run
where
up
locals
up 40
locals
set a = -5000
set b = 77
print a
print b
up 45
locals
set a = 100000
set b = 5
print c
down 30
locals
down 56
locals
clear demo.Deep:@bottom
step up
step up
locals
stop at demo.Deep:@again
cont
cont
"""


# A command, and after => what its answer has to match.
CORES = """
stop at demo.TwoCores:@one => Set breakpoint
run => thread=main", demo.TwoCores.main\\(\\)
threads => main running \\(at breakpoint\\)\\s+main\\[1\\]
stop at demo.TwoCores:@two => Set breakpoint
cont => thread=main", demo.TwoCores.main\\(\\)
where all => main:\\s+\\[1\\] demo.TwoCores.main.*\\s+core 1:\\s+\\[1\\] demo.TwoCores.second
stop at demo.TwoCores:@second => Set breakpoint
cont => thread=core 1", demo.TwoCores.second\\(\\)
where => \\[1\\] demo.TwoCores.second .*\\s+\\[2\\] demo.TwoCores.main
locals => mine = (?P<mine>\\d{4,})\\s
next => Step completed: "thread=core 1", demo.TwoCores.second\\(\\)
print demo.TwoCores.turns => turns = (?P=mine)\\s
clear demo.TwoCores:@second => Removed
thread 0xf0000000 => main\\[1\\]
where => \\[\\d\\] demo.TwoCores.(wait|main)
stop at demo.TwoCores:@over => Set breakpoint
cont => thread=main", demo.TwoCores.main\\(\\)
print demo.TwoCores.turns => turns = \\d+
clear demo.TwoCores:@over => Removed
cont => The application exited
"""


RTL = sys.argv[sys.argv.index("--rtl") + 1:] if "--rtl" in sys.argv else None
BOARD = sys.argv[sys.argv.index("--port") + 1] if "--port" in sys.argv else None
# The debugger's own line, on a design made with debug=<part> (status item 242).
OWN = ["--debug-port", sys.argv[sys.argv.index("--debug-port") + 1]] if "--debug-port" in sys.argv else []
MODEL = os.path.abspath(sys.argv[sys.argv.index("--model") + 1]) if "--model" in sys.argv else None
# It simulates some 100,000 cycles a second, and a program begins after 2 million.
PATIENCE = 200 if RTL else 30


class Program:
    """One that waits for a debugger, and says on which port."""

    def __init__(self, command, cores=1):
        if BOARD and "debug" in command[:2]:
            command = command + ["--port", BOARD] + OWN
        env = dict(os.environ, JOP_SIMULATOR=f"{HERE}/rtl-simulator.py", JOP_RTL_PORT=RTL[0], JOP_RTL_DESIGN=" ".join([f"cores={cores}"] + RTL[1:])) if RTL else \
            dict(os.environ, JOP_SIMULATOR=MODEL) if MODEL else None
        self.process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env)
        # If the check fails in the middle, it goes too, and the simulator it started.
        atexit.register(self.process.terminate)
        self.said, line = [], ""
        while "Listening for transport" not in line:
            line = self.process.stdout.readline().decode(errors="replace")
            if not line:
                fail(f"{' '.join(command)} does not listen; it says: {''.join(self.said)}")
            self.said.append(line)
        self.port = int(line.split(":")[-1])
        threading.Thread(target=lambda: self.said.extend(l.decode(errors="replace") for l in self.process.stdout), daemon=True).start()

    def ends(self, seconds=PATIENCE):
        try:
            self.process.wait(seconds)
        except subprocess.TimeoutExpired:
            self.process.kill()
            fail(f"the program does not end; it says: {''.join(self.said)}")
        time.sleep(0.2)
        return "".join(self.said).replace("\r", "")


class Jdb:
    def __init__(self, port):
        self.process = subprocess.Popen(
            ["jdb", "-sourcepath", SOURCES, "-connect", f"com.sun.jdi.SocketAttach:hostname=127.0.0.1,port={port}"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self.heard = queue.Queue()
        threading.Thread(target=self.listen, daemon=True).start()
        # It prints two prompts, one of its own and one when it has heard that the program
        # waits at its start, in either order. The first is ">", or names the thread too if it
        # comes second; and the later one can be late: taken for the answer to a command, it
        # puts every answer one behind (CI, 2026-12-28; 1 start in 120 has two that look alike).
        self.until(r"(> |\w+\[\d+\] )[\s\S]*(> |\w+\[\d+\] )$", "its start")

    def listen(self):
        while b := os.read(self.process.stdout.fileno(), 65536):
            self.heard.put(b)
        self.heard.put(b"")

    def until(self, pattern, what, seconds=PATIENCE):
        """What it says up to its prompt. A program that runs has none: then until it halts."""
        said, end = b"", time.time() + seconds
        while time.time() < end:
            if self.heard.empty() and re.search(pattern, said.decode(errors="replace")):
                return said.decode(errors="replace")
            try:
                b = self.heard.get(timeout=0.15)
            except queue.Empty:
                continue
            if not b:
                return said.decode(errors="replace")
            said += b
        self.process.kill()
        fail(f"jdb says nothing more for {seconds} s after {what}: {said.decode(errors='replace')}")

    def say(self, command):
        try:
            self.process.stdin.write((command + "\n").encode())
            self.process.stdin.flush()
        except BrokenPipeError:
            return "jdb has ended"
        return self.until(r"\w[\w ]*\[\d+\] $" if command.split()[0] in GOES else r"(\w[\w ]*\[\d+\] |> )$", f"'{command}'")


def hold(program, commands):
    jdb = Jdb(program.port)
    said = []
    for c in commands:
        text = jdb.say(c)
        while re.search(r"^Step completed: .*\$\$Lambda.*, line=-1 ", text, flags=re.M):
            text = jdb.say(c)
        said.append((c, text))
    try:
        jdb.process.wait(PATIENCE)
    except subprocess.TimeoutExpired:
        jdb.process.kill()
        fail(f"jdb does not end after '{commands[-1]}': {said[-1][1]}")
    return said


def leave(port, *commands):
    """A session of these commands, and then the debugger goes. "a while" is none, but time
    for the program: jdb asks for the next halt in the instant it has let it go."""
    jdb = Jdb(port)
    said = [jdb.say(c) if c != "a while" else str(time.sleep(1)) for c in commands]
    jdb.process.stdin.write(b"quit\n")
    jdb.process.stdin.flush()
    jdb.process.wait(PATIENCE)
    return "\n".join(said)


def same(said):
    """What must be the same: without the numbers, and with a class loaded or not."""
    out = []
    for command, text in said:
        text = re.sub(r"\(id=\d+\)", "(id=..)", text)
        text = re.sub(r"^(Step completed.*) bci=\d+", r"\1 bci=..", text, flags=re.M)
        text = re.sub(r"\bbci=[1-9]\d*", "bci=..", text)
        text = re.sub(r"\$\$Lambda[^.]*\.", "$$Lambda.", text)
        text = re.sub(r"Deferring (?:breakpoint |all )?(.*)\.\nIt will be set after the class is loaded\.", r"Set \1", text)
        text = re.sub(r"> Set deferred .*\n\n?", "> \n", text)
        text = re.sub(r"^Set (?:breakpoint |all )", "Set ", text, flags=re.M)
        out.append((command, [l.rstrip() for l in text.split("\n") if l.strip()]))
    return out


def compare(java, jop):
    n = 0
    for i, ((command, a), (_, b)) in enumerate(zip(java, jop), 1):
        if a != b:
            print("\n".join(difflib.unified_diff(a, b, "desktop Java", "JOP", lineterm="")))
            fail(f"'{command}', command {i} of {len(java)}, is not answered as on desktop Java")
        n += len(a)
    return n


def cores(jop):
    target = Program([jop, "debug", f"{SOURCES}/demo/TwoCores.java", "--listen", "0"], cores=2)
    steps = [c.split(" => ") for c in session(CORES, "TwoCores")]
    known = {}
    for (command, want), (_, text) in zip(steps, hold(target, [c for c, _ in steps])):
        for k, v in known.items():
            want = want.replace(f"(?P={k})", v)
        m = re.search(want, text)
        if not m:
            fail(f"with two cores, '{command}' is answered\n{text}\nand not with {want}")
        known.update(m.groupdict())
    if "both went on" not in target.ends():
        fail(f"with two cores, one stood still after a halt: {target.ends()}")
    print(f"  two cores: {len(steps)} commands")

    # A debugger hears of the second core before it hears of the halt. jdb asked "where all"
    # in between, and left it out (local CI, 2026-12-28).
    target = Program([jop, "debug", f"{SOURCES}/demo/TwoCores.java", "--listen", "0"], cores=2)
    r = subprocess.run(["java", "--add-modules", "jdk.jdi", f"{SOURCES}/Announced.java", str(target.port), "demo.TwoCores", *session("@two", "TwoCores")],
                       capture_output=True, text=True, timeout=2 * PATIENCE)
    if r.stdout != "core 1 started, halted\n":
        fail(f"a core that was started is not announced before the halt after it: {r.stdout}{r.stderr}")
    target.ends()

    # And halted by hand wherever they are: in a call, at a lock, while one collects.
    target = Program([jop, "debug", f"{SOURCES}/demo/Busy.java", "--listen", "0"], cores=2)
    r = subprocess.run(["java", "--add-modules", "jdk.jdi", f"{SOURCES}/Halts.java", str(target.port), "100"],
                       capture_output=True, text=True, timeout=3 * PATIENCE)
    if r.stdout != "halted both 100 times\n":
        fail(f"two busy cores are not halted as they should be: {r.stdout}{r.stderr}")
    if "nothing was lost\nboth worked: true" not in (text := target.ends()):
        fail(f"two busy cores do not go on as if they had not been halted: {text}")
    print("  two busy cores: halted 100 times, each time between two calls")


def main():
    platform = os.path.abspath(sys.argv[1])
    jop = os.path.join(platform, "jop")
    work = tempfile.mkdtemp()
    try:
        subprocess.run(["javac", "-g", "-source", "8", "-target", "8", "-Xlint:-options", "-d", work, f"{SOURCES}/demo/Debuggee.java"], check=True)
        commands = session(SESSION, "Debuggee")
        desktop = Program(["java", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0", "-cp", work, MAIN])
        java = hold(desktop, commands)
        printed = desktop.ends().split("\n", 1)[1]
        target = Program([jop, "debug", f"{SOURCES}/demo/Debuggee.java", "--listen", "0"])
        there = hold(target, commands)
        lines = compare(same(java), same(there))
        text = target.ends()
        if printed.strip() not in text:
            fail(f"after the same session the program prints something else than on desktop Java:\n{printed}\nand on JOP:\n{text}")
        # What the program holds in its caches is changed in memory.
        target = Program([jop, "debug", f"{SOURCES}/demo/Cached.java", "--listen", "0"])
        hold(target, session("""stop at demo.Cached:@before
run
set object.field = 50
set array[1] = 60
cont""", "Cached"))
        if "sum 22\nfield 50, element 60\n" not in (text := target.ends()):
            fail(f"the program does not see what the debugger has changed: {text}")
        # The fields of a string that is a constant, which an IDE looks at to show one. Its
        # characters are laid out as no other array is; and a desktop's are bytes.
        target = Program([jop, "debug", f"{SOURCES}/demo/Debuggee.java", "--listen", "0"])
        text = "".join(t for _, t in hold(target, session("""stop at demo.Debuggee:@main
run
print demo.Debuggee.text.value
dump demo.Debuggee.text.value
cont""", "Debuggee")))
        if "instance of char[11]" not in text or "s, t, a, t, i, c,  , t, e, x, t" not in text:
            fail(f"a constant string has not the characters it has: {text}{target.ends()}")
        # One that nothing catches: it halts there without being asked.
        subprocess.run(["javac", "-g", "-source", "8", "-target", "8", "-Xlint:-options", "-d", work, f"{SOURCES}/demo/Uncaught.java"], check=True)
        commands = ["run", "where", "locals", "cont"]
        a = hold(Program(["java", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0", "-cp", work, "demo.Uncaught"]), commands)
        b = hold(Program([jop, "debug", f"{SOURCES}/demo/Uncaught.java", "--listen", "0"]), commands)
        lines += compare(same(a), same(b))
        if "NullPointerException (uncaught)" not in b[0][1]:
            fail(f"an exception that nothing catches does not halt the program: {b[0][1]}")
        if int(re.search(r"^stack-words = (\d+)$", open(f"{platform}/platform.toml").read(), re.M).group(1)) >= 2048:
            subprocess.run(["javac", "-g", "-source", "8", "-target", "8", "-Xlint:-options", "-d", work, f"{SOURCES}/demo/Deep.java"], check=True)
            commands = session(DEEP, "Deep")
            target = Program([jop, "debug", f"{SOURCES}/demo/Deep.java", "--listen", "0"])
            desktop = Program(["java", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0", "-cp", work, "demo.Deep"])
            n = compare(same(hold(desktop, commands)), same(hold(target, commands)))
            printed = desktop.ends().split("\n", 1)[1].strip()
            if "sum 1" not in printed or printed not in (text := target.ends()):
                fail(f"variables changed in frames that are off the chip: desktop Java prints\n{printed}\nand JOP\n{text}")
            print(f"  frames off the chip: {len(commands)} commands, {n} lines, as on desktop Java")

        # The two could agree on nothing.
        everything = "\n".join(t for _, t in there)
        for must in ("Breakpoint hit", "Step completed", "Exception occurred", "volume: 343", "l = -3", "half: 3.5", "b = -5", "c = x",
                     "to be caught at", "lambda$library$0", "[2] demo.Debuggee.factorial", "The application exited"):
            if must not in everything:
                fail(f"the session never came to '{must}'")
        print(f"  the same sessions: {len(java) + 4} commands, {lines} lines, as on desktop Java")

        there_are = int(re.search(r"^cores = (\d+)$", open(f"{platform}/platform.toml").read(), re.M).group(1))
        two = os.path.join(work, "two")
        shutil.copytree(platform, two)
        flags = open(f"{two}/tools/simulator.flags").read()
        open(f"{two}/tools/simulator.flags", "w").write(re.sub(r"cpucnt=\d+", "cpucnt=2", flags))
        if (BOARD or MODEL) and there_are != 2:
            print(f"  not with two cores: this {'board' if BOARD else 'model'}'s design has {there_are}")
        else:
            cores(os.path.join(two, "jop"))
        # One that ends in the instant it is let go, before the second core has been.
        for _ in range(3):
            target = Program([jop if BOARD or MODEL else os.path.join(two, "jop"), "debug", f"{SOURCES}/demo/Waiting.java", "--listen", "0"], cores=2)
            commands = session("""stop in demo.Waiting.round
run
clear demo.Waiting.round
set demo.Waiting.over = true
stop at demo.Waiting:@last
cont
cont""", "Waiting")
            last = hold(target, commands)[-1][1]
            text = target.ends()
            if "The application exited" not in last or "xception" in last or "jop:" in text or "told to stop" not in text:
                fail(f"a program that ends as it is let go: jdb says\n{last}\nand the program\n{text}")
        print("  one that ends as it is let go")

        def ide(program):
            r = subprocess.run(["java", "--add-modules", "jdk.jdi", f"{SOURCES}/AsAnIde.java", str(program.port), *session("@loop\n@afterloop", "Debuggee"), str(PATIENCE)],
                               capture_output=True, text=True, timeout=3 * PATIENCE)
            program.ends()
            return (r.stdout + r.stderr).split("\n")
        a = ide(Program(["java", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0", "-cp", work, MAIN]))
        b = ide(Program([jop, "debug", f"{SOURCES}/demo/Debuggee.java", "--listen", "0"]))
        if a[-2:] != ["the end", ""]:
            fail("AsAnIde.java does not get to its end on desktop Java:\n" + "\n".join(a))
        if a != b:
            print("\n".join(difflib.unified_diff(a, b, "desktop Java", "JOP", lineterm="")))
            fail("an IDE's questions are not answered as on desktop Java")
        print(f"  as an IDE asks: {len(a) - 1} lines, as on desktop Java")

        guide = open(f"{HERE}/../../docs/getting-started.md").read()
        block = re.search(r"```\n\$ jdb -attach 8000 -sourcepath \.\n(.*?)```", guide, re.S) or fail("the guide has no jdb session")
        target = Program([jop, "debug", f"{HERE}/../../examples/hello/Hello.java", "--listen", "0"])
        said = {c: t for c, t in hold(target, re.findall(r"^main\[1\] (.+)$", block.group(1), re.M))}
        command = None
        for line in block.group(1).splitlines():
            if line.startswith("main[1] "):
                command = line[8:]
            elif line not in said[command]:
                fail(f"the guide says that '{command}' is answered with '{line}', and it is\n{said[command]}")
        if "1 to 100 is 1\n" not in target.ends():
            fail("the guide says that the program goes on with the number that was set, and it does not")
        print(f"  the guide's session: {len(said)} commands")

        # One that leaves, and the next.
        image = os.path.join(work, "Debuggee.jop")
        subprocess.run([jop, "build", f"{SOURCES}/demo/Debuggee.java", "--debug", "-o", image], check=True, stdout=subprocess.DEVNULL)
        subprocess.run([f"{HERE}/check-debug-info.py", image, work, MAIN, f"{MAIN}$Shape", f"{MAIN}$Square", f"{MAIN}$Cube"], check=True)
        target = Program([jop, "debug", image, "--listen", "0"])
        if "Breakpoint hit" not in (hit := leave(target.port, "stop in demo.Debuggee.loop", "run")):
            fail(f"an image built first is not debugged: {hit}")
        if "end 0" not in (text := target.ends()):
            fail(f"once the debugger has gone the program does not run to its end: {text}")
        target = Program([jop, "debug", f"{SOURCES}/demo/Waiting.java", "--listen", "0"])
        leave(target.port, "stop in demo.Waiting.round", "run", "cont")
        # Not at a breakpoint, for nobody has asked for one since: it is let go and halted
        # by hand, somewhere in its loop.
        seen = leave(target.port, "resume", "a while", "suspend", "where 0xf0000000", "print demo.Waiting.rounds",
                     "resume", "a while", "suspend", "where 0xf0000000", "print demo.Waiting.rounds", "set demo.Waiting.over = true")
        rounds = [int(n) for n in re.findall(r"rounds = (\d+)", seen)]
        if "Breakpoint hit" in seen or "demo.Waiting." not in seen or len(rounds) != 2 or rounds[1] < rounds[0] + 10:
            fail(f"a second debugger does not find the program running as the first left it: {seen}")
        if "told to stop" not in target.ends():
            fail("the second debugger's change does not reach the program")
        print("  a debugger that leaves, and another after it")

        other = os.path.join(work, "Other.jop")
        shutil.copy(image, other)
        with open(other, "a") as f:
            f.write("// not the same\n")
        shutil.copy(image + ".debug", other + ".debug")
        r = subprocess.run([jop, "debug", other, "--listen", "0"], capture_output=True, text=True, timeout=30)
        if "is not of this image" not in r.stderr:
            fail(f"another image's .debug file is not refused: {r.stdout}{r.stderr}")
        print("  another image's .debug file is refused")
    finally:
        shutil.rmtree(work)
    print("PASS")


if __name__ == "__main__":
    main()
