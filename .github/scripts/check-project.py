#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-30, each alone in Project.java: another design in jop.toml not noticed,
# a newer repository not noticed, the platform made every time, the switches left out, and the
# program looked for in the folder the command is given in. The design file's part and the
# settings' were red before there were any.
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
import subprocess
import sys
import tempfile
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
refused("no preset nosuch", "init", "nosuch")
jop("init", "xc7k325tDdr3")
if 'preset = "xc7k325tDdr3"\nmain = "src/Hello.java"\n' not in open(TOML).read():
    fail(f"jop init writes\n{open(TOML).read()}")
refused("is there already", "init", "xc7k325tDdr3")

if not runs("sim"):
    fail("the first jop sim makes no platform")
if not open(os.path.join(work, ".jop/make.log")).read().startswith(f"make: Entering directory '{ROOT}/asm'"):
    fail("the microcode is not made first, and a fresh clone has none")
if runs("sim", where=os.path.join(work, "src")):
    fail("a second one makes it again, with nothing new")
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
else:
    print("  without the simulated design: Verilator is not installed")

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
says(base)
refused("which port is the board's console on?", "run")
says('preset = "xc7k325tDdr3"')
refused("which program?", "sim")
says(base)
if runs("sim"):
    fail("a design that was refused has replaced the one that is there")
print("  mistakes are refused, each in one line")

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
    runs("run")
    print("  on the board")
shutil.rmtree(work)
shutil.rmtree(os.path.join(ROOT, "build", built))
print("PASS")
