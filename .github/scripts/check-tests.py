#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2026-12-31, each alone: who threw not noted, one thrown again by a finally taken for
# another, what is after each left out when the test fails, nothing run after a test that
# hangs, and what is inherited not looked at.
"""JUnit 5's tests on JOP, held to what JUnit itself says of them (status item 244).

    check-tests.py <platform folder> [--model | --board]
    check-tests.py --junit <Eclipse's plugins folder>

fixtures/junit has classes of tests that pass, fail, throw, skip, nest and inherit in the ways
`jop test` knows, and expected.tsv what the real JUnit says of each: what became of it, the
message, and the line. The second form has it say so again, by fixtures/junit/oracle, and
compares: so expected.tsv is JUnit's word and not JOP's. The first runs the classes on JOP.
Then two tests that never come back, one by a loop and one by System.exit: what is around them
is to be told all the same.
"""
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures/junit")
work = tempfile.mkdtemp(prefix="jop-tests")
CLASSES = ["MessagesTest", "shop.CartTest"] + ["AroundTest$" + c for c in ("InheritsTest", "BeforeFailsTest", "AfterFailsTest", "NoneOfThemTest", "DisabledTest")]


def fail(what):
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def results(said):
    """What is the desktop's own wording is left out: JOP has its own for these two."""
    own = re.compile(r"^(java\.lang\.(?:NullPointerException|ArrayIndexOutOfBoundsException)): .*")
    found = []
    for line in said.split("\n"):
        f = line.split("\t")
        if f[0] == "result":
            f[5] = own.sub(r"\1", f[5])
            found.append("\t".join(f))
    return sorted(found)


def same(got, want, who):
    for line in want:
        if line not in got:
            other = [g for g in got if g.split("\t")[2:5] == line.split("\t")[2:5]]
            fail(f"JUnit says\n  {line}\nand {who}\n  {other[0] if other else 'nothing of it'}")
    for line in got:
        if line not in want:
            fail(f"{who} has what JUnit does not:\n  {line}")


def jop(*args, ok):
    r = subprocess.run([os.path.join(platform, "jop"), "test", *args], cwd=work, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=900)
    if (r.returncode == 0) != ok:
        fail(f"jop test {' '.join(args)} ends with {r.returncode}:\n{r.stdout}{r.stderr}")
    return r.stdout, r.stderr


with open(os.path.join(HERE, "expected.tsv")) as f:
    expected = f.read().rstrip("\n").split("\n")
if len(expected) < 50:
    fail("expected.tsv has next to nothing")

if sys.argv[1] == "--junit":
    jars = []
    for name in ("junit-jupiter-api_5", "junit-jupiter-engine_5", "junit-platform-commons_1", "junit-platform-engine_1", "junit-platform-launcher_1", "org.opentest4j_1", "org.apiguardian.api_1"):
        found = sorted(glob.glob(os.path.join(sys.argv[2], name + "*.jar")))
        if not found:
            fail(f"{sys.argv[2]} has no {name}*.jar")
        jars.append(found[-1])
    path = os.pathsep.join(jars)
    files = [os.path.join(d, f) for part in ("src", "test", "oracle") for d, _, fs in os.walk(os.path.join(HERE, part)) for f in fs if f.endswith(".java")]
    subprocess.run(["javac", "-g", "-nowarn", "-d", work, "-cp", path, *files], check=True)
    r = subprocess.run(["java", "-cp", work + os.pathsep + path, "Oracle", *CLASSES], capture_output=True, text=True)
    same(results(r.stdout), expected, "the real JUnit now")
    print(f"  expected.tsv is what JUnit says of {len(expected)}: {os.path.basename(jars[0])}")
else:
    platform = os.path.abspath(sys.argv[1])
    where = sys.argv[2:3]
    said, program = jop("--src", os.path.join(HERE, "src"), "--tests", os.path.join(HERE, "test"), "--fields", *where, ok=False)
    same(results(said), expected, "JOP")
    # What is after each test is done after one that fails as well.
    if "carts 14, once 1" not in program or "afters 2" not in program or "never said" in program:
        fail(f"the tests themselves print\n{program}")
    print(f"  {len(expected)} results as JUnit has them, with their messages and lines")
    said, _ = jop("--tests", os.path.join(HERE, "hangs"), "--fields", "--timeout", "60" if "--model" in where else "5", *where, ok=False)
    got = {f[3]: (f[1], f[5]) for f in (line.split("\t") for line in results(said))}
    if [got.get(t, ("",))[0] for t in ("before", "hangs", "between", "ends", "after")] != ["passed", "error", "failed", "error", "passed"]:
        fail(f"around two that never come back:\n{said}")
    if "did not come back" not in got["hangs"][1] or "ended JOP" not in got["ends"][1]:
        fail(f"of those that never come back it says\n{said}")
    print("  and those around two that never come back")
    said, _ = jop("shop.CartTest", "--src", os.path.join(HERE, "src"), "--tests", os.path.join(HERE, "test"), "--xml", os.path.join(work, "r.xml"), "--project", "shop", *where, ok=False)
    if "with 5 and 1 ==> expected: <7> but was: <6>\n             at shop.CartTest.wrongTotal(CartTest.java:" not in said or "MessagesTest" in said:
        fail(f"of one class it says\n{said}")
    import xml.etree.ElementTree as ET
    run = ET.parse(os.path.join(work, "r.xml")).getroot()
    counts = {k: int(run.get(k)) for k in ("tests", "failures", "errors", "ignored")}
    cases = run.findall(".//testcase")
    if run.get("project") != "shop" or len(cases) != counts["tests"] or len(run.findall(".//failure")) != counts["failures"] or len(run.findall(".//error")) != counts["errors"] or counts["failures"] != 2:
        fail(f"the report has {counts}, and {len(cases)} tests")
    print("  one class of them, and the report")
shutil.rmtree(work)
print("PASS")
