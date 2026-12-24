#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact, not the build".
# PROVED RED 2026-12-24 (status item 179), two ways:
#   against cd5079b9's GeneralInliner, which refused every callee that needs
#   a null check: all 16 probes "no call of JVMHelp.nullPoint" and "still
#   makes an instance call" (loopNull: invokevirtual NullCheckInlineTest$Net.loop);
#   with the check calling JVMHelp.arrayBound in place of nullPoint: all 16
#   "no call of JVMHelp.nullPoint".
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: the general inliner TAKES the callees that need a null
# check, with JOP's check (status item 179).
#
# jvm.NullCheckInlineTest (DoAll) holds the code shapes the check must keep:
# a null receiver throws NullPointerException before the callee's first side
# effect, catchable as one. Every probe passes with the inliners off too --
# the calls are then plain invokes, which JOP's microcode checks. So the test
# proves the check only while the inliner really replaces those calls by it;
# if it went back to refusing them (as it did until 2026-12-24, because
# jcopter's check, `athrow` of null, is not a NullPointerException on JOP),
# the test would pass and prove nothing.
#
# THE CHECK, on the classes PreLinker writes for DoAll with the defaults
# (pp/classes): each probe method below
#   1. calls com.jopdesign.sys.JVMHelp.nullPoint, the check's throw, and
#   2. makes no instance call at all (invokevirtual, invokeinterface, or an
#      invokespecial other than a constructor): every instance call a probe
#      makes is one the inliner must take. javap names a callee in the
#      method's own class without its class, so the rule is by instruction,
#      not by name.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

make -s -C java tools runtime > "$tmp/tools.log" 2>&1 || {
    echo "check-inline-nullcheck: FAIL -- tools/runtime did not build:"; tail -20 "$tmp/tools.log"; exit 1; }

pp=$(make -s --no-print-directory -C java/apps/JvmTests APP_NAME=DoAll \
        --eval 'print-pp: ; @echo $(abspath $(PP_CLASSES_DIR))' print-pp)
rm -rf "$pp"
if ! make -C java/apps/JvmTests APP_NAME=DoAll > "$tmp/link.log" 2>&1; then
    echo "check-inline-nullcheck: FAIL -- DoAll did not link:"; tail -20 "$tmp/link.log"; exit 1
fi
command grep -o 'General: inlined.*' "$tmp/link.log" | head -1 | sed 's/^/check-inline-nullcheck: /'

# <class> <method>: the probes, each a method whose calls must be replaced
# by inlined code with the null check.
probes='NullCheckInlineTest loopNull
NullCheckInlineTest takeNull
NullCheckInlineTest nextNull
NullCheckInlineTest pumpNull
NullCheckInlineTest runNull
NullCheckInlineTest passNull
NullCheckInlineTest relayNull
NullCheckInlineTest loopTwiceNull
NullCheckInlineTest argFirst
NullCheckInlineTest idleRangeEnd
NullCheckInlineTest catchKinds
NullCheckInlineTest loopPassing
NullCheckInlineTest loopUntilNull
NullCheckInlineTest$Secret peekNull
NullCheckInlineTest$ZLate goNull
NullCheckInlineTest$Locked loop'

fail=0
n=0
while read -r cls meth; do
    n=$((n+1))
    f="$pp/jvm/$cls.class"
    if [ ! -f "$f" ]; then
        echo "check-inline-nullcheck: FAIL -- no $f"; fail=1; continue
    fi
    # The method's code: from its header to the next blank line.
    javap -c -p "$f" > "$tmp/javap.txt" 2>&1 || { echo "check-inline-nullcheck: FAIL -- javap $f"; fail=1; continue; }
    body=$(awk -v m="$meth" '
        $0 ~ "^  .*[ .]" m "\\(" { on = 1 }
        on && /^$/ { exit }
        on { print }' "$tmp/javap.txt")
    if [ -z "$body" ]; then
        echo "check-inline-nullcheck: FAIL -- $cls.$meth not found in $f"; fail=1; continue
    fi
    if ! command grep -q 'invokestatic .*com/jopdesign/sys/JVMHelp\.nullPoint:()V' <<<"$body"; then
        echo "check-inline-nullcheck: FAIL -- $cls.$meth: no call of JVMHelp.nullPoint, so no inlined null check"
        fail=1
    fi
    left=$(command grep -E 'invoke(virtual|special|interface) ' <<<"$body" \
             | command grep -v '"<init>"' || true)
    if [ -n "$left" ]; then
        echo "check-inline-nullcheck: FAIL -- $cls.$meth still makes an instance call:"
        sed 's/^ */    /' <<<"$left"
        fail=1
    fi
done <<<"$probes"

if [ "$n" -lt 16 ]; then
    echo "check-inline-nullcheck: FAIL -- read $n probes, expected 16"; fail=1
fi
if [ "$fail" != 0 ]; then
    echo "check-inline-nullcheck: FAILED"; exit 1
fi
echo "check-inline-nullcheck: OK -- all $n NullCheckInlineTest probes inline their callees with JVMHelp.nullPoint's check"
