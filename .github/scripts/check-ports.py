#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone: a port that talks taken for a board, nothing kept for the
# next time, a byte sent while listening, and one that waits taken before the last one used.
"""The board's serial ports are found, on anybody's computer (status item 246).

    check-ports.py <platform folder>       made with MODEL=yes and debug=<part>

The boards are the platform's own design, simulated: its boot loader and its debugger, on
pseudo-terminals in a folder that stands for /dev ($JOP_DEV). Beside them are one port that says
nothing, one that talks all the time, and one that another program has open. To those not one
byte may be sent, for it could mean something to what is connected there.
"""
import os
import pty
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import tty

platform = os.path.abspath(sys.argv[1])
work = tempfile.mkdtemp(prefix="jop-ports")
dev = os.path.join(work, "dev")
os.makedirs(os.path.join(dev, "serial/by-id"))
env = {**os.environ, "JOP_DEV": dev, "XDG_CONFIG_HOME": os.path.join(work, "config")}
SAYS = "found, and running"
open(os.path.join(work, "Found.java"), "w").write(
    'public class Found { public static void main(String[] a) { int n = 7; System.out.println("' + SAYS + '"); } }\n')
running = []


def fail(what):
    for p in running:
        p.kill()
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def named(tty_name, adapter):
    os.symlink(f"../../{tty_name}", os.path.join(dev, "serial/by-id", adapter))


class Stranger(threading.Thread):
    """Something else on a serial port, that keeps what it is sent."""

    def __init__(self, name, adapter, talks):
        super().__init__(daemon=True)
        self.fd, other = pty.openpty()
        tty.setraw(other)
        self.got, self.talks = b"", talks
        os.symlink(os.ttyname(other), os.path.join(dev, name))
        os.close(other)  # or it would be in use, by this program
        named(name, adapter)
        self.start()

    def run(self):
        if self.talks:
            threading.Thread(target=self.talk, daemon=True).start()
        while True:
            try:
                self.got += os.read(self.fd, 100)
            except OSError:  # nobody has it open
                time.sleep(0.01)

    def talk(self):
        while True:
            os.write(self.fd, b"temperature 21\r\n\xaa")
            time.sleep(0.05)


