#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert the invariant, not the tally".
# PROVED RED 2026-12-23 (status item 213, stage 4), in a copy of java/, on
#   four defects, each alone: (a) `-bootclasspath ''` deleted from config.mk
#   -- "TARGET_JAVAC_FLAGS has no -bootclasspath"; (b) JDK 8's rt.jar as the
#   boot class path, the build as it was until that day -- the probe compiled
#   java.util.concurrent; (c) SmpGcTest's Makefile spelling its own
#   `-source 8 -target 8` -- "compiles without $(TARGET_JAVAC_FLAGS)";
#   (d) Small's Makefile calling `javac` -- "runs a javac of its own". Green
#   with each undone.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# THE TARGET CODE SEES NO JDK CLASS (status item 213, stage 4).
#
# The runtime and the apps compile with the host's javac at -source 8
# -target 8 and an EMPTY boot class path (TARGET_JAVAC_FLAGS, java/config.mk),
# so JOP's runtime sources are the whole Java library they see. Until
# 2026-12-23 a JDK 8 compiled them with its rt.jar on the boot path, and
# java.lang.Override, Deprecated and SuppressWarnings came from there without
# anyone knowing. Without the flag a modern javac is worse: it compiles against
# the HOST JDK's own library, so code could use an API JOP lacks and fail only
# at link time, or not at all where nothing reaches the image.
#
# Two checks:
#  1. Every target compile goes through those flags. Each Makefile under
#     java/runtime and java/apps is asked, with `make -n`, for the commands it
#     would run, with TARGET_JAVAC set to a sentinel: each must run the
#     sentinel with the flags, and none may run a javac of its own.
#  2. The flags exclude the JDK, on this host's javac. A probe class that names
#     java.util.concurrent.ConcurrentHashMap (a JDK class JOP does not have)
#     must FAIL to compile with them; the same probe without that field must
#     compile, so the failure is the missing class and not a broken setup.
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
fail=0
SENTINEL=TARGET-JAVAC-SENTINEL
# config.mk asks sbt for the build directory unless JOP_CFG_DIR is set; `make
# -n` writes nothing there.
DUMMY_CFG=build/check-target-compile

flags=$(make -s --no-print-directory -C java/runtime JOP_CFG_DIR=$DUMMY_CFG \
          --eval 'print-target-flags: ; $(info $(TARGET_JAVAC_FLAGS))' print-target-flags 2>&1)
case "$flags" in
  *-bootclasspath*) ;;
  *) echo "  FAIL java/config.mk: TARGET_JAVAC_FLAGS has no -bootclasspath: '$flags'"; exit 1 ;;
esac

# 1. Every compile line uses the sentinel and the whole flag string.
n=0
for mk in java/runtime/Makefile java/apps/*/Makefile; do
  d=$(dirname "$mk"); t=classes; [ "$d" = java/runtime ] && t=all
  out=$(make -n -B -s --no-print-directory -C "$d" JOP_CFG_DIR=$DUMMY_CFG \
          TARGET_JAVAC=$SENTINEL "$t" 2>&1) ||
    { echo "  FAIL $mk: \`make -n $t\` failed:"; printf '%s\n' "$out" | tail -n 5; fail=1; continue; }
  other=$(printf '%s\n' "$out" | command grep -E '(^|[/ ])javac( |$)')
  [ -z "$other" ] ||
    { echo "  FAIL $mk: runs a javac of its own, not \$(TARGET_JAVAC):"; printf '        %s\n' "$other"; fail=1; }
  lines=$(printf '%s\n' "$out" | command grep -E "^$SENTINEL( |\$)")
  if [ -z "$lines" ]; then
    echo "  FAIL $mk: target '$t' runs no \$(TARGET_JAVAC) compile"; fail=1; continue
  fi
  while IFS= read -r l; do
    case "$l" in
      "$SENTINEL $flags "*|"$SENTINEL $flags") n=$((n + 1)) ;;
      *) echo "  FAIL $mk: compiles without \$(TARGET_JAVAC_FLAGS): $l"; fail=1 ;;
    esac
  done <<< "$lines"
done

# 2. The flags exclude the JDK: the same probe fails with the JDK class, and
#    compiles without it.
tmp=$(mktemp -d) || exit 2
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/stub/java/lang" "$tmp/p" "$tmp/out"
printf 'package java.lang;\npublic class Object {}\n' > "$tmp/stub/java/lang/Object.java"
printf 'package p;\npublic class Ok { Object o; }\n' > "$tmp/p/Ok.java"
printf 'package p;\npublic class Jdk { Object o; java.util.concurrent.ConcurrentHashMap m; }\n' > "$tmp/p/Jdk.java"
target_javac=$(make -s --no-print-directory -C java/runtime JOP_CFG_DIR=$DUMMY_CFG \
                 --eval 'print-target-javac: ; $(info $(TARGET_JAVAC))' print-target-javac 2>&1)
probe() { eval "$target_javac $flags -sourcepath '$tmp/stub' -d '$tmp/out' '$tmp/p/$1.java'" > "$tmp/$1.log" 2>&1; }
if ! probe Ok; then
  echo "  FAIL the control probe does not compile with TARGET_JAVAC_FLAGS:"; sed 's/^/        /' "$tmp/Ok.log"; fail=1
elif probe Jdk; then
  echo "  FAIL TARGET_JAVAC_FLAGS let $target_javac compile against a JDK's java.util.concurrent:"
  echo "        the target code would see a JDK's library, not only JOP's runtime"; fail=1
elif ! command grep -q 'java.util.concurrent does not exist' "$tmp/Jdk.log"; then
  echo "  FAIL the JDK probe failed for another reason:"; sed 's/^/        /' "$tmp/Jdk.log"; fail=1
fi

[ $fail = 0 ] && echo "  every target compile ($n, in the runtime and $(ls java/apps/*/Makefile | wc -l) apps) uses an empty boot class path, and $target_javac sees no JDK class with it"
exit $fail
