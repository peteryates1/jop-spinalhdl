#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-09-04 by changing console.mk's guard message, so the phrase this asserts no longer appears.
# PROVED RED 2026-11-03 (coverage) on alchitry-au-ddr3-test's own `monitor`, which
# called a script that does not exist (named, exit 1); and with cyc5000-sdram, which
# uses console.mk, added to known_own_console (named as no longer an exception).
# PROVED RED 2026-12-08 (item 126) on the unfixed console.mk and scripts: on all 13
# boards dualSplitRates SYSTEM=sdr derived 2000000 (want 1000000) and SYSTEM=nosuch
# 2000000 (want a refusal); download.py and monitor.py ran on without a rate. And
# with summary_baud mutated to read a fixed $3: every dual-summary case derived ''.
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
# An inherited BAUD or SYSTEM would decide every derivation below.
unset BAUD SYSTEM

# The phrase the guard must emit. Deliberately not a substring of any make
# diagnostic, and not of the target name.
GUARD_PHRASE='baud rate is not known'
# Same discipline for the port: a phrase no make diagnostic can produce, and not
# a substring of the target name.
PORT_PHRASE='serial port could not be resolved'

# REAL SUMMARIES, written by JopTopVerilog (`runMain jop.system.JopTopVerilog
# <preset> buildtree`, 2026-12-08) and copied unchanged -- except
# dualSplitRates, which is wukongDualIndependent's with the [sdr] rate changed
# to 1000000. Every real dual preset runs both halves at 2 Mbaud, so without it
# nothing could tell "this system's rate" from "the first system's rate":
# console.mk took `head -1` and was right only because the two agreed.
#
# Whether the GENERATOR still writes what these fixtures hold is
# ConsoleBaudDerivationTest's question: it puts every preset's summary through
# the same derivation, in the unit suite. This guard asks the other half --
# does every board's flow reach that derivation, unoverridden?
FIXTURES="$PWD/.github/scripts/fixtures/summaries"
# fixture:SYSTEM:expected BAUD (empty = must refuse, i.e. BAUD stays empty).
derivation_cases="
  wukongFull::1000000
  wukongDdr3::2000000
  wukongDualIndependent::2000000
  wukongDualIndependent:ddr3:2000000
  wukongDualIndependent:sdr:2000000
  dualSplitRates::2000000
  dualSplitRates:ddr3:2000000
  dualSplitRates:sdr:1000000
  dualSplitRates:nosuch:
  no-such-build::
"

# The BAUD console.mk derives, read from make itself rather than from a copy of
# its grep: --eval adds a rule that prints the variable after this board's
# Makefile has set everything up.
derived_baud() {
  make -s --no-print-directory -C "fpga/$1" \
       --eval 'jop-guard-baud: ; @echo "$(BAUD)"' jop-guard-baud \
       CFG_DIR="$2" ${3:+SYSTEM=$3} 2>/dev/null | tail -1
}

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

  # THE DERIVATION ITSELF, through this board's own flow (status item 126).
  # Everything above passes BAUD= by hand, so until 2026-12-08 the line that
  # reads the rate out of the summary never ran against one here: a renamed
  # label, an added field or a changed per-system prefix would have left BAUD
  # empty or wrong while this guard stayed green.
  bad=""
  for case in $derivation_cases; do
    IFS=: read -r fixture system want <<<"$case"
    got=$(derived_baud "$board" "$FIXTURES/$fixture" "$system")
    [ "$got" = "$want" ] ||
      bad="$bad
      $fixture${system:+ SYSTEM=$system}: BAUD='$got', want '${want}'"
  done
  if [ -n "$bad" ]; then
    echo "FAIL — the baud derived from a real summary is wrong:$bad"
    fail=1
    continue
  fi

  echo "ok"
done

bfail=$fail

# THE SCRIPTS MUST NOT SUPPLY ONE EITHER (status item 126). download.py
# defaulted to 2000000 and monitor.py to 1000000 -- two answers to one
# question, neither of them the build's -- reachable by hand and through
# run_bench. Each must refuse without a rate, before it opens anything.
#
# Only /dev/null is ever named as the port, so this is safe to run against the
# UNFIXED scripts too (that is how it was proved red): an old script given no
# port would have opened /dev/ttyUSB0 or a guessed port, a real board.
SCRIPT_PHRASE='no baud rate given'
sfail=0
for call in "download.py -R /dev/null" "download.py -e app.jop /dev/null" "monitor.py /dev/null"; do
  printf '  %-30s ' "$call"
  # shellcheck disable=SC2086
  out=$(timeout 20 python3 fpga/scripts/$call 2>&1)
  if [ $? -eq 0 ]; then
    echo "FAIL — ran without a baud rate"
    sfail=1
  elif ! grep -qF "$SCRIPT_PHRASE" <<<"$out"; then
    echo "FAIL — failed, but not by refusing the missing rate:"
    sed 's/^/      /' <<<"$out" | tail -2
    sfail=1
  else
    echo "ok"
  fi
done
[ "$sfail" -eq 0 ] || fail=1

if [ "$bfail" -ne 0 ]; then
  cat <<'EOF'

A console flow accepts an unknown baud, or derives the wrong one from its
build's summary. Either way the board is driven at a rate the bitstream does
not use -- which reads as a dead board rather than as a misconfiguration.

The baud comes from the build (fpga/scripts/summary_baud). If the build did
not state one, stop.
EOF
fi
[ "$fail" -eq 0 ] || exit 1

echo "  all console flows refuse an unknown baud and derive a known one"

# COVERAGE: A BOARD WITH ITS OWN CONSOLE TARGET FAILS. It does not import the
# guard, so a green run above says nothing about it. This used to be a note,
# printed on every green run and read by nobody: alchitry-au-ddr3-test's
# `make monitor` sat under it calling ../alchitry-au/monitor.py, a script that
# does not exist, at a rate a Makefile constant chose (found 2026-11-03).
#
# The one exception is named with the item that owns it, so the list cannot
# grow silently -- and it must still be one, or the entry goes.
known_own_console=""   # colorlight-i5 was the last (status item 70, closed 2026-12-08)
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
