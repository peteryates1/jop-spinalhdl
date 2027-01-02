#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
# PROVED RED 2027-01-02, each alone: no notice, or one that is never given; one that only jop fpga gives; the time at
# which a build ended in place of that at which it began; the tools run though the design is the same; the project's own
# design file not looked at; the notice taken back by a build that fails; a missing tool named only in
# the middle; a design that nobody has built not built by jop run; and built though there is no board for it.
"""`jop bitstream` builds a design when it is another one, and `jop` says when a built one is older
than the repository (status item 247).

    check-bitstream.py

A stand-in for Vivado ($VIVADO_BIN) keeps count of its runs and writes a bitstream at once. The design is
the project's own, so nothing that the repository has built is touched, and no file of the repository
is re-dated: what was built is made older in place of it.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))
JOP = os.path.join(ROOT, "jop")
NOTICE = "the repository has changed since this design was built; jop bitstream builds it again, if it is another design"
work = tempfile.mkdtemp(prefix="jop-bitstream")
runs, broken = os.path.join(work, "runs"), os.path.join(work, "broken")
OWN = os.path.join(work, "design.toml")
LONG_AGO = 946684800

vivado = os.path.join(work, "vivado")
with open(vivado, "w") as f:
    f.write(f"""#!/bin/sh
echo run >> {runs}
[ -e {broken} ] && exit 1
sleep 1.2
mkdir -p "$JOP_BUILD_DIR"
echo "a bitstream $JOP_USER_CODE" > "$JOP_BUILD_DIR/$JOP_TOP.bit"
echo "  Timing: MET (+0.1 ns)" > "$JOP_BUILD_DIR/fit_summary.txt"
""")
os.chmod(vivado, 0o755)
# No hardware simulation, which takes long to make and is not needed here.
none = os.path.join(work, "without")
os.makedirs(none)
with open(os.path.join(none, "verilator"), "w") as f:
    f.write("#!/bin/sh\nexit 1\n")
os.chmod(os.path.join(none, "verilator"), 0o755)
# No programmer and no port: not those of this computer.
env = {**os.environ, "PATH": none + ":" + os.environ["PATH"], "VIVADO_BIN": vivado, "OPENFPGALOADER": os.path.join(work, "none"), "JOP_DEV": work, "XDG_CONFIG_HOME": os.path.join(work, "config")}


def fail(what):
    print(f"FAIL: {what}\n(in {work})")
    sys.exit(1)


def jop(*args, ok=None):
    r = subprocess.run([JOP, *args], cwd=work, env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, errors="replace", timeout=1200)
    if ok is not None and (r.returncode == 0) != ok:
        fail(f"jop {' '.join(args)} ends with {r.returncode}:\n{r.stdout[-3000:]}{r.stderr[-3000:]}")
    return r.stdout + r.stderr


def count():
    return len(open(runs).read().split()) if os.path.exists(runs) else 0


def fpga():
    """What jop fpga says, as the Eclipse plugin reads it: the first two words of each line between tabs."""
    return {f[0]: f[1:] for l in jop("fpga", ok=True).split("\n") for f in [l.split("\t")] if len(f) > 1}


def older():
    return fpga().get("repository", [""])[0] == "changed"


os.makedirs(os.path.join(work, "src"))
shutil.copy(os.path.join(ROOT, "examples/hello/Hello.java"), os.path.join(work, "src"))
jop("init", "wukongSdram", ok=True)
jop("design", ok=True)
text = open(OWN).read()
said = fpga()
if said.get("built") != ["no"] or "repository" in said:
    fail(f"of a design that is not built, jop fpga says {said}")

# ---- a tool that is missing ----
def lacks(what, **without):
    r = subprocess.run([JOP, "bitstream"], cwd=work, env={**env, **without}, stdin=subprocess.DEVNULL, capture_output=True, text=True, errors="replace", timeout=1200)
    last = r.stderr.strip().split("\n")[-1]
    if r.returncode == 0 or not last.startswith("jop: ") or what not in last:
        fail(f"its last line should say '{what}':\n{r.stderr[-2000:]}")


lacks("$VIVADO_BIN is /nowhere, and there is no vivado", VIVADO_BIN="/nowhere")
print("  a tool that is missing is named in the last line")

# ---- jop run builds what nobody has, if there is a board for it ----
if "not been built for the FPGA yet, and is not loaded: openFPGALoader" not in (said := jop("run")) or "no serial port" not in said or count():
    fail(f"with no board to load, jop run is to go on without building:\n{said}")
loads, nobody = os.path.join(work, "loads"), env["OPENFPGALOADER"]
env["OPENFPGALOADER"] = os.path.join(work, "openFPGALoader")
with open(env["OPENFPGALOADER"], "w") as f:
    f.write(f"""#!/bin/sh
