#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-30, each alone in Project.java: another design in jop.toml not noticed,
# a newer repository not noticed, the platform made every time, the switches left out, and the
# program looked for in the folder the command is given in. The design file's part, the
# settings' and the microcode's were red before there were any.
# And 2027-01-01 a breakpoint set while the design runs: the variables asked for after it
# were the answer to the question before, and jop microcode ended.
# And 2027-01-02 debug=yes, as jop settings shows it, and debug=no: refused as serial lines
# of those names.
"""A project's jop.toml and the repository's `jop` (status item 231).

    check-project.py [--port <console> [--debug-port <its debugger's>]]

A new folder with one program: `jop init` writes its jop.toml, and the program runs in the
simulator and, where Verilator is installed, on the simulated design. The platform is made
once, again when jop.toml asks for another design or the repository is newer, and not
otherwise. Mistakes are told in one line. With --port, `jop run` on the board that is there,
which has to hold xc7k325tDdr3.
"""
import errno
import os
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))
JOP = os.path.join(ROOT, "jop")
SAYS = "Hello from JOP, 1 to 100 is 5050"
work = tempfile.mkdtemp(prefix="jop-project")
TOML = os.path.join(work, "jop.toml")


def fail(what):
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def jop(*args, where=work):
    r = subprocess.run([JOP, *args], cwd=where, stdin=subprocess.DEVNULL, capture_output=True, text=True, errors="replace", timeout=900)
    return (r.stdout + r.stderr).replace("\r", "")


def runs(*args, **kw):
    if SAYS not in (said := jop(*args, **kw)):
        fail(f"jop {' '.join(args)} does not run the program; it says:\n{said}")
    return "making the platform" in said


def refused(why, *args, **kw):
    said = jop(*args, **kw)
    line = said.strip().split("\n")[-1]
    if not line.startswith("jop: ") or why not in line or "\tat " in said:
        fail(f"jop {' '.join(args)} should say '{why}' in one line, and says:\n{said}")


def says(*lines):
    with open(TOML, "w") as f:
        f.write("\n".join(lines) + "\n")


os.makedirs(os.path.join(work, "src"))
shutil.copy(os.path.join(ROOT, "examples/hello/Hello.java"), os.path.join(work, "src"))
refused("no jop.toml here or above", "sim")
if "xc7k325tDdr3" not in jop("presets"):
    fail("jop presets does not list the presets")
# Each one's line on the page, for a reader and for Eclipse: name, design, what ran on its board, what it is.
about = {f[0].strip(): [x.strip() for x in f[1:]] for l in jop("presets", "--about").split("\n") if l.startswith("  ") for f in [l.split("\t")]}
names = {l.strip() for l in jop("presets").split("\n") if l.startswith("  ")}
if set(about) != names or any(len(f) != 3 or not f[0] or not f[1] for f in about.values()):
    fail(f"jop presets --about has not every preset with all there is to say: {about}")
if about["xc7k325tSmp"][0] != "ddr3, 100 MHz, 2 cores" or not re.match(r"\w+, 20\d\d-", about["xc7k325tDdr3"][1]) or about["max1000Sdram"][1] != "does not fit":
    fail(f"jop presets --about says {about['xc7k325tSmp']}, {about['xc7k325tDdr3']}, {about['max1000Sdram']}")
if any("](" in x or "**" in x or "`" in x for f in about.values() for x in f):
    fail("jop presets --about has the page's markup in it")
refused("no preset nosuch", "init", "nosuch")
jop("init", "xc7k325tDdr3")
if 'preset = "xc7k325tDdr3"\nmain = "src/Hello.java"\n' not in open(TOML).read():
    fail(f"jop init writes\n{open(TOML).read()}")
refused("is there already", "init", "xc7k325tDdr3")

if not runs("sim"):
    fail("the first jop sim makes no platform")
if "\nJOP xc7k325tDdr3 on qmtech-xc7k325t, 1 core, 100 MHz\n" not in (said := jop("sim")):
    fail(f"a program does not say what it is made for:\n{said}")
