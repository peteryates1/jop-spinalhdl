#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2027-01-02, each alone: a project, and a platform, that do not ask which system; one board's console
# waited for after loading; the first that waits taken for this system's; the other system's not left
# out; and both kept under one name.
"""A design with two systems on one FPGA, each with a console of its own, from projects (status item 247).

    check-two-systems.py                  needs Verilator

Two projects of wukongDualIndependent, one for each system: jop.toml says which. A stand-in for
openFPGALoader ($OPENFPGALOADER) loads the board, whereupon both systems come up, each the design's
own hardware simulated, on two pseudo-terminals in a folder that stands for /dev ($JOP_DEV).
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))
JOP = os.path.join(ROOT, "jop")
work = tempfile.mkdtemp(prefix="jop-two")
dev, pids, log = os.path.join(work, "dev"), os.path.join(work, "pids"), os.path.join(work, "loads")
os.makedirs(os.path.join(dev, "serial/by-id"))
SAYS = "Hello from JOP, 1 to 100 is 5050"
FOLDER = {n: os.path.join(work, n) for n in ("ddr3", "sdr", "other")}
# What a program says of itself when it starts.
IS = {n: f"JOP wukongDualIndependent on wukong-xc7a100t-dual, {n} with 1 core, 100 MHz" for n in ("ddr3", "sdr")}
fake = os.path.join(work, "openFPGALoader")
env = {**os.environ, "OPENFPGALOADER": fake, "JOP_DEV": dev, "XDG_CONFIG_HOME": os.path.join(work, "config")}

none = os.path.join(work, "without")
os.makedirs(none, exist_ok=True)
with open(os.path.join(none, "verilator"), "w") as f:
    f.write("#!/bin/sh\nexit 1\n")
os.chmod(os.path.join(none, "verilator"), 0o755)


def clear():
    if os.path.exists(pids):
        for p in open(pids).read().split():
            subprocess.run(["kill", p], stderr=subprocess.DEVNULL)
        os.unlink(pids)


def fail(what):
    clear()
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def jop(project, *args):
    # One project does without hardware simulation, which takes long to make.
    path = os.environ["PATH"] if project != "other" else none + ":" + os.environ["PATH"]
    r = subprocess.run([JOP, *args], cwd=FOLDER[project], env={**env, "PATH": path}, stdin=subprocess.DEVNULL, capture_output=True, text=True, errors="replace", timeout=900)
    return (r.stdout + r.stderr).replace("\r", "")


def made(project):
    """The platform that jop has made for it."""
    return os.path.join(FOLDER[project], ".jop", re.search(r"^platform=(.*)$", open(os.path.join(FOLDER[project], ".jop/made.properties")).read(), re.M)[1])


def refused(why, project, *args):
    said = jop(project, *args)
    line = said.strip().split("\n")[-1]
    if not line.startswith("jop: ") or why not in line or "\tat " in said:
        fail(f"jop {' '.join(args)} should say '{why}' in one line, and says:\n{said}")


def runs(project, port, *args):
    for _ in range(4):  # on a busy computer a simulated board is not always heard in the time that there is to listen
        said = jop(project, "run", "--as-it-is", *args)
        if "which port is the console of" not in said:
            break
    if SAYS not in said or IS[project] not in said or port not in said + " ".join(args):
        fail(f"{project}'s program does not run on {port}:\n{said}")


def asks(project, has, hasnot=()):
    said = jop(project, "run", "--as-it-is")
    if f"which port is the console of {project}?" not in said or SAYS in said or any(p not in said for p in has) or any(p in said for p in hasnot):
        fail(f"of {project}'s console it should ask, with {has} and not {hasnot}, and says:\n{said}")


for name, folder in FOLDER.items():
    os.makedirs(folder)
    shutil.copy(os.path.join(ROOT, "examples/hello/Hello.java"), folder)
    with open(os.path.join(folder, "jop.toml"), "w") as f:
        f.write('preset = "wukongDualIndependent"\nmain = "Hello.java"\n' + (f'system = "{name}"\n' if name != "other" else ""))

# ---- nobody has said which ----
os.makedirs(os.path.join(FOLDER["other"], "test"))
if SAYS not in (said := jop("other", "sim")):
    fail(f"a project that names no system is not simulated:\n{said}")
for command in (["run"], ["run", "--port", "/dev/null"], ["test", "--board"]):
    refused('which one the program is for: system = "ddr3"', "other", *command)
# A platform that somebody was given, and there is no jop.toml.
r = subprocess.run([os.path.join(made("other"), "jop"), "run", "Hello.java", "--port", "/dev/null"], cwd=FOLDER["other"], env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120)
if "Whoever makes it adds JOP_SYSTEM=ddr3" not in r.stderr or r.returncode == 0:
    fail(f"a platform for none of the two says\n{r.stdout}{r.stderr}")
with open(os.path.join(FOLDER["other"], "jop.toml"), "a") as f:
    f.write('system = "dram"\n')
refused("the design has no system dram; it has ddr3, sdr", "other", "sim")
print("  a program is for one of the two, and has to say which")

# ---- each has its own system's constants ----
for name in ("ddr3", "sdr"):
    if SAYS not in (said := jop(name, "sim")) or IS[name] not in said:
        fail(f"{name}'s program is not made for it:\n{said}")
    info = jop(name, "platform", "info")
    if re.findall(r'^name = "(ddr3|sdr)"$', info, re.M)[0] != name:
        fail(f"the platform of {name} is of\n{info}")
print("  and is made for that one")

# ---- a board that is loaded ----
chip = re.search(r'^fpga-idcode = "([0-9a-f]{8})"', jop("sdr", "platform", "info"), re.M)[1]
model = {n: os.path.join(made(n), "model/serial/jop-model") for n in ("ddr3", "sdr")}
design = os.path.join(work, "design.bit")
open(design, "w").write("a bitstream")
with open(fake, "w") as f:
    f.write(f"""#!/usr/bin/env python3
