#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
#
# PROVED RED 2026-12-28 on the pages as they stood: 186 faults. And by 17 breaks of the
#   corrected ones, one at a time, each named: a default changed on the page and in the
#   code, a parameter left out and one invented, a bytecode's default, a switch, a
#   register, a device type, a preset left out, listed twice and with another clock, a
#   preset that is not there, a bare number with and without quotes, a make target, the
#   size of DoAll on the page, and a test added to DoAll.
#   The index (check 5) the same day, by 10 breaks: a page left out, one listed twice, a
#   history page listed as current and one not listed, a current page listed as history,
#   the mark taken off a page and put on one, a REGRESSED page listed as current, a preset
#   that is not there in docs/analysis, and a new page.
#   What ran on a preset's board, 2027-01-01, by 4 breaks: a date left out, a program that is
#   not there, a word of its own, and the column left out.
# If you change this guard, re-prove it: a guard that cannot fail is worse than none.
#
# REGRESSION TEST: what the documents say of presets, parameters, switches, make
# targets and the size of DoAll is what the tree has (status item 234).
#
# WHY. docs/architecture/system-configuration.md is the reference for a design's
# parameters. On 2026-12-28 it gave the wrong default for the microcode's address
# width, the stack RAM and the object cache, described a switch renamed long before,
# left out half of the presets, and used the form of a preset's arguments that the
# build refuses. Every other check was green: links resolved and fences balanced.
#
# WHAT IT CHECKS
#  1. Each parameter table of system-configuration.md against its case class: every
#     parameter is there, none is invented, and each default is the class's.
#  2. Its table of bytecodes, of switches, of Sys's registers and of device types.
#  3. Its table of presets: each file under presets/ once, with its clock and cores, and with
#     what last ran on its board: `jop presets --about` and Eclipse read it from there.
#  4. In every page a reader follows: a preset that is named to a command exists and
#     takes switches, not positions; a make target exists; DoAll's size is right.
#
# A page that records how something was done says so in its first lines, `> **History`
# or `> **REGRESSED`, and check 4 leaves it alone. So it does the logs (LOGS below).
#  5. docs/README.md lists every page of docs/ once, and under History exactly those that
#     carry that mark.
#
# Usage: .github/scripts/check-docs-facts.py
import glob
import os
import re
import subprocess
import sys

try:
    import tomllib
except ImportError:
    sys.exit("check-docs-facts.py needs Python 3.11 or later (tomllib)")

os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
PAGE = "docs/architecture/system-configuration.md"
SCALA = "spinalhdl/src/main/scala/jop/"
LOGS = ("docs/status/", "docs/current-status.md", "docs/bugs-and-issues.md")
faults = []


def fault(where, what):
    faults.append(f"  FAIL {where}: {what}")


def read(path):
    with open(path, encoding="utf-8") as f:
        return f.read()


page = read(PAGE)


def section(title):
    """The text under the heading `title`, up to the next one of its level or above."""
    m = re.search(rf"^(#+) {re.escape(title)}\s*$", page, re.M)
    if not m:
        fault(PAGE, f"no section '{title}'")
        return ""
    end = re.search(rf"^#{{1,{len(m[1])}}} ", page[m.end():], re.M)
    return page[m.end():m.end() + end.start()] if end else page[m.end():]


def rows(text):
    """The cells of every table row, without headings, rules, bold and code marks."""
    out = []
    lines = text.split("\n")
    for i, line in enumerate(lines):
        if not line.startswith("|") or re.match(r"^\|[\s:|-]+\|$", line):
            continue
        if i + 1 < len(lines) and re.match(r"^\|[\s:|-]+\|$", lines[i + 1]):
            continue
        out.append([c.strip().replace("**", "").replace("`", "") for c in line.strip().strip("|").split("|")])
    return out


