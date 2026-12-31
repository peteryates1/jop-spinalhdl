#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""The fingerprint of an FPGA design: eight hexadecimal digits, of all that it is made from
(status item 247).

    fingerprint.py <file> <text>... -- <source file>...

Written into <file>, which is left alone if it is there already with the same digits: so make
builds a design again when it is another one, and not whenever something in the repository is
newer. <text> is what else counts: the FPGA, the recipe. Comments do not count, which have dates
and commits in them; nor does a file's folder.

It is in the bitstream, as the chip's user code, which JTAG reads back: by it jop knows whether a
board holds this design (com.jopdesign.platform.Programmer).
"""
import hashlib
import os
import re
import sys

COMMENT = {".v": rb"//", ".sv": rb"//", ".vhd": rb"--", ".xdc": rb"#", ".sdc": rb"#", ".tcl": rb"#", ".lpf": rb"#", ".prj": None, ".bin": None, ".mif": None, ".dat": None, ".hex": None}

i = sys.argv.index("--")
to, texts, files = sys.argv[1], sys.argv[2:i], sys.argv[i + 1:]
if not files:
    sys.exit("fingerprint: of nothing")
h = hashlib.sha256()
for t in texts:
    h.update(t.encode() + b"\0")
for f in sorted(files, key=os.path.basename):
    mark = COMMENT.get(os.path.splitext(f)[1], b"#")
    data = open(f, "rb").read()
    if mark is not None:
        lines = (l.rstrip() for l in data.split(b"\n"))
        # A whole line of comment; one behind something is not looked for, and counts.
        data = b"\n".join(l for l in lines if l and not re.match(rb"\s*" + mark, l))
    h.update(os.path.basename(f).encode() + b"\0" + hashlib.sha256(data).digest())
digits = h.hexdigest()[:8]
# What a chip without a user code, or without a design, answers.
if digits in ("00000000", "ffffffff"):
    digits = h.hexdigest()[8:16]
old = open(to).read().strip() if os.path.exists(to) else None
if digits != old:
    os.makedirs(os.path.dirname(os.path.abspath(to)), exist_ok=True)
    with open(to, "w") as o:
        o.write(digits + "\n")
print(f"=== the design is {digits}" + ("" if digits == old else ", new" if old is None else f", and was {old}"))