def board(console, debugger, adapter):
    p = subprocess.Popen([os.path.join(platform, "model/serial/jop-model"), "--board", "--console", os.path.join(dev, console),
                          "--debug-line", os.path.join(dev, debugger)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    running.append(p)
    end = time.time() + 20
    while not (os.path.lexists(os.path.join(dev, console)) and os.path.lexists(os.path.join(dev, debugger))):
        if time.time() > end:
            fail("the simulated board does not start")
        time.sleep(0.05)
    named(console, adapter + "-if03")
    named(debugger, adapter + "-if01")
    return p


def jop(*args, ok=True, seconds=90):
    try:
        r = subprocess.run([os.path.join(platform, "jop"), *args], cwd=work, env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=seconds)
    except subprocess.TimeoutExpired as e:
        fail(f"jop {' '.join(args)} does not end; it says {e.stdout} {e.stderr}")
    if (r.returncode == 0) != ok:
        fail(f"jop {' '.join(args)} ends with {r.returncode}:\n{r.stdout}{r.stderr}")
    return r.stdout + r.stderr


def state(said, name):
    m = re.search(rf"^\S*/{name} .*$", said, re.M)
    return m[0] if m else fail(f"jop ports does not have {name}:\n{said}")


# ---- nothing is connected ----
if "no serial port" not in jop("run", "Found.java", ok=False):
    fail("without any port, it does not say so")

silent = Stranger("ttyACM0", "usb-Some_Silent_1-if00", False)
talks = Stranger("ttyUSB0", "usb-Some_Meter_2-if00-port0", True)
held = Stranger("ttyUSB1", "usb-Some_Held_3-if00-port0", False)
holder = subprocess.Popen(["sleep", "1000"], stdin=open(os.path.join(dev, "ttyUSB1")))
running.append(holder)

# ---- none of them is a JOP ----
said = jop("run", "Found.java", ok=False)
if "ttyACM0" not in said or "ttyUSB0" not in said:
    fail(f"without a board, it does not say which ports there are:\n{said}")

# ---- one board, that waits ----
one = board("ttyACM5", "ttyACM4", "usb-A_Pico_4")
said = jop("ports")
if "waits for a program" not in state(said, "ttyACM5") or "sleep" not in state(said, "ttyUSB1") or "in use" in state(said, "ttyACM0") + state(said, "ttyUSB0"):
    fail(f"jop ports says\n{said}")
for other in ("ttyACM0", "ttyUSB0", "ttyUSB1", "ttyACM4"):
    if "waits for a program" in state(said, other):
        fail(f"{other} is not a board:\n{said}")
said = jop("run", "Found.java")
if SAYS not in said or "ttyACM5" not in said:
    fail(f"the board is not found:\n{said}")
print("  a board that waits is found, among other things")

# ---- the same, when its program has ended and it is silent: it was there before ----
said = jop("run", "Found.java")
if SAYS not in said or "ttyACM5" not in said:
    fail(f"a board that has been there is not found again:\n{said}")
print("  and again when it is silent")

# ---- and its debugger ----
p = subprocess.Popen([os.path.join(platform, "jop"), "debug", "Found.java", "--board", "--listen", "0"], cwd=work, env=env, stdin=subprocess.DEVNULL,
                     stdout=open(os.path.join(work, "debug.txt"), "w"), stderr=subprocess.STDOUT)
running.append(p)
end = time.time() + 90
while not (m := re.search(r"address: (\d+)", open(os.path.join(work, "debug.txt")).read())):
    if time.time() > end or p.poll() is not None:
        fail("the debugger's port is not found:\n" + open(os.path.join(work, "debug.txt")).read())
    time.sleep(0.1)
p.kill()
print("  its debugger too")

if "debugger is on" not in (said := open(os.path.join(work, "debug.txt")).read()) or "ttyACM4" not in said:
    fail(f"it does not say where the debugger is:\n{said}")

# ---- silent, and never used before: by the USB chip that this kind of board has ----
fits = os.path.join(work, "platform")
shutil.copytree(platform, fits, symlinks=True)
with open(os.path.join(fits, "platform.toml")) as f:
    toml = f.read()
if toml.count('part = "PICO_UART1"') != 1:
    fail("the platform's console is not on PICO_UART1")
with open(os.path.join(fits, "platform.toml"), "w") as f:
    f.write(toml.replace('part = "PICO_UART1"', 'part = "CP2102N"'))


def chip(name, vendor, product):
    at = os.path.join(dev, "sys", name, "device")
    os.makedirs(at, exist_ok=True)
    for f, v in (("idVendor", vendor), ("idProduct", product)):
        with open(os.path.join(at, f), "w") as o:
            o.write(v + "\n")


chip("ttyACM5", "10c4", "ea60")
chip("ttyACM4", "10c4", "ea61")
chip("ttyACM0", "0403", "6010")
real, platform = platform, fits
shutil.rmtree(env["XDG_CONFIG_HOME"], ignore_errors=True)
said = jop("run", "Found.java")
if SAYS not in said or "ttyACM5" not in said:
    fail(f"a silent board is not found by its USB chip:\n{said}")
shutil.rmtree(env["XDG_CONFIG_HOME"], ignore_errors=True)
chip("ttyACM0", "10c4", "ea60")
said = jop("run", "Found.java", ok=False)
if "ttyACM5" not in said or "ttyACM0" not in said or "ttyUSB0" in said:
    fail(f"of two with that chip it does not ask which, or lists others too:\n{said}")
shutil.rmtree(os.path.join(dev, "sys"))
platform = real
print("  a silent one by its USB chip")

# ---- two boards of a kind, that wait ----
shutil.rmtree(env["XDG_CONFIG_HOME"], ignore_errors=True)
one.kill()
one.wait()
for f in ("ttyACM5", "ttyACM4", "serial/by-id/usb-A_Pico_4-if03", "serial/by-id/usb-A_Pico_4-if01"):
    if os.path.lexists(os.path.join(dev, f)):
        os.unlink(os.path.join(dev, f))
board("ttyACM5", "ttyACM4", "usb-A_Pico_4")
board("ttyACM7", "ttyACM6", "usb-A_Pico_5")
said = jop("run", "Found.java", ok=False)
if "ttyACM5" not in said or "ttyACM7" not in said or "ttyACM0" in said:
    fail(f"of two boards that wait, it does not ask which:\n{said}")
said = jop("run", "Found.java", "--port", os.path.join(dev, "ttyACM7"))
if SAYS not in said:
    fail(f"on the one that was named:\n{said}")
said = jop("run", "Found.java")
if SAYS not in said or "ttyACM7" not in said:
    fail(f"of two, it does not take the one that was named before, though the other one waits:\n{said}")
print("  of two, the one that was named once")

for s, what in ((silent, "silent"), (talks, "talking"), (held, "held")):
    if s.got:
        fail(f"the {what} port was sent {s.got}")
print("  and nothing was sent to anybody else")
for p in running:
    p.kill()
shutil.rmtree(work)
print("PASS")
