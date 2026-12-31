#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone in jop-model.cpp: SP, the bytecode's operand and its position
# shown as the registers are, and a `wait` counted in each of its cycles.
"""jop-model --steps shows what each microinstruction finds and leaves (status item 243).

    check-microcode-steps.py <model folder> <image.jop> [<how many>] [<which core>]

The model is traced from its first microinstruction on: the boot code, the JVM's start and
the program. Beside it a small machine of this script's own does what the word in the ROM
says, as docs/architecture/microcode.md has it, to A, B, SP, VP, AR and the stack; what
comes from the memory, the caches and the compute units it takes from the trace. Before
every microinstruction the two must be the same, and every so often the whole stack. Where
the next one is must follow too: the next address, a branch after its two delay slots, or
the handler of a bytecode.
"""
import os
import re
import socket
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))
M = 0xFFFFFFFF
model, image = sys.argv[1], sys.argv[2]
many = int(sys.argv[3]) if len(sys.argv) > 3 else 300000

table = []
for m in re.finditer(r'new Instruction\("(\w+)",\s*0x(\w+)(?:\s*\+\s*(0x)?(\w+))?,\s*(\d),\s*JmpType\.(\w+),\s*StackType\.(\w+)',
                     open(os.path.join(ROOT, "java/tools/src/com/jopdesign/tools/Instruction.java")).read()):
    table.append((int(m[2], 16) + (int(m[4], 16) if m[4] else 0), int(m[5]), m[1], m[7]))
code = {}
for w in range(1024):
    for op, bits, name, kind in table:
        if w >> bits == op >> bits:
            code[w] = (name, w & (1 << bits) - 1, kind)
build = os.path.join(ROOT, "build/microcode/simulation")
rom = [int(x) for x in open(os.path.join(build, "mem_rom.dat")).read().split()]
handlers, special, where = set(), set(), {}
for l in open(os.path.join(build, "jvm.map")):
    f = l.rstrip("\n").split("\t")
    if f[0] == "l":
        handlers.add(int(f[1]))
        if f[2] in ("sys_int", "sys_exc", "sys_gcstop"):  # in place of a bytecode, which stays
            special.add(int(f[1]))
    elif f[0] == "i":
        where[int(f[1])] = f"{f[2]}:{f[3]}"

# With a stack cache, what is above SP when a bytecode ends is dead: its page may be cleared
# when the stack grows into it again (a call goes below its arguments and comes back to
# them, all within its own bytecode). A dead word is None in `ram`, and False in `live` once it is in A or B. It may be moved about, as
# `stsp` does with the old stack's top until two `pop`s have thrown it away; but nothing may
# act on one.
cached = "place =" in open(os.path.join(model, "JopLook.h")).read()

