#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone: the core let go freely where one bytecode is meant, the
# halt's own microcode shown, Java given the core in the middle of a bytecode, and a halt of
# the design's that is not handed on.
"""From a Java breakpoint into the microcode, and back (status item 243).

    check-java-microcode.py <platform folder>

`jop debug --model --microcode` has two that look at one program: jdb, and beside it what
an IDE shows of the microcode. jdb stops at a line. From there the bytecodes the microcode
goes through must be those javap has for that line, one by one; and back in Java, jdb must
be at the bytecode after the last of them, with its variables as they were. It is done once
by whole bytecodes and once by single microinstructions; and once more from a breakpoint in
the microcode that the program runs into by itself.
"""
import os
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time

platform = os.path.abspath(sys.argv[1])
work = tempfile.mkdtemp(prefix="jop-into")
SOURCE = """public class Into {
\tstatic int[] some = new int[4];

\tstatic int twice(int x) {
\t\treturn x + x;
\t}

\tpublic static void main(String[] args) {
\t\tint a = 5, b = 7;
\t\tint c = a * b + (a - b) + twice(a);
\t\tsome[c & 3] = c ^ 9;
\t\tSystem.out.println("into " + c + " " + some[c & 3]);
\t}
}
"""
LINE = 10
open(os.path.join(work, "Into.java"), "w").write(SOURCE)
running = []


def fail(what):
    for p in running:
        p.kill()
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def free():
    with socket.create_server(("127.0.0.1", 0)) as s:
        return s.getsockname()[1]


# What javac makes of the line: (position, bytecode).
subprocess.run(["javac", "-g", "-source", "8", "-target", "8", "-Xlint:-options", "-d", work, os.path.join(work, "Into.java")], check=True)
listing = subprocess.run(["javap", "-c", "-l", "-cp", work, "Into"], capture_output=True, text=True, check=True).stdout
main = listing[listing.index("void main("):]
codes = [(int(m[1]), m[2]) for m in re.finditer(r"^ +(\d+): (\w+)", main, re.M)]
lines = {int(m[1]): int(m[2]) for m in re.finditer(r"line (\d+): (\d+)", main)}
begin = next(i for i, c in enumerate(codes) if c[0] == lines[LINE])
if [c[1] for c in codes[begin:begin + 6]] != ["iload_1", "iload_2", "imul", "iload_1", "iload_2", "isub"]:
    fail(f"javac makes something else of line {LINE}: {codes[begin:]}")


class Jdb:
    def __init__(self, port):
        self.p = subprocess.Popen(["jdb", "-attach", str(port), "-sourcepath", work], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=0)
        running.append(self.p)
        self.said = ""
        threading.Thread(target=self.reads, daemon=True).start()

    def reads(self):
        while c := self.p.stdout.read(1):
            self.said += c

    def do(self, command, until, seconds=40):
        at = len(self.said)
        if command:
            self.p.stdin.write(command + "\n")
            self.p.stdin.flush()
        end = time.time() + seconds
        while not (m := re.search(until, self.said[at:])):
            if time.time() > end or self.p.poll() is not None:
                fail(f"jdb, after '{command}', does not say '{until}' but:\n{self.said[at:]}")
            time.sleep(0.02)
        return m


class Microcode:
    def __init__(self, port):
        end = time.time() + 60
        while True:
            try:
                s = socket.create_connection(("127.0.0.1", port))
                s.settimeout(30)
                self.line = s.makefile("rw", newline="\n")
                return
            except ConnectionRefusedError:
                if time.time() > end:
                    fail("jop debug --microcode does not listen")
                time.sleep(0.1)

    def do(self, command, *last):
        """The first answer that is one of these."""
        if command:
            self.line.write(command + "\n")
            self.line.flush()
        while True:
            try:
                f = self.line.readline().rstrip("\n").split("\t")
            except (TimeoutError, OSError):
                fail(f"the microcode, after '{command}', says nothing of {last}")
            if f[0] in last:
                return f
            if f == [""]:
                fail(f"the microcode's line ends after '{command}'")


def session():
    java, micro = free(), free()
    p = subprocess.Popen([os.path.join(platform, "jop"), "debug", "Into.java", "--model", "--listen", str(java), "--microcode", str(micro)], cwd=work,
                         stdout=open(os.path.join(work, "program.txt"), "w"), stderr=subprocess.STDOUT)
    running.append(p)
    end = time.time() + 60
    while f"address: {java}" not in open(os.path.join(work, "program.txt")).read():
        if time.time() > end or p.poll() is not None:
            fail("jop debug does not start:\n" + open(os.path.join(work, "program.txt")).read())
        time.sleep(0.1)
    m = Microcode(micro)
    j = Jdb(java)
    j.do("", r"main\[1\]")
    return p, j, m


def ends(p, j):
    j.p.stdin.write("cont\n")
    j.p.stdin.flush()
    try:
        p.wait(60)
    except subprocess.TimeoutExpired:
        fail("the program does not go on to its end")
    said = open(os.path.join(work, "program.txt")).read()
    a, b = 5, 7
    c = a * b + (a - b) + 2 * a
    if f"into {c} {c ^ 9}" not in said:
        fail(f"the program says\n{said}")


