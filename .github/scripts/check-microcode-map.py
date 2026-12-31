#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone in Jopa.java's map(): lines counted one too far, an included
# file's lines given to jvm.asm, one address twice, and labels an address too late.
"""jvm.map says of every microcode address where it is written (status item 243).

The word at each address of the ROM is decoded with the assembler's own table,
java/tools' Instruction.java, and the line of the source that jvm.map gives must have that
instruction on it; every handler and label must be at the address of its own line. For the
three variants, assembled here into a folder of its own.
"""
import os
import re
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))
SRC = os.path.join(ROOT, "asm/src")
faults = []


def fault(what):
    faults.append(what)


table = []  # (opcode, operand bits, name)
for m in re.finditer(r'new Instruction\("(\w+)",\s*0x(\w+)(?:\s*\+\s*(0x)?(\w+))?,\s*(\d),',
                     open(os.path.join(ROOT, "java/tools/src/com/jopdesign/tools/Instruction.java")).read()):
    table.append((int(m[2], 16) + (int(m[4], 16) if m[4] else 0), int(m[5]), m[1]))
if len(table) < 60:
    sys.exit(f"check-microcode-map: Instruction.java is written otherwise now: {len(table)} instructions read")


def name(word):
    code = word & 0x3FF  # nxt and opd are above
    for op, bits, n in table:
        if code >> bits == op >> bits:
            return n


sources = {}


def line(file, n):
    if file not in sources:
        sources[file] = open(os.path.join(SRC, file), encoding="latin1").read().split("\n")
    return re.sub(r"//.*", "", sources[file][n - 1]).lower()


with tempfile.TemporaryDirectory() as out:
    r = subprocess.run(["make", "-s", "-C", os.path.join(ROOT, "asm"), "all", f"OUT={out}"], capture_output=True, text=True)
    if r.returncode:
        sys.exit(f"check-microcode-map: the microcode is not assembled:\n{r.stdout}{r.stderr}")
    for variant in "simulation", "serial", "flash":
        path = os.path.join(out, variant, "jvm.map")
        if not os.path.exists(path):
            fault(f"{variant}: no jvm.map")
            continue
        rom = [int(x) for x in open(os.path.join(out, variant, "mem_rom.dat")).read().split()]
        last = max(i for i, w in enumerate(rom) if w)
        at, labels, files = {}, [], set()
        for l in open(path):
            f = l.rstrip("\n").split("\t")
            if f[0] == "i":
                a, file, n = int(f[1]), f[2], int(f[3])
                if a in at:
                    fault(f"{variant}: address {a} twice")
                at[a] = (file, n)
                files.add(file)
                if not re.search(rf"(^|[\s:]){name(rom[a])}(\s|$)", line(file, n)):
                    fault(f"{variant}: {a} is {name(rom[a])}, and {file}:{n} is '{line(file, n).strip()}'")
            elif f[0] == "l":
                file, n = f[3], int(f[4])
                labels.append((int(f[1]), f[2], file, n))
                if not re.search(rf"^\s*{re.escape(f[2])}:", line(file, n)):
                    fault(f"{variant}: {f[2]} is not at {file}:{n}")
        for a, label, file, n in labels:
            # Its instruction is on its line or below it, and the one before is above.
            here, before = at.get(a), at.get(a - 1)
            if here and here[0] == file and here[1] < n or before and before[0] == file and before[1] >= n:
                fault(f"{variant}: {label}, {file}:{n}, is not {a}")
        if sorted(at) != list(range(last + 1)):
            fault(f"{variant}: {len(at)} addresses of {last + 1}")
        if len(labels) < 200 or len(files) < 4:
            fault(f"{variant}: only {len(labels)} labels, in {sorted(files)}")
if faults:
    print("\n".join("  FAIL " + f for f in faults[:20]))
    sys.exit(1)
print("check-microcode-map: every address of three variants is at its line")
