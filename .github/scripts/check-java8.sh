#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
#
# java/apps/Java8's programs, on the desktop's Java and on JOP, in JopSim: both must
# print the same (status item 224). They are compiled for the desktop against Java 8's
# own API (--release 8), so none can use what Java 8 does not have.
#
# PROVED RED 2026-12-26 with each fix undone by itself: the linker's ArrayReceiver left
# out (ArrayObjects does not come to its end), a clone without its element type, string
# constants as Latin-1 bytes, a null string printed, small Integers not shared, main's
# argument null, "/ by zero" without its message, a class that makes its own subclass
# refused (with INLINE= only: the inliner removes that call), Decimal without its last
# rounding or without a power of two's nearer neighbour, and Character without toString.
# And BigNumbers with BigInteger.toString's braces left out or a wrong digit table, and
# with Arrays.copyOf as it was, an Object[] for any array.
# And ClassObjects and Language with the inliner pushing `new` for a class literal, the
# literal left as the class's structure, no objects for getClass(), none for a literal's
# superclass or an array's element class, an array's literal left a number, an enum
# without its constants, and an enum constant's body taken for an enum of its own.
#
# And 2026-12-27, the library's programs, with each of 41 parts of it undone by itself,
# among them a cause forgotten, UTF-8 longer than it need be, ties not to the even double,
# a hash not spread, arraycopy without its type check, a super call by its place in a
# table, and a carriage return written to memory.
#
# Usage: check-java8.sh [<program>...]      all of them when none is named
#   JOP_PRESET  whose build of the runtime (default ep4cgx150Serial)
#   INLINE      the linker's inliner, as for any app
#   MAX         instructions to give each program (default 400000000)
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
preset=${JOP_PRESET:-ep4cgx150Serial}
src=java/apps/Java8/src
[ $# -gt 0 ] || set -- $(cd $src/java8 && ls ./*.java | sed 's|^\./||; s|\.java$||')
v=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')
[ "${v%%.*}" -ge 19 ] 2>/dev/null ||
  { echo "FAIL: needs JDK 19 or newer, not ${v:-?}: older ones print some doubles with a digit more"; exit 1; }
[ $# -gt 0 ] || { echo "FAIL: no program in $src/java8"; exit 1; }
work=build/java8 out=build/$preset/java
mkdir -p "$work/desktop"
make -C java JOP_PRESET="$preset" tools runtime > "$work/make.log" 2>&1 ||
  { tail -20 "$work/make.log"; echo "FAIL: the runtime does not build"; exit 1; }
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$work/desktop" $src/java8/*.java ||
  { echo "FAIL: not Java 8"; exit 1; }
# System.out's charset on JOP, whatever this machine's is.
utf8="-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8"
bad=0
for p in "$@"; do
  java $utf8 -cp "$work/desktop" "java8.$p" > "$work/$p.want" 2>&1
  # Only this one may end with an exception. JOP names it too, without the frames.
  if [ $? = $([ "$p" = Uncaught ] && echo 1 || echo 0) ]; then
    [ "$p" != Uncaught ] || sed -i '/^\tat /d; s/^Exception in thread "main"/Uncaught exception:/' "$work/$p.want"
  else
    cat "$work/$p.want"; echo "FAIL $p: fails on the desktop"; bad=1; continue
  fi
  make -C java/apps/Java8 JOP_PRESET="$preset" APP_NAME="$p" > "$work/$p.log" 2>&1 ||
    { grep -E "rror|xception" "$work/$p.log" | head -5; echo "FAIL $p: does not build for JOP"; bad=1; continue; }
  timeout 600 java -cp "$out/tools/jopsim.jar" com.jopdesign.tools.JopSim \
    "$out/apps/Java8/$p.jop" "${MAX:-400000000}" > "$work/$p.raw" 2>&1
  # What the program printed: after the runtime's own lines, to the end it announces.
  tr -d '\r' < "$work/$p.raw" | awk '/^JVM exit!/{exit} /^saved sp=/{on=0} on{print} /^M0$/{on=1}' | sed '${/^$/d}' > "$work/$p.got"
  if ! grep -q '^JVM exit!' "$work/$p.raw"; then
    tail -4 "$work/$p.raw" | cut -c1-160; echo "FAIL $p: did not come to its end"; bad=1
  elif d=$(diff "$work/$p.want" "$work/$p.got"); then
    echo "ok   $p: $(wc -l < "$work/$p.want") lines the same"
  else
    echo "$d" | head -${LINES_SHOWN:-20}; echo "FAIL $p: < is Java's, > JOP's"; bad=1
  fi
done
[ $bad = 0 ] && echo "PASS: JOP prints what Java does, $# programs"
exit $bad