def at_line(j):
    j.do(f"stop at Into:{LINE}", r"(Set|Deferring) ")
    j.do("run", r"Breakpoint hit: .*line=10 ")


def frames_at(j):
    j.do("suspend", r"All threads suspended")
    main = j.do("threads", r"\)(0x)?(\w+) +main ")
    j.do(f"thread {main[1] or ''}{main[2]}", r"main\[1\]")
    at = len(j.said)
    j.do("wherei", r"Into\.main .*\n")
    return j.said[at:]


def java_at(j):
    """Where Java is, by jdb: the method and the bytecode's position."""
    j.do("suspend", r"All threads suspended")
    main = j.do("threads", r"\)(0x)?(\w+) +main ")
    j.do(f"thread {main[1] or ''}{main[2]}", r"main\[1\]")
    m = j.do("wherei", r"\[1\] (\w+\.\w+) \(.*?\), pc = (\d+)")
    return m[1], int(m[2])


def is_code(label, code):
    """A handler goes by its bytecode's name; the linker makes some their own (getstatic_ref)."""
    return label == code or label.startswith(code + "_")


# ---- by whole bytecodes ----
p, j, m = session()
at_line(j)
if (f := m.do("in 0", "ok", "no"))[0] != "ok":
    fail(f"it is not let in: {f}")
j.do("resume", r"All threads resumed")
here = m.do("", "stop")
walked = 5
for i in range(walked + 1):
    pos, code = codes[begin + i]
    if not is_code(here[2], code):
        fail(f"bytecode {i} of line {LINE} is {code}, and the microcode is at {here[2]} ({here[3]}:{here[4]})")
    if code == "imul" and sorted((int(here[6]), int(here[7]))) != [5, 7]:
        fail(f"imul has {here[6]} and {here[7]} before it")
    if i < walked:
        here = m.do("n", "stop")
m.do("out", "java")
where = java_at(j)
if where != ("Into.main", codes[begin + walked + 1][0]):
    fail(f"back in Java after {codes[begin + walked]}, it is at {where}, and should be at {codes[begin + walked + 1]}")
if j.do("print a", r" a = (-?\d+)")[1] != "5" or j.do("print b", r" b = (-?\d+)")[1] != "7":
    fail("its variables are not what they were")
# In again, and by single microinstructions over several bytecodes, into a call and out of it.
if m.do("in 0", "ok", "no")[0] != "ok":
    fail("it is not let in a second time")
j.do("resume", r"All threads resumed")
here = m.do("", "stop")
seen = [here[2]]
for _ in range(600):
    here = m.do("s", "stop")
    if "+" not in here[2] and here[2] != seen[-1]:
        seen.append(here[2])
    if any("gcstop" in s for s in seen):
        fail(f"what stops the core for Java is shown: {seen}")
    if "ireturn" in seen and here[2].startswith("iadd"):
        break
want = [c[1] for c in codes[begin + walked + 1:]]
want = want[:want.index("invokestatic") + 1] + ["iload_0", "iload_0", "iadd", "ireturn", "iadd"]
got = [s for s in seen if s in set(want) or s.startswith("invokestatic")]
short = [w for k, w in enumerate(want) if k == 0 or w != want[k - 1]]
if [s.split("_ref")[0] for s in got] != short:
    fail(f"by single steps the bytecodes are {seen}, and should be {short}")
m.do("out", "java")
if java_at(j)[0] != "Into.main":
    fail("back in Java it is not in main")
ends(p, j)
print("  the bytecodes of a line, one by one, and back in Java at the next")

# ---- a breakpoint in the microcode, met by the program itself ----
p, j, m = session()
at_line(j)
if (f := m.do("b iastore", "at", "no"))[0] != "at":
    fail(f"no breakpoint while Java has it: {f}")
j.do("resume", r"All threads resumed")
here = m.do("", "stop")
if here[1] != "break" or here[2] != "iastore" or int(here[6]) != (43 ^ 9) or int(here[7]) != 3:
    fail(f"the program does not stop at iastore with its value and index: {here}")
m.do("d iastore", "ok")
m.do("out", "java")
# The core ran freely, so it is a few bytecodes on: in the next line, or in what that calls.
frames = frames_at(j)
if not re.search(r"Into\.main \(Into\.java:1[12]\)", frames):
    fail(f"back in Java from the breakpoint it is not at the line after it, but at\n{frames}")
print("    back in Java at " + re.search(r"\[1\] (.*)", frames)[1])
ends(p, j)
print("  a breakpoint in the microcode, from a program that Java runs")

# ---- left alone, it is only a Java debugger ----
p, j, m = session()
at_line(j)
j.do("next", r"Step completed: .*line=11 ")
if j.do("print c", r" c = (-?\d+)")[1] != "43":
    fail("a step in Java, beside the microcode, does not do the line")
ends(p, j)
print("  and nobody has to look at it")
shutil.rmtree(work)
print("PASS")
