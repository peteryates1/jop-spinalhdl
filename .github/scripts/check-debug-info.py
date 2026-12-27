#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
"""What the linker says of an image for a debugger (status item 224, step 5.5).

    check-debug-info.py <image.jop> <its classes> <class>...

<image>.jop.debug has each class's fields, methods, lines and variables with their
addresses. It is held here to the class files as `javap` prints them, and to the image:

  fields      the names, types and flags javac gave them; no two at one place
  methods     at each one's code address the image has the instructions of that method
  lines       the source lines javac gave the method, all of them and no other, and each
              begins at an instruction of the image's
  variables   the names, types and slots javac gave them

The classes must be compiled with -g and the image linked without inlining, which gives a
method lines that are not its own.
"""
import re
import subprocess
import sys
import zlib

WIDTH = {}          # operand bytes of each opcode, the JVM's
for names, n in (((0x10, 0x12, 0xbc, *range(0x15, 0x1a), *range(0x36, 0x3b), 0xa9), 1),
                 ((0x11, 0x13, 0x14, 0x84, *range(0x99, 0xa9), *range(0xb2, 0xb9), 0xbb, 0xbd, 0xc0, 0xc1, 0xc6, 0xc7), 2),
                 ((0xc5,), 3), ((0xb9, 0xba, 0xc8, 0xc9), 4),
                 # JOP's own, for getstatic, putfield and the like
                 (range(0xe0, 0xf0), 2)):
    for op in names:
        WIDTH[op] = n


def fail(what):
    sys.exit(f"FAIL: {what}")


def read_info(path, image):
    classes, now, method = {}, None, None
    lines = open(path, encoding="utf-8").read().splitlines()
    head = lines[0].split("\t")
    crc = zlib.crc32(open(image, "rb").read())
    if head[:2] != ["jop-debug", "1"]:
        fail(f"{path} begins with {head}")
    if int(head[2], 16) != crc:
        fail(f"{path} is of another image: it says {head[2]}, and {image} is {crc:08x}")
    for l in lines[1:]:
        k, *v = l.split("\t")
        if k == "class":
            now = classes[v[0]] = dict(struct=int(v[1]), up=v[2], flags=int(v[3]), source=v[4], interfaces=v[5], fields=[], methods=[])
        elif k == "field":
            now["fields"].append(dict(name=v[0], type=v[1], flags=int(v[2]), at=int(v[3])))
        elif k == "method":
            method = dict(name=v[0], type=v[1], flags=int(v[2]), code=int(v[3]), bytes=int(v[4]), args=int(v[5]), locals=int(v[6]), lines=[], vars=[])
            now["methods"].append(method)
        elif k == "line":
            method["lines"].append((int(v[0]), int(v[1])))
        elif k == "layout":
            pass            # what only a debugging session can hold it to
        elif k == "var":
            method["vars"].append((int(v[0]), int(v[1]), int(v[2]), v[3], v[4]))
        else:
            fail(f"{path}: what is '{l}'?")
    return classes


def words(path):
    out = []
    for line in open(path, encoding="latin1"):
        out += [int(t) & 0xffffffff for t in line.split("//")[0].replace(",", " ").split()]
    return out


def read_javap(folder, name):
    text = subprocess.run(["javap", "-p", "-l", "-s", "-v", "-cp", folder, name], capture_output=True, text=True, check=True).stdout
    body = text[text.index("\n{\n"):text.rindex("\n}")]
    fields, methods, now, part = [], [], None, None
    for l in body.splitlines():
        if re.match(r"  \S.*;$", l):
            decl, part = l.strip()[:-1], None
            now = dict(decl=decl, lines=[], vars=[])
            (methods if "(" in decl or decl == "static {}" else fields).append(now)
        elif m := re.match(r"    descriptor: (\S+)", l):
            now["type"] = m.group(1)
        elif m := re.match(r"    flags: \((0x[0-9a-f]+)\)", l):
            now["flags"] = int(m.group(1), 16)
        elif re.match(r"      (LineNumberTable|LocalVariableTable|\w+):", l):
            part = l.strip()[:-1]
        elif part == "LineNumberTable" and (m := re.match(r"        line (\d+): (\d+)", l)):
            now["lines"].append(int(m.group(1)))
        elif part == "LocalVariableTable" and (m := re.match(r"\s+(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s+(\S+)$", l)):
            now["vars"].append((int(m.group(3)), m.group(5), m.group(4)))
    simple = name.split(".")[-1]
    for x in fields + methods:
        d = x["decl"]
        x["name"] = "<clinit>" if d == "static {}" else re.sub(r"\(.*| = .*", "", d).split()[-1]
        if x["name"] == name:
            x["name"] = "<init>"
    return fields, methods