def same(value):
    """One spelling for the ways a default is written, in Scala and on the page."""
    v = value.strip().strip('"')
    m = re.fullmatch(r"HertzNumber\((\d+)\)", v)
    if m:
        return int(m[1])
    m = re.fullmatch(r"(\d+) (KB|MB|MHz)", v)
    if m:
        return int(m[1]) * {"KB": 1024, "MB": 1024 ** 2, "MHz": 10 ** 6}[m[2]]
    if re.fullmatch(r"[\d\s*]+", v):
        product = 1
        for f in v.split("*"):
            product *= int(f)
        return product
    if re.fullmatch(r"0x[0-9A-Fa-f]+", v):
        return int(v, 16)
    v = re.sub(r"^\w+\.(empty)$", r"\1", v)
    v = re.sub(r"^JumpTableInitData\.", "", v)
    return re.sub(r"^\w+\(\)$", "its defaults", v)


def parameters(path, name):
    """{parameter: default, or None} of the case class `name`."""
    text = read(path)
    start = text.index(f"case class {name}(")
    out, comment = {}, False
    for line in text[start:].split("\n")[1:]:
        if line.startswith(")"):
            return out
        s = line.strip()
        if comment or s.startswith("/*"):
            comment = "*/" not in s
            continue
        m = re.match(r"^(\w+)\s*:\s*(.+?)\s*,?\s*(//.*)?$", s)
        if m:
            kind, eq, default = m[2].partition("=")
            out[m[1]] = default.strip().rstrip(",") if eq else None
    raise SystemExit(f"{path}: the parameters of {name} have no end")


# 1. The parameter tables.
CLASSES = {
    "JopCoreConfig": "config/JopCoreConfig.scala",
    "JopMemoryConfig": "memory/JopMemoryConfig.scala",
    "StackCacheConfig": "pipeline/StackStage.scala",
    "DebugConfig": "debug/DebugConfig.scala",
    "CacheConfig": "ddr3/CacheConfig.scala",
    "JopCluster": "system/JopCluster.scala",
}
compared = 0
for name, path in CLASSES.items():
    want = parameters(SCALA + path, name)
    if len(want) < 3:
        fault(path, f"only {len(want)} parameters of {name} were read: this check no longer understands it")
    have = {}
    for r in rows(section(name)):
        if len(r) == 4 and re.fullmatch(r"\w+", r[0]):
            have[r[0]] = r[2]
    for p in sorted(want.keys() - have.keys()):
        fault(PAGE, f"{name}'s parameter {p} is not in its table")
    for p in sorted(have.keys() - want.keys()):
        fault(PAGE, f"{name} has no parameter {p}")
    for p in sorted(want.keys() & have.keys()):
        compared += 1
        w = "(required)" if want[p] is None else same(want[p])
        if same(have[p]) != w:
            fault(PAGE, f"{name}.{p} is {want[p] or 'required'} by default, not {have[p]}")

# 2a. The bytecodes: name, default, and what it may be.
ALLOWED = {"Asm": "microcode, hardware", "JavaOk": "java, microcode, hardware",
           "NoMicrocode": "java, hardware", "JavaOnly": "java"}
want = {}
for m in re.finditer(r'BytecodeEntry\("(\w+)",\s*0x\w+,\s*"(\w+)",\s*(\w+),\s*(\w+)\)', read(SCALA + "config/JopCoreConfig.scala")):
    want[m[1]] = [m[2], m[3].lower(), ALLOWED[m[4]]]
have = {r[0]: r[1:4] for r in rows(section("Bytecodes")) if len(r) >= 4}
if len(want) < 30:
    fault("JopCoreConfig.scala", f"only {len(want)} bytecodes were read: this check no longer understands it")
for b in sorted(want.keys() | have.keys()):
    if have.get(b) != want.get(b):
        fault(PAGE, f"bytecode {b}: the page has {have.get(b)}, the code {want.get(b)}")

# 2b. The switches.
text = read(SCALA + "config/PresetSwitches.scala")
switches = {"cmpsync"}
for name in ("valued", "buildSwitches"):
    switches |= set(re.findall(r'"(\w+)"', re.search(rf"val {name}: Seq\[String\] = Seq\((.*?)\)", text, re.S)[1]))
