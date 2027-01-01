#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone: the chip not looked at, its version taken for a part of it, the
# programmer not remembered, the console not learned, a load that fails taken for one, and
# loading although the board has the design.
# And 2027-01-01 with a board that was there before and was heard only once: it was taken for
# the one that was loaded, as CI had it on a busy computer.
"""`jop load` finds the programmer that has the design's FPGA, and then the board's console (status item 247).

    check-load.py <platform folder>       made with MODEL=yes and debug=<part>

A stand-in for openFPGALoader ($OPENFPGALOADER) has five programmers, whose lines are those that
the real one printed on 2026-12-31: one with another chip, one with none, two with the design's, and one
that nobody may use. Loaded through one of them, the design's own hardware, simulated, comes up
on a pseudo-terminal, as a board does. So what it is loaded through, and which port is its console
from then on, are both to be seen.
"""
import os
import pty
import re
import select
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import tty

platform = os.path.abspath(sys.argv[1])
work = tempfile.mkdtemp(prefix="jop-load")
dev = os.path.join(work, "dev")
os.makedirs(os.path.join(dev, "serial/by-id"))
chip = re.search(r'^fpga-idcode = "([0-9a-f]{8})"', open(os.path.join(platform, "platform.toml")).read(), re.M)[1]
log, pids = os.path.join(work, "loads"), os.path.join(work, "pids")
SAYS = "loaded, and running"
open(os.path.join(work, "Up.java"), "w").write('public class Up { public static void main(String[] a) { System.out.println("' + SAYS + '"); } }\n')
design = os.path.join(work, "design.bit")
open(design, "w").write("a bitstream 1234ABCD")

fake = os.path.join(work, "openFPGALoader")
with open(fake, "w") as f:
    f.write(f"""#!/usr/bin/env python3
import os, subprocess, sys, time
a = sys.argv[1:]
two = os.path.exists({os.path.join(work, "two")!r})
if a == ["--scan-usb"]:
    print("Bus device vid:pid       probe_type  manufacturer serial           product")
    print("001 022    0x09fb:0x6001 usb-blaster Pico         0123abcd         USB Blaster")
    print("001 020    0x0403:0x6010 FTDI2232    Xilinx       000000           Alchitry Au V2")
    print("001 029    0x1209:0xc0ca dirtyJtag   Jean THOMAS  AAAAAAAAAAAAAAAA Pico Dirty JTAG")
    if two:
        print("001 035    0x1209:0xc0ca dirtyJtag   Jean THOMAS  BBBBBBBBBBBBBBBB Pico Dirty JTAG")
    print("001 040    0x1209:0xc0ca dirtyJtag   Jean THOMAS  CCCCCCCCCCCCCCCC Pico Dirty JTAG")
    sys.exit()
cable, at = a[a.index("-c") + 1], a[a.index("--busdev-num") + 1]
chips = {{("usb-blaster", "1:22"): "0x20f70dd", ("ft2232", "1:20"): None, ("dirtyJtag", "1:29"): "0x{chip.lstrip('0')}", ("dirtyJtag", "1:35"): "0x5{chip[1:]}"}}
if "--detect" in a:
    if (cable, at) == ("dirtyJtag", "1:40"):
        print("JTAG init failed with: unable to open device (Permissions?)")
        sys.exit(1)
    c = chips[cable, at]
    print("Jtag frequency : requested 6000000 Hz -> real 6000000 Hz")
    print("index 0:\\n\\tidcode " + c + "\\n\\tmanufacturer xilinx\\n\\tfamily kintex7\\n\\tmodel  xc7k325t\\n\\tirlength 6" if c else "found 0 devices")
    sys.exit()
code = {work!r} + "/code-" + at.replace(":", "-")
if a[-1].endswith(".svf"):
    # The chip's user code: that of what was loaded, or none.
    import re
    text = open(a[-1]).read()
    if "SIR 6 TDI (08);" not in text:
        print("the user code of a series 7 is not asked for so")
        sys.exit(1)
    want, has = re.search(r"TDO \\((\\w+)\\)", text)[1], open(code).read() if os.path.exists(code) else "FFFFFFFF"
    print("Reading " + a[-1] + " with 8 lines" + ("" if has == want else "TDO value " + has + " isn't the one expected: " + want) + "\\nend of SVF file")
    sys.exit(has != want)
with open({log!r}, "a") as f:
    f.write(cable + " " + at + " " + a[-1] + "\\n")
if open(a[-1]).read() == "broken":
    print("Error: Failed to program FPGA: done 0")
    sys.exit(1)
open(code, "w").write(open(a[-1]).read()[-8:])
n = {{"1:29": "5", "1:35": "7"}}[at]
p = subprocess.Popen([{os.path.join(platform, "model/serial/jop-model")!r}, "--board", "--console", {dev!r} + "/ttyACM" + n],
                     stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
open({pids!r}, "a").write(str(p.pid) + "\\n")
link = {dev!r} + "/serial/by-id/usb-A_Pico_" + n + "-if03"
if not os.path.lexists(link):
    os.symlink("../../ttyACM" + n, link)
print("Load SRAM: [====] 100.00%\\nDone")
""")
os.chmod(fake, 0o755)
env = {**os.environ, "OPENFPGALOADER": fake, "JOP_DEV": dev, "XDG_CONFIG_HOME": os.path.join(work, "config")}