def instructions(memory, m):
    code = b"".join(w.to_bytes(4, "big") for w in memory[m["code"]:m["code"] + (m["bytes"] + 3) // 4])[:m["bytes"]]
    at, starts = 0, []
    while at < len(code):
        starts.append(at)
        op = code[at]
        if op in (0xaa, 0xab):
            return code, None           # a switch: its length is in it
        at += 1 + WIDTH.get(op, 0)
    return code, starts if at == len(code) else None


def main():
    image, folder, names = sys.argv[1], sys.argv[2], sys.argv[3:]
    info, memory = read_info(image + ".debug", image), words(image)
    checked = dict(fields=0, methods=0, lines=0, variables=0)
    for name in names:
        c = info.get(name) or fail(f"no class {name}")
        fields, methods = read_javap(folder, name)
        have = {(f["name"], f["type"]): f for f in c["fields"]}
        want = {(f["name"], f["type"]): f for f in fields}
        if have.keys() != want.keys():
            fail(f"{name} has the fields {sorted(want)}, and is said to have {sorted(have)}")
        for k, f in want.items():
            if have[k]["flags"] != f["flags"]:
                fail(f"{name}.{k[0]}: flags {have[k]['flags']:#x}, and they are {f['flags']:#x}")
        for static in (0, 8):
            used = {}
            for k, f in have.items():
                if f["flags"] & 8 == static:
                    for w in range(2 if k[1] in "JD" else 1):
                        if used.setdefault(f["at"] + w, k) != k:
                            fail(f"{name}: {k[0]} and {used[f['at'] + w][0]} are both at {f['at'] + w}")
        checked["fields"] += len(have)
        want = {(m["name"], m["type"]): m for m in methods}
        for m in c["methods"]:
            k = (m["name"], m["type"])
            w = want.get(k) or fail(f"{name} has no method {k}")
            # A lambda's body is made public by the linker, for the class that calls it.
            access = 0 if m["flags"] & 0x1000 else 7
            if (m["flags"] ^ w["flags"]) & (~7 | access):
                fail(f"{name}.{k[0]}: flags {m['flags']:#x}, and they are {w['flags']:#x}")
            checked["methods"] += 1
            if m["flags"] & 0x400:
                if m["bytes"] or m["lines"]:
                    fail(f"{name}.{k[0]} is abstract and has code")
                continue
            at = [n for _, n in m["lines"]]
            if sorted(set(at)) != sorted(set(w["lines"])) or len(at) != len(w["lines"]):
                fail(f"{name}.{k[0]}{k[1]}: lines {at}, and javac gave it {w['lines']}")
            code, starts = instructions(memory, m)
            if code[-1:] and code[-1] not in (*range(0xac, 0xb2), 0xbf, 0xa7):
                fail(f"{name}.{k[0]}{k[1]}: what is at word {m['code']} ends with {code[-1]:#x}, which ends no method")
            for pc, n in m["lines"]:
                if starts is not None and pc not in starts:
                    fail(f"{name}.{k[0]}{k[1]}: line {n} begins at {pc}, inside an instruction")
            checked["lines"] += len(at)
            have_vars = sorted((slot, t, v) for _, _, slot, t, v in m["vars"])
            if have_vars != sorted(w["vars"]):
                fail(f"{name}.{k[0]}{k[1]}: variables {have_vars}, and javac gave it {sorted(w['vars'])}")
            for start, length, slot, _, v in m["vars"]:
                if start + length > m["bytes"] or slot >= m["args"] + m["locals"]:
                    fail(f"{name}.{k[0]}: {v} is said to be in slot {slot} from {start} for {length}")
            checked["variables"] += len(have_vars)
    if not checked["lines"] or not checked["variables"]:
        fail(f"nothing to hold it to: {checked}")
    print("PASS: " + ", ".join(f"{n} {k}" for k, n in checked.items()) + f", of {len(names)} classes; {len(info)} are in the image")


if __name__ == "__main__":
    main()
