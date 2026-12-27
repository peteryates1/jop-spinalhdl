#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-09 against HEAD 86463914 (status item 13): `clean` with
#   the default APP_NAME deleted NetTest.jop and its link map, and `clean
#   APP_NAME=NetTest` deleted HelloWorld.jop -- every file in the directory,
#   because both removed the whole shared build directory.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: `make -C java/apps/Small clean` removes what ITS app build
# made and nothing else (status item 13).
#
# java/apps/Small holds many apps -- HelloWorld by default, and GcStressTest,
# NCoreHelloWorld, CardMarkTest, ... by APP_NAME= -- whose images sit side by
# side in one directory. `clean` was `rm -rf $(BUILD_DIR) $(JOP_OUT)`, and
# BUILD_DIR is that directory, so cleaning one app deleted all of them.
# HelloWorld.jop is the embedded image of the BRAM GC presets; losing it cost a
# sim failure and nearly a wrong SMP result.
#
# THE CHECK runs the real Makefile against a scratch build tree (JOP_CFG_DIR is
# given, so no sbt): it plants two apps' products, cleans one, and requires the
# other's to survive and the cleaned one's to be gone. Then `clean-all` must
# empty the directory, which is what java/Makefile's `clean` relies on.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

mkdir -p build
scratch=$(mktemp -d -p build .check-app-clean.XXXXXX)
trap 'rm -rf "$scratch"' EXIT
D="$scratch/java/apps/Small"
fail=0
bad() { echo "  FAIL $*"; fail=1; }

# Whatever a build of <app> leaves: the image, JOPizer's three side files, and
# the app's intermediate tree wherever the Makefile keeps it (asked, not
# assumed: `make -p` gives the Makefile's own CLASSES_DIR and PP_DIR).
plant() {
  local app=$1 db cls pp
  db=$(make -p -n -C java/apps/Small JOP_CFG_DIR="$scratch" APP_NAME="$app" clean 2>/dev/null)
  cls=$(sed -n 's/^CLASSES_DIR := //p' <<<"$db" | head -n 1)
  pp=$(sed -n 's/^PP_CLASSES_DIR := //p' <<<"$db" | head -n 1)
  [ -n "$cls" ] && [ -n "$pp" ] || { echo "check-app-clean: no CLASSES_DIR/PP_CLASSES_DIR for $app"; exit 2; }
  mkdir -p "java/apps/Small/$cls/test" "java/apps/Small/$pp/test"
  touch "java/apps/Small/$cls/test/$app.class" "java/apps/Small/$pp/test/$app.class"
  for s in "" .txt .link.txt .stats.txt .debug; do echo "$app" > "$D/$app.jop$s"; done
}
owned() {  # every file a build of <app> made
  find "$D" -type f | command grep -F "$1" | sort
}

plant HelloWorld
plant NetTest
hello=$(owned HelloWorld)
net=$(owned NetTest)

# 1. the default app's clean leaves the other app
make -s -C java/apps/Small JOP_CFG_DIR="$scratch" clean >/dev/null 2>&1
for f in $net; do [ -e "$f" ] || bad "\`make clean\` (HelloWorld) deleted ${f#"$D"/}"; done
for f in $hello; do [ -e "$f" ] && bad "\`make clean\` (HelloWorld) left its own ${f#"$D"/}"; done

# 2. another app's clean leaves the default app
plant HelloWorld
make -s -C java/apps/Small JOP_CFG_DIR="$scratch" APP_NAME=NetTest clean >/dev/null 2>&1
for f in $hello; do [ -e "$f" ] || bad "\`make clean APP_NAME=NetTest\` deleted ${f#"$D"/}"; done
for f in $net; do [ -e "$f" ] && bad "\`make clean APP_NAME=NetTest\` left its own ${f#"$D"/}"; done

# 3. clean-all empties the directory (java/Makefile's `clean` uses it)
plant NetTest
make -s -C java/apps/Small JOP_CFG_DIR="$scratch" clean-all >/dev/null 2>&1
[ -e "$D" ] && bad "\`make clean-all\` left $(find "$D" -type f | wc -l) file(s) in apps/Small"

if [ "$fail" -ne 0 ]; then
  echo "check-app-clean: FAIL -- java/apps/Small's \`clean\` must remove only the"
  echo "       products of APP_NAME's build (status item 13); \`clean-all\` removes all."
  exit 1
fi
echo "check-app-clean: OK -- apps/Small's clean removes one app's $(wc -l <<<"$hello") files and leaves the other's"