case "$*" in
  --scan-usb) echo "Bus device vid:pid       probe_type  manufacturer serial           product"
              echo "001 029    0x1209:0xc0ca dirtyJtag   Jean THOMAS  AAAAAAAAAAAAAAAA Pico Dirty JTAG" ;;
  *--detect)  echo "        idcode 0x3631093" ;;
  *.svf)      echo "TDO value FFFFFFFF isn't the one expected"; exit 1 ;;
  *)          for last; do :; done; echo "$last" >> {loads} ;;
esac
""")
os.chmod(env["OPENFPGALOADER"], 0o755)
if "not been built" in (said := jop("run", "--as-it-is")) or count():
    fail(f"jop run --as-it-is is to run on what the board has:\n{said}")
said = jop("run")
if "not been built for the FPGA yet, which is done now" not in said or count() != 1 or not os.path.exists(loads) or not open(loads).read().endswith("/vivado/build/JopSdramWukongTop.bit\n"):
    fail(f"jop run is to build the design, and load it; Vivado has run {count()} times:\n{said[-3000:]}")
env["OPENFPGALOADER"] = nobody
print("  jop run builds a design that nobody has built, and loads it")

# ---- built ----
name = re.search(r"^platform=jop-(design_[0-9a-f]{8})$", open(os.path.join(work, ".jop/made.properties")).read(), re.M)[1]
there = os.path.join(ROOT, "build", name)
record = os.path.join(there, "bitstream.properties")
if count() != 1 or not os.path.exists(record):
    fail(f"to build it takes {count()} runs of Vivado")
said = fpga()
if said.get("built") != ["yes"] or said.get("board", [""])[0] != "unknown" or said.get("repository") != ["unchanged"]:
    fail(f"of a design that has just been built, jop fpga says {said}")
if NOTICE in (said := jop("run")) or "no serial port" not in said:
    fail(f"jop run, of a design that has just been built:\n{said}")
# Somebody can edit while it is built: the half hour is not to hide that.
bit = re.search(r"^file=(.*)$", open(record).read(), re.M)[1]
if os.stat(record).st_mtime > os.stat(bit).st_mtime - 1:
    fail("what changes while a design is built is taken for a part of it")
print("  a design that has just been built is not older than the repository")

# ---- the repository is newer: said, and nothing is refused or built ----
# What is made in between as well, so that there is something to do; but no other design comes of it.
for f in (record, os.path.join(there, "design.mk"), os.path.join(there, "rtl/.generated")):
    os.utime(f, (LONG_AGO, LONG_AGO))
said = fpga()
if said.get("built") != ["yes"] or said.get("repository") != ["changed", NOTICE]:
    fail(f"of a design that is older than the repository, jop fpga says {said}")
said = jop("run")
if said.count("jop: " + NOTICE + "\n") != 1 or "no serial port" not in said:
    fail(f"jop run of it is to say so once, and go on:\n{said}")
if NOTICE in (said := jop("run", "--as-it-is")):
    fail(f"with --as-it-is the design does not matter:\n{said}")
if count() != 1:
    fail("it is built without being asked for")
print("  one that is older is said to be so, and nothing is held up")
jop("bitstream", ok=True)
if count() != 1:
    fail("Vivado runs, and it is the same design")
if older() or NOTICE in jop("run"):
    fail("jop bitstream has found nothing new, and it is still said to be older")
print("  until jop bitstream has looked, without the FPGA's tools if it is the same design")

# ---- the project's own design file ----
open(OWN, "w").write(text + "\n# Nothing that the design is made of.\n")
if not older():
    fail("the project's design file has changed, and nothing says so")
jop("bitstream", ok=True)
if count() != 1 or older():
    fail(f"a comment in it: Vivado has run {count()} times, and it is older: {older()}")
open(OWN, "w").write(text.replace('clkFreq = "100 MHz"', 'clkFreq = "50 MHz"').replace("System\", mhz = 100", "System\", mhz = 50").replace("Sdram\", mhz = 100", "Sdram\", mhz = 50"))
open(broken, "w").close()
jop("bitstream", ok=False)
if count() != 2 or not older():
    fail(f"another design, whose build fails: Vivado has run {count()} times, and it is older: {older()}")
os.unlink(broken)
jop("bitstream", ok=True)
if count() != 3 or older():
    fail(f"another design: Vivado has run {count()} times, and it is older: {older()}")
print("  another design is built, and is older until that has succeeded")

shutil.rmtree(work)
shutil.rmtree(there)
print("PASS")