if not open(os.path.join(work, ".jop/make.log")).read().startswith(f"make: Entering directory '{ROOT}/asm'"):
    fail("the microcode is not made first, and a fresh clone has none")
if runs("sim", where=os.path.join(work, "src")):
    fail("a second one makes it again, with nothing new")
# Its tests, which need no more than to be there.
refused("there is no such folder", "test")
os.makedirs(os.path.join(work, "test"))
with open(os.path.join(work, "test/SumTest.java"), "w") as f:
    f.write("import static org.junit.jupiter.api.Assertions.*;\n\nimport org.junit.jupiter.api.Test;\n\nclass SumTest {\n"
            "\t@Test void right() { assertEquals(3, 1 + 2); }\n\t@Test void wrong() { assertEquals(4, 1 + 2); }\n}\n")
said = jop("test")
if "2 tests in the simulator: 1 passed, 1 failed, 0 skipped" not in said or "expected: <4> but was: <3>\n             at SumTest.wrong(SumTest.java:7)" not in said:
    fail(f"jop test says\n{said}")
# A device that the design has not is no class of the library.
os.makedirs(os.path.join(work, "other"))
with open(os.path.join(work, "other/Net.java"), "w") as f:
    f.write("public class Net { public static void main(String[] a) { System.out.println(com.jopdesign.hw.EthMac.getInstance()); } }\n")
refused("this design has no Ethernet, which com.jopdesign.hw.EthMac is for", "sim", os.path.join(work, "other/Net.java"))
print("  a new project: made once, and simulated")
try:  # as jop itself asks
    verilator = subprocess.run(["verilator", "--version"], capture_output=True).returncode == 0
except FileNotFoundError:
    verilator = False
