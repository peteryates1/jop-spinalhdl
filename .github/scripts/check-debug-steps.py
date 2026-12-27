#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-27 with DebugStop given the address the method cache's fill counts up
# in place of the method's start: the RTL ends on its own assertion, "FAIL: the RTL has gone".
"""The simulator and the hardware, a bytecode at a time (status item 224, step 5.6).

    check-debug-steps.py <platform folder> <image.jop> <class> <steps> <port> [<design>...]

Both have the debug protocol, JopSim and the RTL, which the jop.system.JopDebugSim on this
port simulates in this design ("stackcache=8192"). Each runs to a breakpoint on this
class's main and is stepped from there on, and after every step both have to be at the same
bytecode, with the same stack pointer and the same frame.

The program has to do the same on both: it must not ask for the time.
"""
import os
import re
import socket
import struct
import subprocess
import sys

HERE = os.path.dirname(os.path.realpath(__file__))
HALT, RESUME, STEP, STATUS, REGISTERS, BREAKPOINT, ALL = 0x01, 0x02, 0x04, 0x06, 0x10, 0x20, 0xff
HALTED, ACK = 0xc0, 0x80


def crc(data):
    c = 0
    for b in data:
        c ^= b
        for _ in range(8):
            c = c >> 1 ^ 0x8c if c & 1 else c >> 1
    return c


class Core:
    """Core 0 of a JOP that `command` starts, which connects to the port it is told."""

    def __init__(self, name, command, env=None):
        door = socket.create_server(("127.0.0.1", 0))
        door.settimeout(300)
        self.name = name
        self.process = subprocess.Popen([c.replace("PORT", str(door.getsockname()[1])) for c in command],
                                        stdout=subprocess.DEVNULL, env=env)
        self.line, _ = door.accept()
        self.line.settimeout(60)
        self.halts = 0
        self.ask(HALT, ALL)
        # Told to halt before its first bytecode, it is there in a moment.
        while self.ask(STATUS)[0] & 3 != 1:
            pass

    def read(self, n):
        data = b""
        while len(data) < n:
            some = self.line.recv(n - len(data))
            if not some:
                sys.exit(f"FAIL: {self.name} has gone")
            data += some
        return data

    def frame(self):
        while self.read(1) != b"\xa5":
            pass
        head = self.read(4)
        data = self.read(struct.unpack(">H", head[1:3])[0])
        if self.read(1)[0] != crc(head + data):
            sys.exit(f"FAIL: {self.name} sends a damaged frame")
        return head[0], data

    def ask(self, kind, core=0, data=b""):
        body = bytes([kind, 0, len(data), core]) + data
        self.line.sendall(b"\xa5" + body + bytes([crc(body)]))
        while (f := self.frame())[0] == HALTED:
            self.halts += 1
        return f[1]

    def go(self, how):
        self.halts = 0
        self.ask(how)
        if self.halts == 0 and (f := self.frame())[0] != HALTED:
            sys.exit(f"FAIL: {self.name} says {f} and not that it has halted")

    def goto(self, address):
        self.ask(BREAKPOINT, 0, b"\x02" + struct.pack(">I", address))
        self.go(RESUME)
        if (at := self.where()["at"]) != address:
            sys.exit(f"FAIL: {self.name} halts at {at} for a breakpoint at {address}")

    def where(self):
        r = struct.unpack(">16I", self.ask(REGISTERS))
        return {"at": r[15], "sp": r[4], "vp": r[5]}


def main():
    platform, image, program, steps, port, *design = sys.argv[1:]
    flags = open(f"{platform}/tools/simulator.flags").read().split()
    # What JopDebugHarness has.
    flags = [f for f in flags if not f.startswith("-Dmemwords=")] + ["-Dmemwords=262144"]
    sim = Core("JopSim", ["java", "-Djopsim.quiet=true", "-Djopsim.debug=PORT", *flags,
                          "-cp", f"{platform}/tools/jopsim.jar", "com.jopdesign.tools.JopSim", image])
    rtl = Core("the RTL", [f"{HERE}/rtl-simulator.py", os.path.abspath(image), "PORT"],
               dict(os.environ, JOP_RTL_PORT=port, JOP_RTL_DESIGN=" ".join(design)))
    depth, methods, starts, owner = 0, set(), {}, None
    for line in open(image + ".debug"):
        f = line.rstrip("\n").split("\t")
        if f[0] == "class":
            owner = f[1]
        if f[0] == "method" and int(f[5]) > 0:
            starts[4 * int(f[4])] = f"{owner}.{f[1]}"
    main = next(a for a, name in starts.items() if name == program + ".main")
    sim.goto(main)
    rtl.goto(main)
    for n in range(int(steps)):
        a, b = sim.where(), rtl.where()
        if a != b:
            sys.exit(f"FAIL: after {n} steps, the last method begun {last}, JopSim is at {a} and the RTL at {b}")
        depth = max(depth, a["sp"])
        if a["at"] in starts:
            methods.add(last := starts[a["at"]])
        sim.go(STEP)
        rtl.go(STEP)
    # That it has been somewhere.
    if len(methods) < 50:
        sys.exit(f"FAIL: {steps} steps came into only {len(methods)} methods")
    for c in (sim, rtl):
        c.line.close()
        c.process.wait(60)
    print(f"PASS: JopSim and the RTL {' '.join(design)}: {steps} bytecodes, {len(methods)} methods, down to word {depth}, the same")


if __name__ == "__main__":
    main()