have = {re.match(r"\w+", r[0])[0] for r in rows(section("Switches")) if re.match(r"\w+", r[0])}
for s in sorted(switches ^ have):
    fault(PAGE, f"switch {s}: " + ("not in the table" if s in switches else "the build has none of that name"))

# 2c. Sys's registers.
text = read(SCALA + "memory/JopMemoryConfig.scala")
regs = []
for obj in ("SysRd", "SysWr"):
    body = re.search(rf"object {obj} \{{(.*?)val all", text, re.S)[1]
    regs.append({int(n): "IO_" + r for r, n in re.findall(r"val (\w+)\s*=\s*(\d+)", body)})
have = {int(r[0]): (r[1], r[3]) for r in rows(section("Sys I/O Register Map")) if r[0].isdigit() and len(r) == 5}
for n in range(16):
    want_names = tuple(d.get(n, "—") for d in regs)
    if have.get(n) != want_names:
        fault(PAGE, f"Sys register {n}: the page has {have.get(n)}, the code {want_names}")

# 2d. The device types.
want = set(re.findall(r'val key = "(\w+)"', read(SCALA + "config/DeviceInstance.scala")))
have = {r[0] for r in rows(section("Available Device Types"))}
for d in sorted(want ^ have):
    fault(PAGE, f"device type {d}: " + ("not in the table" if d in want else "there is none"))

# 3. The presets.
presets = {}
for path in sorted(glob.glob("presets/*/*.toml")):
    with open(path, "rb") as f:
        d = tomllib.load(f)

    def mhz(s):
        n, unit = s["clkFreq"].split()
        return f"{float(n) / {'Hz': 1e6, 'kHz': 1e3, 'MHz': 1}[unit]:g}"
    presets[os.path.basename(path)[:-5]] = [
        " + ".join(s["memory"] for s in d["systems"]),
        " + ".join(mhz(s) for s in d["systems"]),
        " + ".join(str(s.get("cpuCnt", 1)) for s in d["systems"])]
listed = [r for r in rows(section("The presets")) if len(r) == 6]
have = {r[0]: r[1:4] for r in listed}
if len(have) != len(listed):
    fault(PAGE, "a preset is listed twice")
for p in sorted(presets.keys() | have.keys()):
    if have.get(p) != presets.get(p):
        fault(PAGE, f"preset {p}: the page has {have.get(p)}, presets/ {presets.get(p)}")
for r in listed:
    ran = re.fullmatch(r"(\w+), (\d{4}-\d\d-\d\d)|no|simulation|does not fit", r[4])
    if not ran:
        fault(PAGE, f"preset {r[0]}: on its board ran '{r[4]}': it takes <program>, <date>; or no, simulation, does not fit")
    elif ran[1] and not glob.glob(f"java/apps/**/{ran[1]}.java", recursive=True):
        fault(PAGE, f"preset {r[0]}: there is no program {ran[1]}")

# 4. The pages a reader follows.
tracked = subprocess.run(["git", "ls-files", "--cached", "--others", "--exclude-standard"],
                         capture_output=True, text=True, check=True).stdout.split("\n")
targets = set()
for f in tracked:
    if (f.endswith("Makefile") or f.endswith(".mk")) and os.path.exists(f):
        for line in read(f).replace("\\\n", " ").split("\n"):
            m = re.match(r"^(\.PHONY:\s*.*|[\w .$(){}/%-]+?\s*::?(?!=))", line)
            if m:
                targets |= set(m[1].replace(".PHONY:", "").replace(":", " ").split())
doall = len(re.findall(r"^\s*new \w+\(\),?", read("java/apps/JvmTests/src/jvm/DoAll.java"), re.M))
NAMED = re.compile(r'(?:JOP_PRESET=|\bCFG=|DDR3_CFG=|SDRAM_CFG=|DUAL_CFG=|JopTopVerilog |hw_verify\.py )'
                   r'("[^"]*"|[^\s"`)]+(?: \w+=[^\s"`)]+)*)( \d+\b)?')