import os, subprocess, sys
a = sys.argv[1:]
if a == ["--scan-usb"]:
    print("Bus device vid:pid       probe_type  manufacturer serial           product")
    print("001 029    0x1209:0xc0ca dirtyJtag   Jean THOMAS  AAAAAAAAAAAAAAAA Pico Dirty JTAG")
elif "--detect" in a:
    print("index 0:\\n\\tidcode 0x{chip.lstrip('0')}\\n\\tmanufacturer xilinx")
else:
    open({log!r}, "a").write(a[-1] + "\\n")
    for port, model in (("ttyACM5", {model['ddr3']!r}), ("ttyACM3", {model['sdr']!r})):
        p = subprocess.Popen([model, "--board", "--console", {dev!r} + "/" + port], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
        open({pids!r}, "a").write(str(p.pid) + "\\n")
        link = {dev!r} + "/serial/by-id/usb-A_Pico-if0" + port[-1]
        if not os.path.lexists(link):
            os.symlink("../../" + port, link)
    print("Done")
""")
os.chmod(fake, 0o755)
said = jop("sdr", "load", "--design", design)
if not os.path.exists(log) or "ttyACM5" not in said or "ttyACM3" not in said or "sdr and ddr3, wait for a program each" not in said:
    fail(f"after loading, it does not say where the two wait:\n{said}")
print("  loaded, both are heard")

# ---- whose console is which cannot be heard: it is asked once, and the other is the one that is left ----
asks("sdr", ["ttyACM3", "ttyACM5", "J11_UART"])
runs("sdr", "ttyACM3", "--port", os.path.join(dev, "ttyACM3"))
# Loaded again, so that both wait.
clear()
if "wait for a program each" not in (said := jop("sdr", "load", "--design", design)):
    fail(f"loaded again, it says\n{said}")
runs("ddr3", "ttyACM5")
runs("sdr", "ttyACM3")
runs("ddr3", "ttyACM5")
print("  one is named once, the other is the one that is left, and both are remembered")
shutil.rmtree(env["XDG_CONFIG_HOME"])
asks("ddr3", ["ttyACM3", "ttyACM5", "PICO_UART1"])
print("  and never guessed")

clear()
shutil.rmtree(work)
print("PASS")
