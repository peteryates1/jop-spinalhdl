#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-09-04 by changing console.mk's guard message, so the phrase this asserts no longer appears.
# PROVED RED 2026-11-03 (coverage) on alchitry-au-ddr3-test's own `monitor`, which
# called a script that does not exist (named, exit 1); and with cyc5000-sdram, which
# uses console.mk, added to known_own_console (named as no longer an exception).
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: an unknown baud must STOP the console targets, not fall back
# to a constant.
#
# fpga/console.mk derives BAUD from the build summary with
#   BAUD ?= $(shell grep -h 'UART baud' ... 2>/dev/null | ...)
# which yields EMPTY whenever the summary is missing or carries no UART line --
# and StandaloneBuild omits that line by design for a design with no UART. The
# empty variable then expands to nothing, the positional argument vanishes, and
# download.py supplies its own 2000000 default. On a 1 Mbaud design that prints
# garbage, which is indistinguishable from a board that never booted.
#
# console.mk's own header says it exists to stop exactly this: twelve board
# Makefiles each carried their own BAUD_RATE constant and two boards refused to
# download in one session because a constant disagreed with the config. The
# constant was not eliminated -- it moved into download.py, where it is
# invisible to anyone reading the Makefile.
#
# WHY THIS MATCHES A DISTINCTIVE PHRASE AND NOT JUST THE EXIT CODE, OR THE WORD
# "baud". `make require-baud` against the unfixed tree also exits non-zero, with
#   No rule to make target 'require-baud'
# -- which contains the word "baud", so both an exit-code test AND a naive
# `grep -i baud` pass for the wrong reason before the fix exists. Observed while
# writing this. The assertion is on a phrase only the guard itself can emit.
#
# Usage: .github/scripts/check-console-baud.sh
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
fail=0

# The phrase the guard must emit. Deliberately not a substring of any make
# diagnostic, and not of the target name.
GUARD_PHRASE='baud rate is not known'
# Same discipline for the port: a phrase no make diagnostic can produce, and not
# a substring of the target name.
PORT_PHRASE='serial port could not be resolved'

# console.mk is included by quartus.mk and vivado.mk as well as directly, so
# every board folded onto either shared flow has console targets. Listing only
# the direct includers tested 5 boards and missed the rest.
boards=$(grep -lE 'include \.\./(console|quartus|vivado)\.mk' fpga/*/Makefile \
         | sed 's|fpga/||;s|/Makefile||')

for board in $boards; do
  printf '  %-30s ' "$board"

  # An empty BAUD must stop the flow, and say why.
  out=$(make -C "fpga/$board" require-baud BAUD= 2>&1)
  rc=$?

  if [ "$rc" -eq 0 ]; then
    echo "FAIL — an empty BAUD was accepted"
    fail=1
    continue
  fi
  if ! grep -qF "$GUARD_PHRASE" <<<"$out"; then
    echo "FAIL — refused, but not by the baud guard:"
    sed 's/^/      /' <<<"$out" | head -3
    fail=1
    continue
  fi

  # A known baud must pass, or the guard is just breaking the console.
  if ! make -C "fpga/$board" require-baud BAUD=115200 >/dev/null 2>&1; then
    echo "FAIL — a valid BAUD was rejected"
    fail=1
    continue
  fi

  # THE PORT NEEDS THE SAME GUARD. SERIAL_PORT is a $(shell ...) that yields
  # empty when the board is unplugged, and with it empty `download.py -R
  # <blank> 1000000` binds the BAUD as the port -- failing with "could not open
  # port 1000000", which names the baud as the port. Status item 126.
  out=$(make -C "fpga/$board" require-port SERIAL_PORT= 2>&1)
  if [ $? -eq 0 ]; then
    echo "FAIL — an empty SERIAL_PORT was accepted"
    fail=1
    continue
  fi
  if ! grep -qF "$PORT_PHRASE" <<<"$out"; then
    echo "FAIL — refused, but not by the port guard:"
    sed 's/^/      /' <<<"$out" | head -3
    fail=1
    continue
  fi
  if ! make -C "fpga/$board" require-port SERIAL_PORT=/dev/null >/dev/null 2>&1; then
    echo "FAIL — a valid SERIAL_PORT was rejected"
    fail=1
    continue
  fi

  echo "ok"
done

if [ "$fail" -ne 0 ]; then
  cat <<'EOF'

A console target accepts an unknown baud. It will reach download.py with the
argument missing, and download.py will silently substitute 2000000 -- which
reads as a dead board rather than as a misconfiguration.

The baud comes from the build. If the build did not state one, stop.
EOF
  exit 1
fi

echo "  all console flows refuse an unknown baud"

# COVERAGE: A BOARD WITH ITS OWN CONSOLE TARGET FAILS. It does not import the
# guard, so a green run above says nothing about it. This used to be a note,
# printed on every green run and read by nobody: alchitry-au-ddr3-test's
# `make monitor` sat under it calling ../alchitry-au/monitor.py, a script that
# does not exist, at a rate a Makefile constant chose (found 2026-11-03).
#
# The one exception is named with the item that owns it, so the list cannot
# grow silently -- and it must still be one, or the entry goes.
known_own_console="colorlight-i5"   # hardcodes BAUD := 1000000, status item 70
uncovered=""
for mk in fpga/*/Makefile; do
  board=$(basename "$(dirname "$mk")")
  own=no
  if ! grep -qE 'include \.\./(console|quartus|vivado)\.mk' "$mk" &&
     grep -qE '^(download|monitor|reset|redownload):' "$mk"; then
    own=yes
  fi
  case " $known_own_console " in
    *" $board "*)
      if [ "$own" = yes ]; then
        echo "  note: $board keeps its own console (status item 70)"
      else
        echo "FAIL — $board no longer has its own console: drop it from known_own_console"
        fail=1
      fi ;;
    *) [ "$own" = yes ] && uncovered="$uncovered $board" ;;
  esac
done
if [ -n "$uncovered" ]; then
  cat <<EOF
FAIL — own console targets, not console.mk's:$uncovered

  Such a board's port, rate and monitor script are its own copy, which nothing
  above checks. Include ../console.mk (directly, or through quartus.mk or
  vivado.mk); an exerciser names its design with GEN_MAIN=jop.system.XxxBuild
  so fpga/unit.mk finds its unit, and states its rate in its build summary.
EOF
  fail=1
fi
[ "$fail" -eq 0 ] || exit 1