s = socket.create_server(("127.0.0.1", 0))
p = subprocess.Popen([os.path.join(model, "jop-model"), image, "--steps", str(s.getsockname()[1])], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
s.settimeout(20)
line = s.accept()[0].makefile("rw", newline="\n")
count = {}


def fail(what):
    p.kill()
    sys.exit(f"check-microcode-steps: {what}")


def ask(what, kind="ok"):
    line.write(what + "\n")
    line.flush()
    said = line.readline().split()
    if not said or said[0] != kind:
        fail(f"{what}: {' '.join(said)}")
    return said


def state(f):
    return dict(zip(("pc", "a", "b", "sp", "vp", "ar", "jpc", "opd", "cycles"), (int(x, 16) for x in f[3:])))


def stack():
    # Beyond a stack cache's pages it is in the main memory, and a deep program has it there.
    return [int(x, 16) for i in range(4) for x in ask(f"stack {i * 1024:x} 400", "w")[1:]]


first = line.readline().split()
if first[:2] != ["s", "begin"]:
    fail(f"it begins with {first}")
if len(sys.argv) > 4:
    ask(f"core {sys.argv[4]}")
now = state(ask("state", "s"))
if now["pc"] != 0:
    fail(f"the first microinstruction is at {now['pc']}")
ram = stack()
done, slots, target, moved, deepest = 0, None, None, 0, 0


live = {"a": True, "b": True}
high = len(ram)
MOVES = {"pop", "stm", "st", "st0", "st1", "st2", "st3", "stmi"}


def follow(x, y, at):
    """The state after what is at x['pc'], where it can be known."""
    name, n, kind = code[rom[x["pc"]] & 0x3FF]
    a, b, sp, vp, ar = x["a"], x["b"], x["sp"], x["vp"], x["ar"]
    both = name in ("and", "or", "xor", "add", "sub", "ushr", "shl", "shr")
    if kind == "POP" and name not in MOVES and not (live["a"] and (live["b"] or not both)):
        fail(f"{at} acts on a word that was dead: {x}")
    if kind == "POP":
        new = {"and": a & b, "or": a | b, "xor": a ^ b, "add": a + b & M, "sub": b - a & M,
               "ushr": b >> (a & 31), "shl": b << (a & 31) & M, "shr": ((b ^ 1 << 31) - (1 << 31) >> (a & 31)) & M}.get(name, b)
        if name.startswith("lddsp"):
            new = y["a"]
        put = {"st": vp + (x["opd"] & 0xFF), "stm": n, "st0": vp, "st1": vp + 1, "st2": vp + 2, "st3": vp + 3, "stmi": ar}.get(name)
        next_b = ram[sp] if sp < len(ram) else y["b"]
        if put is not None and put < len(ram):
            ram[put] = a if live["a"] else None
        live["a"], live["b"] = both or live["b"], next_b is not None
        a, b, sp = new, next_b, sp - 1
        if name == "stvp":
            vp = x["a"]
        elif name == "star":
            ar = x["a"]
        elif name == "stsp":
            sp = x["a"]
            if cached:  # B is the old stack's, whose page may be on its way out
                b, live["b"] = None, False
    elif kind == "PUSH":
        got = {"ld": vp + (x["opd"] & 0xFF), "ldm": n, "ldi": n + 32, "ld0": vp, "ld1": vp + 1, "ld2": vp + 2, "ld3": vp + 3, "ldmi": ar}.get(name)
        fresh = True
        if got is not None:
            new = ram[got] if got < len(ram) and ram[got] is not None else y["a"]
            # The collector looks at every word of a stack by its address (ldmi), dead or not.
            fresh = got >= len(ram) or ram[got] is not None or name == "ldmi"
        else:
            byte, short = x["opd"] & 0xFF, x["opd"]
            new = {"dup": a, "ldvp": vp, "ld_opd_8u": byte, "ld_opd_8s": (byte ^ 0x80) - 0x80 & M, "ld_opd_16u": short,
                   "ld_opd_16s": (short ^ 0x8000) - 0x8000 & M}.get(name, y["a"])
        if sp + 1 < len(ram):
            ram[sp + 1] = b if live["b"] else None
        live["a"], live["b"] = fresh if name != "dup" else live["a"], live["a"]
        a, b, sp = new, a, sp + 1
    global high
    high = max(high, sp)
    if cached and rom[x["pc"]] >> 11:
        for i in range(max(sp + 1, 64), min(high + 1, len(ram))):
            ram[i] = None
        high = sp
    return dict(a=a, b=b, sp=sp, vp=vp, ar=ar)


block = 5000
while done < many:
    ask(f"trace {block:x}")
    states = []
    while (f := line.readline().split())[:1] == ["t"]:
        states.append(state(f))
    over = f == ["end"]  # the program's
    if not over:
        if f[:2] != ["s", "step"]:
            fail(f"after {done}: {' '.join(f)}")
        states.append(state(f))
    if len(states) != block + 1 and not over:
        fail(f"{block} microinstructions, and {len(states) - 1} lines")
    for x, y in zip(states, states[1:]):
        word = rom[x["pc"]]
        name = code[word & 0x3FF][0]
        at = f"{done}: {name} at {x['pc']}, {where[x['pc']]}"
        want = follow(x, y, at)
        for k, v in want.items():
            if v is not None and y[k] != v:
                fail(f"{at}: {k} is {y[k]:x} after it, and should be {v:x}\n  before {x}\n  after  {y}")
        # The bytecode's position: one on for each byte taken, unless something has set it.
        moved = moved - 1 if name not in ("jbr", "stjpc") else 3
        if moved <= 0 and y["pc"] not in special and y["jpc"] != x["jpc"] + (word >> 10 != 0):
            fail(f"{at}: the bytecodes' position is {y['jpc']} after it, and was {x['jpc']}")
        # Where it goes on.
        if word >> 11:
            if y["pc"] not in handlers:
                fail(f"{at} ends a bytecode, and {y['pc']} is no handler")
        elif slots == 0 and target is not None:
            if y["pc"] != target:
                fail(f"{at}: the branch before it goes to {target}, and not {y['pc']}")
        elif y["pc"] != x["pc"] + 1:
            fail(f"{at}: the next is {y['pc']}")
        if slots is not None:
            slots = slots - 1 if slots else None
        if name in ("bz", "bnz", "jmp"):
            bits = 9 if name == "jmp" else 6
            off = word & (1 << bits) - 1
            off -= (off >> bits - 1) << bits
            taken = name == "jmp" or (x["a"] == 0) == (name == "bz")
            slots, target = 1, x["pc"] + 1 + off if taken else None
        deepest = max(deepest, x["sp"])
        count[name] = count.get(name, 0) + 1
        done += 1
    if over:
        break
    seen, top = stack(), states[-1]["sp"]
    for i in range(min(top + 1, len(ram))):
        if ram[i] is not None and seen[i] != ram[i]:
            fail(f"after {done}: word {i} of the stack is {seen[i]:x}, and should be {ram[i]:x}")
p.kill()
print(f"check-microcode-steps: {done} microinstructions, {len(count)} kinds, the stack up to word {deepest}, each as it should be")