def fail(what):
    clear()
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def clear():
    if os.path.exists(pids):
        for p in open(pids).read().split():
            subprocess.run(["kill", p], stderr=subprocess.DEVNULL)
        os.unlink(pids)


def jop(*args, ok=True):
    r = subprocess.run([os.path.join(platform, "jop"), *args], cwd=work, env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120)
    if (r.returncode == 0) != ok:
        fail(f"jop {' '.join(args)} ends with {r.returncode}:\n{r.stdout}{r.stderr}")
    return r.stdout + r.stderr


def loads():
    return open(log).read().split("\n")[:-1] if os.path.exists(log) else []


# ---- one has the chip ----
said = jop("load", "--design", design)
if loads() != [f"dirtyJtag 1:29 {design}"]:
    fail(f"it is loaded through {loads()}:\n{said}")
if "ttyACM5" not in said:
    fail(f"it does not say where the board waits:\n{said}")
said = jop("run", "Up.java")
if SAYS not in said or "ttyACM5" not in said:
    fail(f"the board that was loaded is not the one that is run on:\n{said}")
print("  through the programmer that has the chip, and the board is found by its coming up")

# ---- only if the board has another one ----
jop("load", "--design", design, "--fingerprint", "1234abcd", "--if-needed")
if len(loads()) != 1:
    fail(f"the board has the design, and it is loaded again: {loads()}")
if jop("fpga", "--fingerprint", "1234abcd", "--timing", "met") != "built\tyes\nboard\tyes\n" or "board\tno" not in jop("fpga", "--fingerprint", "1234abce", "--timing", "missed"):
    fail("jop fpga does not say whether the board has the design")
clear()
open(design, "w").write("another one 0000BEEF")
if "has another design" not in (said := jop("load", "--design", design, "--fingerprint", "0000beef", "--if-needed")) or len(loads()) != 2:
    fail(f"the board has another design, and it is not loaded: {loads()}\n{said}")
print("  again only if the board has another design")

# ---- two have it ----
clear()
open(os.path.join(work, "two"), "w").close()
shutil.rmtree(env["XDG_CONFIG_HOME"])
os.unlink(log)
said = jop("load", "--design", design, ok=False)
if loads() or "AAAAAAAAAAAAAAAA" not in said or "BBBBBBBBBBBBBBBB" not in said or "0123abcd" in said:
    fail(f"of two with the chip it does not ask which, or loads: {loads()}\n{said}")
jop("load", "--design", design, "--programmer", "BBBBBBBBBBBBBBBB")
clear()
# Another board waits as well, as somebody else's does: which one was loaded has to be known.
other = subprocess.Popen([os.path.join(platform, "model/serial/jop-model"), "--board", "--console", dev + "/ttyACM9"],
                         stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
open(pids, "a").write(f"{other.pid}\n")
while "waits" not in jop("ports"):
    time.sleep(0.2)
jop("load", "--design", design)
if loads() != [f"dirtyJtag 1:35 {design}"] * 2:
    fail(f"the one that was named is not remembered: {loads()}")
if SAYS not in (said := jop("run", "Up.java")) or "ttyACM7" not in said:
    fail(f"after the other one was loaded, it runs on\n{said}")
print("  of two, the one that was named once")

# ---- somebody else's board, which is hard to hear ----
clear()
rare, port = pty.openpty()
tty.setraw(port)
os.symlink(os.ttyname(port), os.path.join(dev, "ttyACM8"))
os.close(port)          # or it is in use, and nobody listens there
loaded = len(loads())


def seldom():
    """The sign once for each who listens, and all the time once the other one has been loaded."""
    there = select.poll()
    there.register(rare, 0)
    listened = 0
    while True:
        time.sleep(0.05)
        listened = 0 if there.poll(0) else listened + 1     # hung up: nobody has it open
        if listened and len(loads()) > loaded or listened == 6:
            os.write(rare, b"\xaa")


threading.Thread(target=seldom, daemon=True).start()
if "ttyACM8" not in jop("ports"):
    fail("the port of the board that is hard to hear is not seen")
if "ttyACM7" not in (said := jop("load", "--design", design)) or "ttyACM8" in said:
    fail(f"a board that waited before, and was hard to hear, is taken for the one that was loaded:\n{said}")
os.unlink(os.path.join(dev, "ttyACM8"))
print("  and not one that was there before, however seldom it was heard")

# ---- it does not load; and nobody has the chip ----
open(design, "w").write("broken")
if "done 0" not in (said := jop("load", "--design", design, ok=False)):
    fail(f"of a load that fails it says\n{said}")
with open(fake) as f:
    text = f.read()
with open(fake, "w") as f:
    f.write(text.replace(chip.lstrip("0"), "3622093").replace("5" + chip[1:], "3622093"))
said = jop("load", "--design", design, "--programmer", "BBBBBBBBBBBBBBBB", ok=False)
if "no programmer has" not in said or "Permissions" not in said:
    fail(f"without the chip, and with one that may not be used, it says\n{said}")
env["OPENFPGALOADER"] = os.path.join(work, "nothing")
if "openFPGALoader" not in (said := jop("load", "--design", design, ok=False)) or "\tat " in said:
    fail(f"without openFPGALoader it says\n{said}")
before = loads()
if "is not known" not in jop("load", "--design", design, "--fingerprint", "0000beef", "--if-needed") or loads() != before:
    fail("where it cannot be asked, a run is not to be held up")
print("  and what is wrong if it does not go")
clear()
shutil.rmtree(work)
print("PASS")
