#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-19 (the scratch-area cases) against the Jopa of HEAD
# f63b689d: 33 constants said only "operand wrong: 32"; 33 variables assembled.
# PROVED RED 2026-12-08 against the Jopa of HEAD 872ad97d (status item 191): it
# assembled `foo`, `dupp`, `ldmm 3`, `ld0 5`, `add pop` and a bare `ldi` without
# a word, took two `iadd:` handlers, accepted a source with no sys_noim, sys_int,
# sys_exc or sys_gcstop, and left rom.mif, mem_rom.dat and the jump table behind
# after an undefined label; asm/Makefile cut gcc's preamble with `sed '1,35d'`.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: the microcode assembler must FAIL on a source it cannot
# assemble, say why, and leave nothing behind for sbt to compile.
#
# Until item 191 Jopa failed silently. An unknown word became a symbol operand
# for no instruction, so the line emitted nothing; an operand given to an
# instruction that takes none was dropped; the second instruction on a line was
# dropped; a missing special handler became address 0, which restarts the core;
# a second handler for one bytecode replaced the first; and its outputs were
# written before it reported an undefined label, so the build carried on with
# them if anything ignored the exit status.
#
# Each case below is a small source run through the real jopa.jar, and the
# check is on Jopa's MESSAGE (and on the files left in the output directory),
# not on its exit status alone.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

JAR=build/java/tools/jopa.jar
make -s -C java/tools jopa >/dev/null || { echo "  FAIL could not build $JAR"; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail=0
n=0

# A minimal source that assembles: the version, one variable, the four
# special handlers and one bytecode handler.
base() {
  cat <<'EOF'
version = 1
a ?
sys_noim: nop nxt
sys_int: nop nxt
sys_exc: nop nxt
sys_gcstop: nop nxt
iadd: add nxt
EOF
}

outputs="rom.mif mem_rom.dat ram.mif mem_ram.dat JumpTableData.scala"

# run NAME SOURCE-TEXT -> sets $out (Jopa's output) and $dir (its output dir)
run() {
  dir="$work/$1"; mkdir -p "$dir"
  printf '%s\n' "$2" > "$dir/t.asm"
  out=$(java -jar "$JAR" -s "$dir" -d "$dir" t.asm 2>&1)
  rc=$?
}

# expect_error NAME SOURCE MESSAGE-REGEX: Jopa refuses, says MESSAGE, writes nothing
expect_error() {
  n=$((n + 1))
  # stale outputs from an earlier good run must not survive a failed one
  mkdir -p "$work/$1"
  for f in $outputs; do echo stale > "$work/$1/$f"; done
  run "$1" "$2"
  if ! printf '%s' "$out" | command grep -Eiq "$3"; then
    echo "  FAIL $1: Jopa did not report /$3/ (exit $rc). It said:"
    printf '%s\n' "$out" | sed 's/^/         /' | head -8
    fail=1
  elif [ "$rc" -eq 0 ]; then
    echo "  FAIL $1: Jopa reported the error but exited 0"
    fail=1
  else
    left=""
    for f in $outputs; do [ -e "$dir/$f" ] && left="$left $f"; done
    if [ -n "$left" ]; then
      echo "  FAIL $1: Jopa failed but left outputs behind:$left"
      fail=1
    fi
  fi
}

# The control: the base source assembles and writes every output.
n=$((n + 1))
run good "$(base)"
missing=""
for f in $outputs; do [ -s "$dir/$f" ] || missing="$missing $f"; done
if [ "$rc" -ne 0 ] || [ -n "$missing" ]; then
  echo "  FAIL control: the minimal source did not assemble (exit $rc, missing:$missing)"
  printf '%s\n' "$out" | sed 's/^/         /' | head -8
  fail=1
fi

expect_error unknown-word    "$(base)"$'\nfoo'          "'foo' is not an instruction"
expect_error misspelt-instr  "$(base)"$'\ndupp'         "'dupp' is not an instruction"
expect_error misspelt-opd    "$(base)"$'\nldmm 3'       "'ldmm' is not an instruction"
expect_error operand-to-none "$(base)"$'\nld0 5'        "'ld0' takes no operand"
expect_error symbol-to-none  "$(base)"$'\nadd a'        "'add' takes no operand"
expect_error two-instrs      "$(base)"$'\nadd pop'      "two instructions on one line: add, pop"
expect_error no-operand      "$(base)"$'\nldi'          "'ldi' needs an operand"
expect_error dup-handler     "$(base)"$'\niadd: sub nxt' "handler iadd: defined twice"
expect_error undefined-label "$(base)"$'\njmp nowhere\nnop\nnop' "symbol nowhere not defined"
for s in sys_noim sys_int sys_exc sys_gcstop; do
  expect_error "no-$s" "$(base | command grep -v "^$s:")" "special handler $s: is missing"
done

# THE SCRATCH AREA HOLDS 32 VARIABLES AND 32 CONSTANTS (status item 52). Jopa
# puts variables at 0.. and constants at 32..; `ldm`/`stm`/`ldi` carry a 5-bit
# operand, and the Java stack starts at STACK_OFF = 64. Jopa's own limit was 62
# constants and it never counted variables. A 33rd that is USED was already
# refused, as "operand wrong: 32", which does not say the area is full; a 33rd
# variable declared and unused assembled silently, its word shared with the
# first constant. Now each is refused where it is declared, by name. In
# December 2026 jvm.asm had 23 variables and 28 constants.
ldis() { local i; for i in $(seq 1 "$1"); do echo "ldi $((1000 + i))"; echo "pop"; done; }
vars() { local i; for i in $(seq 1 "$1"); do echo "v$i ?"; done; }
# Controls: exactly 32 of each assemble (the base declares one variable).
n=$((n + 1))
run consts-at-limit "$(base)"$'
'"$(ldis 32)"
[ "$rc" -eq 0 ] || { echo "  FAIL control: 32 constants did not assemble (exit $rc)"; printf '%s\n' "$out" | head -4; fail=1; }
n=$((n + 1))
run vars-at-limit "$(base)"$'
'"$(vars 31)"
[ "$rc" -eq 0 ] || { echo "  FAIL control: 32 variables did not assemble (exit $rc)"; printf '%s\n' "$out" | head -4; fail=1; }
expect_error too-many-consts "$(base)"$'
'"$(ldis 33)" "too many constants: 33"
expect_error too-many-vars   "$(base)"$'
'"$(vars 32)" "too many variables: 33"

# The microcode build (asm/Makefile, and asm/assemble.sh where the preprocessor
# runs since item 201) must not cut gcc's preamble by line count: its length is
# gcc's, not ours. -nostdinc stops gcc including stdc-predef.h at all.
n=$((n + 1))
if command grep -Eq "sed -i '1,[0-9]+d'" asm/Makefile asm/assemble.sh; then
  echo "  FAIL asm/Makefile deletes a fixed number of leading lines from gcc's output"
  fail=1
fi
gcc_lines=$(cat asm/Makefile asm/assemble.sh | command grep -c 'gcc -x c -E')
nostd=$(cat asm/Makefile asm/assemble.sh | command grep -c 'gcc -x c -E.*-nostdinc')
if [ "$gcc_lines" -eq 0 ] || [ "$gcc_lines" -ne "$nostd" ]; then
  echo "  FAIL asm/: $nostd of $gcc_lines preprocessor runs pass -nostdinc"
  fail=1
fi

[ "$fail" -ne 0 ] && exit 1
echo "  microcode toolchain: $n checks, Jopa refuses every bad source and leaves no output"
