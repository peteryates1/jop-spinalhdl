#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-07 against JopSim with its card-marking barrier switched
# off (`IOSimMin.markCard` not called) and the RTL unchanged: exit 1 at the
# first round line, JopSim "bad63" against the RTL's "bad0", free memory
# diverging from round 0. With the barrier on: PASS, all 27 lines identical.
# PROVED RED AGAIN 2026-12-10 with RETENTION_FIELDS="f p c x" (status item
# 205): barrier off, JopSim "bad65" against the RTL's "bad0" at round 0, exit
# 1 -- the masked fields cannot hide the failure the guard exists for. At
# 845394ac (barrier on): PASS, 26 lines, with the retention fields
# differing on 14 of them and reported, not failed.
#
# JopSim against the RTL, line for line (status item 189).
#
#   .github/scripts/jopsim-differential.sh Small GenBarrierTest "GENBARRIER OK"
#
# Runs one image in JopSim and in Verilator (jop.system.JopGenGcAppSim, a
# single core with a card table, geometry matched to JopSim's defaults) and
# requires every UART line from the first to the verdict to be the same.
#
# WHY A DIFFERENTIAL. JopSim's card table, zero-fill and GC halt are a second
# model of the hardware. Checked only against the runtime they would agree with
# whatever assumptions they were written from; checked against the RTL, a
# difference names a fault in one of the two. GenBarrierTest prints what the
# collector saw each round (free memory, nursery and promoted words, handles
# swept, copied, reclaimed), none of it a time, so the lines must match exactly.
#
# Run from the repo root, after `make -C java tools runtime` and the app build.
set -uo pipefail

dir="$1"; app="$2"; want="$3"
budget="${JOPSIM_BUDGET:-400000000}"
# JOP_PRESET's tree, by default the one SimApp.jop loads an image from.
java_out="build/${JOP_PRESET:-ep4cgx150Serial}/java"
jopsim_jar="$java_out/tools/jopsim.jar"
image="$java_out/apps/$dir/$app.jop"
[ -f "$image" ] || { echo "FAIL: no image $image -- build it first"; exit 1; }

rtl="build/sim-logs/$app.rtl.txt"
js_log="build/sim-logs/$app.jopsim.log"
js="build/sim-logs/$app.jopsim.txt"
mkdir -p build/sim-logs

# CLK_HZ: the clock both sides count microseconds from (default 100 MHz).
clk="${CLK_HZ:-100000000}"
# jopsim.stopat: JopSim stops at the verdict line, as the RTL sim does. Only
# lines up to it are compared, and TimerIntTest and StackLimitTest never exit:
# without it JopSim ran each on to the whole budget, ~3.3 min on a CI runner.
java -Dclkfreq="$clk" -Djopsim.stopat="$want" -cp "$jopsim_jar" com.jopdesign.tools.JopSim "$image" "$budget" > "$js_log" 2>&1
rc=$?
[ $rc -eq 0 ] || { tail -n 20 "$js_log"; echo "FAIL: JopSim exited $rc"; exit 1; }

# AFTER_RESET=1: the RTL begins with its on-chip variables as a reset leaves them,
# holding old values (status item 232). JopSim always begins clean, so the lines are
# the same only if the start-up sets what it relies on. PROVED RED 2026-12-28 without
# Startup.boot's line for the lock count: no interrupt was taken.
# JOP_PRESET: a build with devices (status item 220: ep4cgx150Gpio's GPIO). The
# RTL sim then takes the same preset's image and its first core's devices.
sbt -Dsbt.log.noformat=true "Test/runMain jop.system.JopGenGcAppSim $dir $app \"$want\" clk=$clk${JOP_PRESET:+ preset=$JOP_PRESET}${AFTER_RESET:+ afterreset}" \
  > "build/sim-logs/$app.rtl.sbt.log" 2>&1
rc=$?
grep -a -E '^\[info\] (PASS|FAIL)' "build/sim-logs/$app.rtl.sbt.log"
[ $rc -eq 0 ] || { echo "FAIL: the RTL sim did not pass; see build/sim-logs/$app.rtl.sbt.log"; exit 1; }

# JopSim prints its own header and statistics around the program's output, and
# the console ends lines in CR LF: keep the program's lines, from the RTL's
# first line to the verdict.
# Blank lines are dropped on both sides: the RTL file starts with one, and
# anchoring on it matched JopSim's header gap only by coincidence.
sed -i '/^$/d' "$rtl"
first=$(head -n 1 "$rtl")
tr -d '\r' < "$js_log" | awk -v f="$first" -v w="$want" '$0==f{p=1} p && $0!=""{print} p && $0==w{exit}' > "$js"

# RETENTION_FIELDS (e.g. "f p c x"): fields whose values depend on what the
# CONSERVATIVE stack scan keeps, and so on stale stack words -- uninitialised
# locals and dead operand slots. JopSim interprets bytecodes and writes every
# push to its stack array; the board keeps the top two words in registers and
# its microcode spills what it spills, so those words differ at EVERY
# collection (13-22 slots per minor GC in GenBarrierTest; status item 205). A
# field named here is compared as `<name>*`; its raw difference is kept in
# $app.retention.diff and summarised, but cannot fail the run. Every other
# token -- the bad counts, the verdict -- must still match exactly.
masked=""
if [ -n "${RETENTION_FIELDS:-}" ]; then
  alt=$(echo "$RETENTION_FIELDS" | tr -s ' ' '|')
  if ! diff -u "$rtl" "$js" > "build/sim-logs/$app.retention.diff"; then
    echo "  (not compared) retention fields [$RETENTION_FIELDS] differ:" \
      "$(grep -c '^-[^-]' "build/sim-logs/$app.retention.diff") RTL lines; see build/sim-logs/$app.retention.diff"
  fi
  for f in "$rtl" "$js"; do sed -E -i "s/(^| )($alt)-?[0-9]+/\1\2*/g" "$f"; done
  masked=", retention fields [$RETENTION_FIELDS] masked"
fi

n=$(wc -l < "$rtl")
if diff -u "$rtl" "$js" > "build/sim-logs/$app.differential.diff"; then
  echo "PASS: JopSim and the RTL printed the same $n lines for $dir/$app$masked"
else
  head -n 40 "build/sim-logs/$app.differential.diff"
  echo "FAIL: JopSim and the RTL differ on $dir/$app (RTL $n lines); see build/sim-logs/$app.differential.diff"
  exit 1
fi
