#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-27 with the same break as check-debug-steps.py ("'run', command 2 of
# 108, is not answered as on desktop Java"), and with the caches not told of what the
# debugger writes: Cached.java printed "field 1, element 2" for 50 and 60.
#
# The debugger against the hardware's description (status item 224, step 5.6): what
# check-debug.py asks of JopSim, asked of the RTL in simulation, with the classic stack and
# with the stack cache; and the two stepped side by side.
#
#   check-debug-rtl.sh [<port>]
#
# It makes both platforms (make -C java platform). One simulator serves all of it
# (jop.system.JopDebugSim): it compiles each design once, and runs one program at a time.
set -euo pipefail
cd "$(dirname "$0")/../.." || exit 2
port=${1:-4810}
work=$(mktemp -d)
log=$work/simulator.log

fail() { echo "FAIL: $*"; tail -40 "$log" 2>/dev/null || true; exit 1; }

for preset in ep4cgx150Serial wukongDdr3; do
  make -s -C java platform JOP_PRESET=$preset DESIGN=no > "$work/$preset.log" 2>&1 || { tail -30 "$work/$preset.log"; fail "no platform of $preset"; }
  tar -C "$work" -xzf "build/$preset/platform.tar.gz"
done

sbt -Dsbt.log.noformat=true "Test/runMain jop.system.JopDebugSim $port" > "$log" 2>&1 &
sbt=$!
quit() {
  python3 -c "import socket; socket.create_connection(('127.0.0.1', $port), 5).sendall(b'quit\n')" 2>/dev/null || true
  wait $sbt 2>/dev/null || true
  rm -rf "$work"
}
trap quit EXIT
for _ in $(seq 600); do
  grep -q 'JopDebugSim: ready' "$log" && break
  kill -0 $sbt 2>/dev/null || fail "the simulator does not start"
  sleep 1
done
grep -q 'JopDebugSim: ready' "$log" || fail "the simulator does not start"

steps() {
  "$work/jop-$1/jop" build java/platform/test/demo/Debuggee.java --debug -o "$work/$1.jop" > /dev/null
  .github/scripts/check-debug-steps.py "$work/jop-$1" "$work/$1.jop" demo.Debuggee 20000 "$port" ${2:-} | tee "$work/steps.log"
  grep -q '^PASS: JopSim and the RTL .*20000 bytecodes' "$work/steps.log" || fail "the simulator and the hardware part ways"
}
sessions() {
  .github/scripts/check-debug.py "$work/jop-$1" --rtl "$port" ${2:-} | tee "$work/sessions.log"
  tail -1 "$work/sessions.log" | grep -qx PASS || fail "the debugger does not find on the RTL what it finds elsewhere"
}
steps ep4cgx150Serial
sessions ep4cgx150Serial
steps wukongDdr3 stackcache=8192
sessions wukongDdr3 stackcache=8192
grep -q 'frames off the chip' "$work/sessions.log" || fail "no session looked at frames that are off the chip"
echo "PASS: the debugger on the RTL"