if verilator:
    if runs("model"):
        fail("jop model makes the platform again")
    # A terminal that comes late, after a program so short would be over, and reads at its leisure.
    port = os.path.join(work, "console")
    p = subprocess.Popen([os.path.join(ROOT, "jop"), "model", "--console", port], cwd=work, stderr=subprocess.PIPE, text=True)
    said = p.stderr.readline()
    if not said.startswith(f"jop-model: {port} is /dev/pts/"):
        fail(f"jop model --console says\n{said}")
    time.sleep(12)
    heard = b""
    try:
        with open(port, "rb", buffering=0) as f:
            while c := f.read(4096):
                heard += c
                time.sleep(0.5)
    except FileNotFoundError:
        pass
    except OSError as e:  # the other end is gone
        if e.errno != errno.EIO:
            raise
    if b"Hello from JOP" not in heard or b"JVM exit!" not in heard:
        fail(f"a terminal that is late and slow sees only {heard}")
    if p.wait(10):
        fail(f"jop model --console ends with {p.returncode}")
    print("  on the simulated design, and with a terminal for its console")

    # Its microcode (item 243). First the boot code, from reset: where it is, in the words of
    # the source; steps; a breakpoint at a line; and variables by name.
    def microcode(*commands):
        r = subprocess.run([JOP, "microcode"], cwd=work, input="\n".join(commands) + "\n", capture_output=True, text=True, errors="replace", timeout=120)
        return (r.stdout + r.stderr).replace("\r", "")

    def shows(said, *lines):
        at = 0
        for l in lines:
            m = re.compile(l, re.M).search(said, at)
            if not m:
                fail(f"jop microcode has no line {l}{' after the ones before' if at else ''}, and says:\n{said}")
            at = m.end()

    source = open(os.path.join(ROOT, "asm/src/jvm.asm"), encoding="latin1").read().split("\n")
    where = lambda label: next(i for i, l in enumerate(source, 1) if l.startswith(label + ":"))
    said = microcode("", "s", "s 3", f"b jvm.asm:{where('iadd')}", "c", "r", "s", "v", "q")
    shows(said, r"^jvm_start +jvm\.asm:\d+ +nop", r"^jvm_start\+1 +jvm\.asm:", r"^jvm_start\+4 +jvm\.asm:",
          rf"^breakpoint: iadd +jvm\.asm:{where('iadd')} +iadd: +add nxt", r"^ +A +-?\d+ +0x", r"^ +mp +\d")
    # Then what a bytecode does: the sum it adds, seen before and after.
    stops = [(m[1], int(m[2]), int(m[3])) for m in re.finditer(r"^(?:breakpoint: )?(\S+) +\w+\.\w+:\d+ .*\n +A (-?\d+) .*? B (-?\d+) ", said, re.M)]
    i = [x[0] for x in stops].index("iadd")
    if (stops[i][1] + stops[i][2] - stops[i + 1][1]) % 2**32:
        fail(f"iadd adds {stops[i][1:]}, and has {stops[i + 1][1]}:\n{said}")
    # A label's own name, the next bytecode, the program's end, and what there is not.
    said = microcode("b nosuch", "b invokestatic", "c", "n", "d invokestatic", "zz", "x 4", "c")
    shows(said, r"^there is no nosuch", r"^breakpoint: invokestatic ", r"^\w+ +jvm\w*\.\w+:\d+ ", r"^there is no command zz", r"^ +A ", SAYS, r"^the program has ended")
    # The same for a program, an IDE's: a line of fields, between tabs, for each answer.
    with socket.create_server(("127.0.0.1", 0)) as free:
        number = free.getsockname()[1]
    d = subprocess.Popen([JOP, "microcode", "--listen", str(number)], cwd=work, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    end = time.time() + 60
    while True:
        try:
            line = socket.create_connection(("127.0.0.1", number)).makefile("rw", newline="\n")
            break
        except ConnectionRefusedError:
            if time.time() > end or d.poll() is not None:
                fail("jop microcode --listen does not listen")
            time.sleep(0.1)

    def asks(command, last):
        if command:
            line.write(command + "\n")
            line.flush()
        got = []
        while not got or got[-1][0] not in last:
            got.append(line.readline().rstrip("\n").split("\t"))
            if got[-1] == [""]:
                fail(f"jop microcode --listen ends after '{command}': {got}")
        return got

    began = asks("", ["stop"])[-1]
    there = asks(f"b jvm.asm:{where('iadd')}", ["at", "no"])[-1]
    if began[1:5] != ["begin", "jvm_start", "jvm.asm", str(where("jvm_start") + 3)] or there[2:] != ["iadd", "jvm.asm", str(where("iadd"))]:
        fail(f"jop microcode --listen begins with {began}, and has iadd at {there}")
    if asks("b nosuch.asm:3", ["at", "no"])[-1][0] != "no" or asks("zz", ["ok", "no"])[-1][0] != "no":
        fail("jop microcode --listen takes a line and a command that there are not")
    x = asks("c", ["stop"])[-1]
    y = asks("s", ["stop"])[-1]
    if x[1] != "break" or x[2] != "iadd" or y[1] != "step" or (int(x[6]) + int(x[7]) - int(y[6])) % 2**32:
        fail(f"iadd: {x} and then {y}")
    words, names = asks("x 10", ["ok"])[:-1], {v[1]: v[2] for v in asks("v", ["ok"])[:-1]}
    if [w[0] for w in words] != ["word"] * 10 or words[0][1:] != ["A", y[6]] or words[1][1:] != ["B", y[7]] or "mp" not in names:
        fail(f"the stack is {words}, and the variables {names}")
    # A question that comes while it runs, as from an IDE's view, holds up nothing that is behind it.
    asks("d iadd", ["ok"])
    said = asks("c\nx 4\nb iadd", ["stop", "end"])
    if [f[0] for f in said] != ["no", "at", "stop"] or said[0][1] != "it runs" or said[2][1:3] != ["break", "iadd"]:
        fail(f"to a question and a breakpoint while it runs, jop microcode --listen says {said}")
    # And the answers afterwards are to the questions: the design's "ok" to that breakpoint is nobody's.
    words, names = asks("x 10", ["ok"])[:-1], {v[1]: v[2] for v in asks("v", ["ok"])[:-1]}
    if len(words) != 10 or words[0][1:] != ["A", said[2][6]] or "mp" not in names or names["mp"] == "0":
        fail(f"after a breakpoint set while it runs, the stack is {words}, and the variables {names}")
    asks("d iadd", ["ok"])
    if asks("c", ["end", "stop"])[-1] != ["end"] or SAYS not in d.communicate(timeout=20)[0]:
        fail("the program does not run to its end under jop microcode --listen")
    # The boot loader's, which stands still for longer than a stalled USB adapter is given,
    # while jop run sends it the program.
    port = os.path.join(work, "board")
    d = subprocess.Popen([JOP, "microcode", "--board", "--console", port], cwd=work, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    heard = []
    threading.Thread(target=lambda: heard.extend(iter(d.stdout.readline, "")), daemon=True).start()

    def types(line, until="", times=1):
        if line:
            d.stdin.write(line + "\n")
            d.stdin.flush()
        end = time.time() + 60
        while sum(until in l for l in heard) < times:
            if time.time() > end:
                fail(f"jop microcode --board, after '{line}': no '{until}' in\n{''.join(heard)}")
            time.sleep(0.1)

    types("b rdy_got_byte", "  rdy_got_byte")
    types("c", port)
    loads = subprocess.Popen([JOP, "run", "--port", port], cwd=work, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    types("", "reset: jvm_start")
    types("c", "breakpoint: rdy_got_byte")  # the letter that reset it; and then what jop run says
    types("c", "breakpoint: rdy_got_byte", times=2)
    time.sleep(12)
    types("d rdy_got_byte")
    types("c")
    try:
        said = loads.communicate(timeout=60)[0]
    except subprocess.TimeoutExpired:
        loads.kill()
        said = f"nothing in a minute; the microcode's debugger\n{''.join(heard)}"
    if SAYS not in said:
        fail(f"a boot loader that was looked at for 12 s does not load the program; jop run says\n{said}")
    d.stdin.write("\nq\n")
    d.stdin.close()
    if d.wait(20):
        fail(f"jop microcode ends with {d.returncode}")
    print("  its microcode: the boot code, with a download, and what a bytecode does")
else:
    print("  without hardware simulation: Verilator is not installed")

base = open(TOML).read().strip()
for line, why in (('colour = "red"', "there is no 'colour'"), ('switches = "cores=2"', "switches is a list"), ('main = "x"', "main is there twice"),
                  ("port = /dev/x", "a line is <key>")):
    says(base, line)
    refused(why, "sim")
says('main = "src/Hello.java"')
refused("names no preset and no design", "sim")
says(base, 'switches = ["nosuch=1"]')
refused("unknown argument nosuch=1", "sim")
says(base, 'switches = ["cores=99"]')
refused("cpuCnt = 99 exceeds 16", "sim")
says(base, 'switches = ["debug=no"]')
refused("debug=no: take debug out of the switches", "sim")
says(base)
os.environ["JOP_DEV"] = work  # no port, and no board: not those of this computer
os.environ["OPENFPGALOADER"] = os.path.join(work, "none")
refused("no serial port was found", "run")
del os.environ["JOP_DEV"], os.environ["OPENFPGALOADER"]
says('preset = "xc7k325tDdr3"')
refused("which program?", "sim")
says(base)
if runs("sim"):
    fail("a design that was refused has replaced the one that is there")
print("  mistakes are refused, each in one line")

if verilator:
    # Made on a computer without Verilator, which is installed afterwards.
    none = os.path.join(work, "none")
    os.makedirs(none)
    with open(os.path.join(none, "verilator"), "w") as f:
        f.write("#!/bin/sh\nexit 1\n")
    os.chmod(os.path.join(none, "verilator"), 0o755)
    path = os.environ["PATH"]
    os.environ["PATH"] = none + ":" + path
    says('preset = "xc7k325tDdr3"', 'main = "src/Hello.java"', 'switches = ["debug"]')
    if not runs("sim"):
        fail("another design is not made")
    refused("hardware simulation needs Verilator, which is not installed", "model")
    os.environ["PATH"] = path
    if not runs("model"):
        fail("once Verilator is there, the platform is not made again with it")
    if runs("model"):
        fail("it is made again and again")
    # As jop settings shows it.
    says('preset = "xc7k325tDdr3"', 'main = "src/Hello.java"', 'switches = ["debug=yes"]')
    if runs("sim"):
        fail("debug=yes is another design than debug")
    print("  without Verilator, and once it is installed")

# Another design: its clock is what the program can see of it.
platform = lambda: jop("platform", "info")
if "cores = 1" not in platform():
    fail("the platform is not the preset's")
says('preset = "wukongSdrSmp"', 'main = "src/Hello.java"', 'switches = ["cores=2", "mhz=75"]')
if not runs("sim"):
    fail("jop.toml asks for another design, and it is not made")
if not re.search(r"^cores = 2$", platform(), re.M) or "clock-hz = 75000000" not in platform():
    fail(f"the platform is not the one jop.toml asks for:\n{platform()}")
# The switches it could have, what they are at, and what they would be at.
settings = jop("settings")
for line in (r"cores +2 +\(else 4\) .* 8 ", r"mhz +75 +\(else 100\)", r"stackcache +\d+ .* 4096", r"mig +no +cannot be set: .*has no MIG"):
    if not re.search("^" + line, settings, re.M):
        fail(f"jop settings has no line {line}:\n{settings}")
# As if the repository had changed since.
made = os.path.join(work, ".jop/made.properties")
text = open(made).read()
open(made, "w").write(re.sub(r"newest=(\d+)", lambda m: f"newest={int(m.group(1)) - 1}", text))
if not runs("sim"):
    fail("the repository is newer than the platform, and it is not made again")
print("  made again for another design, and for a newer repository")

# A design of the project's own: a preset to begin with, and then its own file.
says(base)
if "design.toml" not in jop("design"):
    fail("jop design writes no design.toml")
own = os.path.join(work, "design.toml")
text = open(own).read()
if text != open(os.path.join(ROOT, "presets/qmtech-xc7k325t/xc7k325tDdr3.toml")).read():
    fail("jop design does not begin with the preset's file")
if (said := open(TOML).read()) != base.replace('preset = "xc7k325tDdr3"', 'design = "design.toml"') + "\n":
    fail(f"jop design makes jop.toml\n{said}")
refused("has a design of its own already", "design")
if not runs("sim") or runs("sim"):
    fail("the project's own design is not made, once")
open(own, "w").write(text.replace('name = "main"', 'name = "main"\ncpuCnt = 2'))
if not runs("sim") or not re.search(r"^cores = 2$", platform(), re.M):
    fail(f"the design file asks for two cores, and the platform has not\n{platform()}")
# Its name is this folder's alone, so what the repository has built of it goes at the end.
built = re.search(r"^platform=jop-(design_[0-9a-f]{8})$", open(os.path.join(work, ".jop/made.properties")).read(), re.M).group(1)
open(own, "w").write(text.replace("hasCardTable = true", "hasCardTabel = true"))
refused(f"{own}: systems[0].coreConfig.memConfig", "sim")
open(own, "w").write(text.replace("[[systems.plls]]", "[[systems.plls"))
refused(f"{own}: TOML: ", "sim")
os.remove(own)
refused("design.toml is not there", "sim")
says(base, 'design = "design.toml"')
refused("a preset or a design, not both", "sim")
print("  a design of its own, begun from a preset")

if "--port" in sys.argv:
    port = sys.argv[sys.argv.index("--port") + 1]
    says(base, f'port = "{port}"')
    runs("run", "--as-it-is")
    print("  on the board")
shutil.rmtree(work)
shutil.rmtree(os.path.join(ROOT, "build", built))
print("PASS")
