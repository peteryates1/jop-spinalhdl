#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-24 (status item 179), three ways:
#   against HEAD 35d027c0, the inliner still off by default: "the default
#   link inlined nothing" for both apps;
#   with Small's NO_INLINE emptied: test/CallCost.class differs from the
#   inliner-off link;
#   with config.mk no longer passing -Djop.inline.exclude: CallCost.class and
#   all 15 jbe.micro classes differ.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: an app that MEASURES calls links with none of its own calls
# inlined, while the link-time inliner is on by default (status item 179).
#
# test.CallCost (java/apps/Small) times an empty static, virtual, private and
# interface call against a loop without one; jbe.micro's Invoke* benchmarks
# (java/apps/JbeBench, run by DoMicro) do the same. Inlined, each "call" is
# its body, and they report what a call costs as nearly nothing -- plausibly,
# and nothing else would notice. Each app's Makefile names its measuring
# classes in NO_INLINE; java/config.mk passes them to PreLinker as
# -Djop.inline.exclude, so they are neither inlined into nor inlined from.
#
# THE CHECK, per app, on the preprocessed classes PreLinker writes (pp/classes):
#   1. Linked with the defaults, the app's other classes ARE inlined (PreLinker
#      reports a site count above zero) -- otherwise the default is off and
#      check 2 compares two uninlined builds.
#   2. Its measuring classes are byte-identical to the same app linked with
#      the inliner off (INLINE=).
#   3. Linked with NO_INLINE emptied, those classes DIFFER -- so they hold
#      calls the inliner would take, and check 2 is not vacuous.
#
# Builds tools and runtime for the default preset if they are not built.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

fail=0
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

make -s -C java tools runtime > "$tmp/tools.log" 2>&1 || {
    echo "check-inline-exclusions: FAIL -- tools/runtime did not build:"; tail -20 "$tmp/tools.log"; exit 1; }

# The preprocessed-classes directory of an app build, from its own make database.
pp_dir() {  # <app dir> <make args...>
    local d=$1; shift
    make -s --no-print-directory -C "java/apps/$d" "$@" \
        --eval 'print-pp: ; @echo $(abspath $(PP_CLASSES_DIR))' print-pp
}

# Link <app> with <make args>, then copy the measuring classes into <out>.
link_into() {  # <out> <app dir> <class glob> <make args...>
    local out=$1 d=$2 glob=$3; shift 3
    local pp; pp=$(pp_dir "$d" "$@")
    rm -rf "$pp"
    if ! make -C "java/apps/$d" "$@" > "$out.log" 2>&1; then
        echo "check-inline-exclusions: FAIL -- java/apps/$d $* did not build:"; tail -20 "$out.log"; return 1
    fi
    mkdir -p "$out"
    local n=0 f
    for f in $pp/$glob; do [ -f "$f" ] && cp "$f" "$out/" && n=$((n+1)); done
    if [ "$n" = 0 ]; then
        echo "check-inline-exclusions: FAIL -- no $glob under $pp after the $d build"; return 1
    fi
}

sites() { command grep -oE 'Inlined [0-9]+ invoke sites' "$1" | command grep -oE '[0-9]+' | head -1; }

check() {  # <label> <app dir> <class glob> <make args...>
    local label=$1 d=$2 glob=$3; shift 3
    local w="$tmp/$label" bad=0
    link_into "$w-default" "$d" "$glob" "$@"        || { fail=1; return; }
    link_into "$w-off"     "$d" "$glob" "$@" INLINE= || { fail=1; return; }
    link_into "$w-noexcl"  "$d" "$glob" "$@" NO_INLINE= || { fail=1; return; }

    local n; n=$(sites "$w-default.log")
    if [ -z "$n" ] || [ "$n" = 0 ]; then
        echo "check-inline-exclusions: FAIL -- $label: the default link inlined nothing" \
             "(${n:-no inliner report}); the inliner is not on by default"
        fail=1; return
    fi
    if ! diff -rq "$w-default" "$w-off" > "$w.diff" 2>&1; then
        echo "check-inline-exclusions: FAIL -- $label: measuring classes changed by the inliner:"
        sed 's/^/  /' "$w.diff"
        bad=1
    fi
    if diff -rq "$w-off" "$w-noexcl" > /dev/null 2>&1; then
        echo "check-inline-exclusions: FAIL -- $label: with NO_INLINE emptied the classes are" \
             "unchanged too, so nothing here would be inlined and the check above proves nothing"
        bad=1
    fi
    if [ "$bad" != 0 ]; then fail=1; return; fi
    echo "check-inline-exclusions: $label -- $n sites inlined elsewhere; $glob as linked with the inliner off; without the exclusion they change"
}

check CallCost Small    'test/CallCost.class'   APP_NAME=CallCost
check DoMicro  JbeBench 'jbe/micro/*.class'     APP_NAME=DoMicro JOP_NAME=DoMicro.jop

if [ "$fail" != 0 ]; then
    echo "check-inline-exclusions: FAILED"; exit 1
fi
echo "check-inline-exclusions: OK -- CallCost and jbe.micro link with none of their calls inlined"
