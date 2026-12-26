#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
#
# The linker leaves out the methods a program cannot reach (UnusedCode, status item
# 224). Were it wrong about one, a call would seldom crash: with an override gone, the
# superclass's method answers in its place. So the programs are linked here with
# UNUSED=trap, where nothing is left out and each method that would have been says so
# and stops the machine. In JopSim: DoAll, and java/apps/Java8's, at each level of the
# inliner, for it changes which calls there are, and where.
#
# An initialiser that is left out cannot say so, for nothing calls one: there the
# programs' answers show it.
#
# PROVED RED 2026-12-26 with a new object not joined to the calls already seen (DoAll and
# two programs spring a trap), super.m() looked up one class too high (does not link), a
# static field that initialises nothing, and, by Language's answer alone, an
# interface's initialiser forgotten.
#
# Usage: check-unused.sh      JOP_PRESET as for any app (default ep4cgx150Serial)
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
preset=${JOP_PRESET:-ep4cgx150Serial}
out=build/$preset/java log=build/unused.log
bad=0
fail() { echo "FAIL $1"; bad=1; }
make -C java JOP_PRESET="$preset" tools runtime > "$log" 2>&1 || { tail -5 "$log"; echo "FAIL: no runtime"; exit 1; }
for inline in general simple ""; do
  if ! make -C java/apps/JvmTests JOP_PRESET="$preset" APP_NAME=DoAll UNUSED=trap INLINE=$inline > "$log" 2>&1; then
    grep -E "rror|xception" "$log" | grep -v '^\[' | head -3; fail "DoAll, INLINE=$inline: does not link with traps"; continue
  fi
  traps=$(sed -n 's/^unused: \([0-9]*\) methods trap$/\1/p' "$log")
  [ "${traps:-0}" -gt 100 ] || { fail "DoAll, INLINE=$inline: ${traps:-no} methods trap, so this proves nothing"; continue; }
  java -cp "$out/tools/jopsim.jar" com.jopdesign.tools.JopSim "$out/apps/JvmTests/DoAll.jop" 200000000 2>&1 | tr -d '\r' > "$log"
  want=$(sed -n 's/^DoAll: \([0-9]*\) tests.*/\1/p' "$log") ok=$(grep -c ' ok$' "$log")
  if grep -A6 UNREACHED "$log" || [ -z "$want" ] || [ "$ok" != "$want" ]; then
    fail "DoAll, INLINE=$inline: $ok of ${want:-?} ok with $traps traps"
  else
    echo "ok   DoAll, INLINE=$inline: $ok of $want, none of $traps traps sprung"
  fi
  UNUSED=trap INLINE=$inline JOP_PRESET=$preset .github/scripts/check-java8.sh > "$log" 2>&1 &&
    echo "ok   the Java 8 programs, INLINE=$inline" || { grep -E "FAIL|UNREACHED" "$log"; fail "the Java 8 programs, INLINE=$inline"; }
done
# What it left behind is no ordinary build's.
make -C java/apps/JvmTests JOP_PRESET="$preset" APP_NAME=DoAll > "$log" 2>&1 || fail "DoAll does not link again without traps"
[ $bad = 0 ] && echo "PASS: nothing that the linker leaves out is ever called"
exit $bad