# Designs that are no preset of this tree: three test tops, and the one jop-sha256 brings.
OTHERS = ("configFlashExerciser", "flashProgrammer", "uartTest", "ep4cgx150Sha256")


def is_history(text):
    return re.search(r"^> \*\*(History|REGRESSED)", "\n".join(text.split("\n")[:30]), re.M) is not None


pages = 0
for f in tracked:
    if not f.endswith(".md") or not os.path.exists(f) or f.startswith(LOGS):
        continue
    text = read(f)
    if is_history(text):
        continue
    pages += 1
    for n, line in enumerate(text.split("\n"), 1):
        for m in NAMED.finditer(line):
            words = m[1].strip('"').split() + ([m[2].strip()] if m[2] else [])
            if not words or not re.fullmatch(r"[a-z]\w+", words[0]):
                continue            # <preset>, $(CFG)
            if words[0] not in presets and words[0] not in OTHERS:
                fault(f"{f}:{n}", f"there is no preset {words[0]}")
            for w in words[1:]:
                if re.fullmatch(r"\d+", w):
                    fault(f"{f}:{n}", f"{' '.join(words)}: the build refuses a bare {w}; it is a switch (cores=, mhz=)")
        for m in re.finditer(r"(?:`|^|&& |\$ |; )make((?: +[^`&|;#)]+)?)", line):
            w = iter(re.sub(r'"[^"]*"', "X=1", m[1]).split())
            for x in w:
                if x in ("-C", "-f"):
                    next(w, None)
                elif re.fullmatch(r"[a-z][\w.-]*", x) and x not in targets:
                    fault(f"{f}:{n}", f"no Makefile has the target {x}")
        for m in re.finditer(r"DoAll: (\d+) tests|(\d+) ok of (\d+) tests|PASS: (\d+) tests passed|suite is (\d+) tests", line):
            for x in filter(None, m.groups()):
                if int(x) != doall:
                    fault(f"{f}:{n}", f"DoAll has {doall} tests, not {x}")

# 5. The index: each page once, and under History exactly if it says so itself.
INDEX = "docs/README.md"
listed = {}
part = ""
for n, line in enumerate(read(INDEX).split("\n"), 1):
    if line.startswith("## "):
        part = line[3:].strip()
    # The first column of a table links the pages it lists; in History, the second.
    cells = line.split("|")
    if len(cells) < 4:
        continue
    for link in re.findall(r"\]\(([^)#]+\.md)\)", cells[2 if part == "History" else 1]):
        page = os.path.normpath(os.path.join("docs", link))
        if page in listed:
            fault(f"{INDEX}:{n}", f"{page} is listed twice")
        listed[page] = (n, part)
docs = {f for f in tracked if f.startswith("docs/") and f.endswith(".md") and os.path.exists(f)
        and not f.startswith("docs/status/") and f != INDEX}
for f in sorted(docs - set(listed)):
    fault(INDEX, f"{f} is not listed")
for f in sorted(set(listed) & docs):
    n, part = listed[f]
    if is_history(read(f)) != (part == "History"):
        fault(f"{INDEX}:{n}", f"{f} is listed under {part}, and " +
              ("says at its top that it is history" if part != "History" else
               "does not say so in its first 30 lines (> **History)"))
if len(docs) < 40:
    fault(INDEX, f"found only {len(docs)} pages in docs/: this check has gone blind")

if faults:
    print("\n".join(faults))
    print(f"check-docs-facts: {len(faults)} statement(s) the tree does not bear out")
    sys.exit(1)
print(f"  OK  {compared} parameters, {len(presets)} presets, {len(switches)} switches and 16 registers in "
      f"{os.path.basename(PAGE)}; commands and DoAll's {doall} tests in {pages} pages; "
      f"{len(docs)} pages in the index")
