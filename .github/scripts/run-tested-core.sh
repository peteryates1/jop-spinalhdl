#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
#
# DoAll on a core of tested.toml, on the RTL, with the image linked for its preset
# (status item 220, step 3.9). CI runs every core every night.
#
# Usage: .github/scripts/run-tested-core.sh <core>     from anywhere
#        .github/scripts/run-tested-core.sh --list     the cores, as a JSON array
#
# PROVED RED 2026-12-26 with IntegerComputeUnit taking the remainder's sign from the
# divisor, on `int-dsp`: "IntArithmetic failed!", 72 ok of 73, exit 1. And on a core
# that is not in the file.
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

ask() { python3 -I -c '
import sys, tomllib
cores = tomllib.load(open("tested.toml", "rb"))["core"]
if sys.argv[1] == "--list":
    import json; print(json.dumps([c["name"] for c in cores]))
else:
    print(next((c["preset"] for c in cores if c["name"] == sys.argv[1]), ""))' "$1"; }

[ $# -eq 1 ] || { echo "usage: $0 <core of tested.toml>, or --list"; exit 2; }
[ "$1" = "--list" ] && { ask --list; exit; }
core=$1
preset=$(ask "$core")
[ -n "$preset" ] || { echo "FAIL: tested.toml has no core '$core': $(ask --list)"; exit 1; }

make -C java JOP_PRESET="$preset" tools runtime &&
  make -C java/apps/JvmTests JOP_PRESET="$preset" APP_NAME=DoAll ||
  { echo "FAIL: core $core: DoAll for $preset does not build"; exit 1; }

mkdir -p build/sim-logs
out=build/sim-logs/tested-core-$core.out
sbt -Dsbt.log.noformat=true "Test/runMain jop.system.JopTestedCoreSim $core" 2>&1 | tee "$out"
grep -qE "PASS: core $core: " "$out" || { echo "FAIL: core $core printed no PASS"; exit 1; }
