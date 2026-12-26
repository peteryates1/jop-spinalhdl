#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact".
#
# THE OTHER USERS OF THE HARDWARE LAYER (status item 220). The `hardware`
# project is built as source by repositories beside this one -- the Atari 800's
# is the first -- so a change here can break them, and no CI job of this
# repository would say so: CI has only this one checked out.
#
# This finds them, by their build.sbt naming ../jop-spinalhdl's hardware
# project, compiles each with its tests against this tree as it stands, and runs
# those of its tests that name the hardware layer (`hw.`): a pin that moved
# still compiles.
# PROVED RED 2026-12-26 on the Atari 800's repository: with a method its top
# calls renamed ("value makeBool is not a member"), and with one of the
# Wukong's HDMI pins moved, which compiles and fails its binding suite.
# Run it after changing hardware/. It is LOCAL: with no such repository beside
# this one it says so, and checks nothing.
#
# Usage: .github/scripts/check-hardware-users.sh      (or: make check-users)
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
here=$(basename "$PWD")
found=0
fail=0

for build in ../*/build.sbt; do
  [ -f "$build" ] || continue
  dir=$(dirname "$build")
  grep -qE "ProjectRef\(file\(\"\.\./$here\"\), *\"hardware\"\)" "$build" || continue
  found=$((found + 1))
  name=$(basename "$dir")
  log="$PWD/build/hardware-users/$name.log"
  mkdir -p "$(dirname "$log")"
  # In every project of its build, so its own code is reached whatever its
  # projects are called; and its suites by file name, which is their class's.
  suites=$(grep -rlE '\bhw\.' --include='*.scala' "$dir" 2>/dev/null | grep '/src/test/' |
           sed 's|.*/||; s|\.scala$||' | sort -u)
  cmds=("Test/compile")
  [ -n "$suites" ] && cmds+=("testOnly $(for t in $suites; do printf '*.%s ' "$t"; done)")
  if (cd "$dir" && sbt -Dsbt.log.noformat=true "${cmds[@]}" < /dev/null) > "$log" 2>&1 &&
     grep -q '^\[success\] Total time' "$log" &&
     { [ -z "$suites" ] || grep -qE '^\[info\] Tests: succeeded [1-9][0-9]*, failed 0,' "$log"; }; then
    printf '  ok    %-24s compiles; its hw suites pass: %s (%s)\n' "$name" "$(echo ${suites:-none})" \
      "$(git -C "$dir" rev-parse --short HEAD 2>/dev/null)"
  else
    printf '  FAIL  %-28s does not; see %s\n' "$name" "$log"
    grep -E '^\[error\]' "$log" | head -8 | cut -c1-200 | sed 's/^/        /'
    fail=1
  fi
done

if [ "$found" -eq 0 ]; then
  echo "  no repository beside this one builds on its hardware project: nothing checked"
fi
exit "$fail"
