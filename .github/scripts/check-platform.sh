#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact".
#
# A PLATFORM (status item 223) builds what this repository builds. It is the folder an
# application developer gets, with a JDK and nothing else, so an image made there
# must be the one made here, byte for byte: the same runtime, constants, compiler
# flags, linker and linker flags, each of which is assembled a second time for it
# (java/platform.mk).
#
# It is given to others, so an ordinary one must name none of this lab's units
# either: an ordinary build's Const.java has the MAC address and name of the unit it
# is for.
#
# The FPGA design is left out (DESIGN=no): CI has none, and one here may be of an
# earlier design, which `make platform` refuses. docs/status/item-223.md has the runs
# with it, on three boards.
#
# Usage: .github/scripts/check-platform.sh [preset]      from anywhere
# It works in new directories under the system's temporary folder, and leaves them.
#
# PROVED RED 2026-12-26 with the platform's linker given maxsize=32 for 48 ("HelloWorld
# is another image on the platform"), and with PlatformMain taking the board's one
# unit as an ordinary build does ("names this lab's jop-ep4cgx150-1"). Not every flag
# shows: slack=8 for 16 changes no byte of these images, here or there.
# What is left behind: on the recipe of 2026-12-31 ("make platform leaves 1540 files").
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
preset=${1:-ep4cgx150Serial}
fail() { echo "FAIL: $*"; exit 1; }
# All that is temporary in one folder, and that is gone in the end.
TMPDIR=$(mktemp -d) || exit 2
export TMPDIR
trap 'rm -rf "$TMPDIR"' EXIT
# The preset's own build is for the one unit of its board, if setup/ has one.
make -C java JOP_PRESET="$preset" tools runtime > /dev/null || fail "$preset's own tools do not build"
gen="build/$preset/java/gen/com/jopdesign/sys/Const.java"
unit=$(sed -n 's/.*ETH_HOSTNAME = "\(.*\)";/\1/p' "$gen")

unpacked() {   # the archive's path; prints where it is
  local to
  to=$(mktemp -d) && tar -C "$to" -xzf "$1" && echo "$to/jop-$preset"
}

make -C java platform JOP_PRESET="$preset" DESIGN=no > /dev/null || fail "no platform for $preset"
# 0. And it leaves nothing behind: each left its 3,500 files until 2027-01-01, and /tmp was full.
left() { [ -z "$(ls -A "$TMPDIR")" ] || fail "$1 leaves $(find "$TMPDIR" -type f | wc -l) files in the folder for temporary ones"; }
left "make platform"
make -C java platform JOP_PRESET="$preset" DESIGN=no TARGET_JAVAC=/nonexistent/javac > /dev/null 2>&1 && fail "a platform without a compiler"
left "make platform, when it fails,"
plain=$(unpacked "build/$preset/platform.tar.gz") || fail "the platform does not unpack"
[ -s "$plain/platform.toml" ] || fail "the platform does not say what it is"

# 1. No unit of this lab's in it.
classes=$(mktemp -d)
# Every archive in it, each apart from the others: until 2026-12-26 this opened those
# of lib/ and tools/ alone, and the linker's had the lab's Const.class.
while IFS= read -r j; do
  mkdir -p "$classes/$(basename "$j")" && unzip -qo "$j" -d "$classes/$(basename "$j")" || fail "$j does not open"
done < <(find "$plain" -name '*.jar' -o -name '*.zip')
[ -f "$classes/jop-runtime.jar/com/jopdesign/sys/Const.class" ] || fail "the runtime has no Const.class: this check asserts nothing"
units=$(sed -n 's/^\[\(jop-[a-z0-9-]*\)\]$/\1/p' setup/units.toml 2>/dev/null)
for u in $units; do
  command grep -rqF "$u" "$classes" "$plain/platform.toml" && fail "an ordinary platform names this lab's $u"
done
echo "  names none of this lab's $(wc -w <<<"$units") units"

# 2. The same images, from the platform made for the unit the build here is for.
same=$plain
if [ -n "$unit" ]; then
  make -C java platform JOP_PRESET="$preset" JOP_INSTANCE="$unit" DESIGN=no > /dev/null || fail "no platform for $unit"
  same=$(unpacked "build/$preset/platform-$unit.tar.gz") || fail "$unit's platform does not unpack"
fi
out=$(mktemp -d)
compare() {   # the app's folder, its package and its name
  local made="$out/$3.jop" here="build/$preset/java/apps/$1/$3.jop"
  make -C "java/apps/$1" JOP_PRESET="$preset" APP_PKG="$2" APP_NAME="$3" > /dev/null || fail "$1/$3 does not build here"
  "$same/jop" build "java/apps/$1/src/$2/$3.java" -o "$made" > "$out/$3.log" 2>&1 ||
    { cat "$out/$3.log"; fail "$1/$3 does not build on the platform"; }
  cmp "$made" "$here" || fail "$1/$3 is another image on the platform"
  echo "  $1/$3: the same image, $(stat -c %s "$made") bytes"
}
compare Smallest test HelloWorld
compare Small test GcStressTest
compare JvmTests jvm DoAll

# 3. And it runs there. HelloWorld prints for ever, so it is given an end.
timeout 120 "$plain/jop" sim java/apps/Smallest/src/test/HelloWorld.java --max 3000000 > "$out/sim.log" 2>&1
command grep -aq "Hello World" "$out/sim.log" || { cat "$out/sim.log"; fail "jop sim did not run HelloWorld"; }

# 4. Its sources are the ones it was compiled from.
unzip -qo "$plain/src.zip" -d "$out/src" || fail "src.zip does not open"
[ -f "$out/src/java/lang/String.java" ] && command grep -q 'ETH_HOSTNAME = ""' "$out/src/com/jopdesign/sys/Const.java" ||
  fail "src.zip has no String.java, or another build's Const.java"

# 5. And it can load a board: a stand-in for one, where CI has none.
.github/scripts/check-platform-run.py "$plain" "$out/HelloWorld.jop" || fail "jop run"
echo "PASS: $preset's platform builds the images this repository builds"
