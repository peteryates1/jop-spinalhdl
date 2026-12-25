#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "never accept an exit status as
# evidence": sbt passes a filter that leaves a package out, exit 0.
# PROVED RED 2026-12-10 on 86e4751d: it named jop.net and jop.setup, the two
# test packages in no CI filter -- jop.net's three suites had failed to compile
# their Java since e79caf5d (2026-12-08) and nothing said so. Green once both
# were added to the unit job's testOnly list. Red again with jop.io.* removed
# from that list (a package dropped by an edit, not only one never added).
# PROVED RED 2026-12-23 (status item 213's follow-up): jop.utils's exclusion
# removed before ci.yml ran it -- "jop.utils is in no CI testOnly filter";
# green once jop.utils.* joined the unit job. The named-suite check: ci.yml's
# JopCoreWithSdramTest misspelt, then a runMain's JopCardMarkSim -- each
# "no class or object ... is declared"; green with both restored.
# PROVED RED 2026-12-25 (status item 220, step 3.1): it scanned jop/ alone, so
# thirdparty, a test root beside jop, ran in no job unseen. Extended to every
# root: "test package thirdparty is in no CI testOnly filter" until the unit
# job named thirdparty.*, and again with it removed.
#
# EVERY TEST PACKAGE RUNS IN CI, OR IS EXCLUDED BY NAME WITH A REASON.
#
# CI runs ScalaTest through `testOnly <package>.*` filters (ci.yml), never the
# whole of `sbt test`, so a new package under spinalhdl/src/test/scala/jop/ --
# or a suite moved into one -- is silently never run. The unit job's own count
# floor (MIN_TESTS) cannot see a missing package: the rest stay above it.
set -uo pipefail
cd "$(dirname "$0")/../.."

ci=.github/workflows/ci.yml

# Packages CI deliberately does not run, and why. Each must still exist.
declare -A EXCLUDED=(
  [system]="its sims run as runMain steps; JopCoreTest and JopCoreWithSdramTest are named in the unit job"
)

filters=$(command grep -oE 'testOnly[^"]*' "$ci" | tr ' ' '\n' | command grep -oE '^jop\.[a-z0-9_]+\.\*$' | sort -u)

fail=0; n=0
for d in spinalhdl/src/test/scala/jop/*/; do
  pkg=$(basename "$d")
  # A package with no suite (helpers only) has nothing to run.
  command grep -rqE 'extends (AnyFunSuite|AnyFlatSpec|AnyFreeSpec|AnyWordSpec|FunSuite|SpinalFormalFunSuite)' "$d" || continue
  n=$((n + 1))
  if command grep -qx "jop\.$pkg\.\*" <<< "$filters"; then continue; fi
  if [ -n "${EXCLUDED[$pkg]:-}" ]; then continue; fi
  echo "FAIL: test package jop.$pkg is in no CI testOnly filter ($ci) and not excluded here"
  fail=1
done
for pkg in "${!EXCLUDED[@]}"; do
  [ -d "spinalhdl/src/test/scala/jop/$pkg" ] || { echo "FAIL: excluded package jop.$pkg no longer exists -- drop it from EXCLUDED"; fail=1; }
done

# A TEST ROOT BESIDE jop RUNS TOO. thirdparty (status item 220, step 3.1)
# stands in for another repository's package, so its suites are outside jop on
# purpose -- and this check scanned jop/ alone, so they would have run in no
# CI job with nothing to say so. Each such root with a suite needs its own
# `<root>.*` filter.
roots=$(command grep -oE 'testOnly[^"]*' "$ci" | tr ' ' '\n' | command grep -oE '^[a-z][a-z0-9_]*\.\*$' | sort -u)
for d in spinalhdl/src/test/scala/*/; do
  root=$(basename "$d")
  [ "$root" = jop ] && continue
  command grep -rqE 'extends (AnyFunSuite|AnyFlatSpec|AnyFreeSpec|AnyWordSpec|FunSuite|SpinalFormalFunSuite)' "$d" || continue
  n=$((n + 1))
  command grep -qx "$root\.\*" <<< "$roots" && continue
  echo "FAIL: test package $root is in no CI testOnly filter ($ci)"
  fail=1
done

# A SUITE NAMED IN CI MUST EXIST. A filter may name one suite rather than a
# package (the unit job names two from the excluded jop.system), and sbt runs
# whatever matches: a renamed or deleted suite drops out with exit 0 and,
# while anything else matches, no "No tests to run" either. So every
# jop.<package>.<Class> on a non-comment line of ci.yml -- testOnly names and
# runMain mains alike -- must be declared in that package's sources.
named=$(command grep -vE '^\s*#' "$ci" | command grep -oE 'jop\.[a-z0-9_]+\.[A-Z][A-Za-z0-9_]*' | sort -u)
m=0
while IFS= read -r q; do
  [ -n "$q" ] || continue
  pkg=${q#jop.}; cls=${pkg#*.}; pkg=${pkg%%.*}
  m=$((m + 1))
  command grep -rqE "(class|object|trait) $cls([^A-Za-z0-9_]|\$)" \
      spinalhdl/src/test/scala/jop/"$pkg" spinalhdl/src/main/scala/jop/"$pkg" 2>/dev/null ||
    { echo "FAIL: $ci names $q, and no class or object $cls is declared in jop.$pkg"; fail=1; }
done <<< "$named"

[ $fail -eq 0 ] || exit 1
echo "  $n test packages: each runs in a CI testOnly filter, or is excluded by name (${!EXCLUDED[*]});" \
     "the $m jop classes ci.yml names all exist"
