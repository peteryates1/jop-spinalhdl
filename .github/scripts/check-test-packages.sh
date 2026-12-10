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
  [system]="loads gitignored Java images (build/<config>/java); its sims run as runMain steps"
  [utils]="JopFileLoaderSpec loads a gitignored HelloWorld.jop"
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

[ $fail -eq 0 ] || exit 1
echo "  $n test packages: each runs in a CI testOnly filter, or is excluded by name (${!EXCLUDED[*]})"
