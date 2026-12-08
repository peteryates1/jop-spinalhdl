#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# THE MICROCODE BUILD IS INCREMENTAL, AND THE BOARD FLOWS DEPEND ON ITS SOURCES
# (status item 201).
#
# Until item 201 every asm target was phony and rewrote its outputs on every
# call, so a board's `make all` (which lists `microcode`) re-dated the jump
# tables and the RTL stamp regenerated and refitted every time; `serial` and
# `flash-altera` each re-ran `simulation`, so `all` assembled it three times,
# concurrently under -j. And the other way round: the tables' rule in
# fpga/scala.mk had NO prerequisites, so an edit to jvm.asm left `make build`
# compiling the old microcode -- only the phony `microcode` ever rebuilt it.
#
# Checks, against a scratch OUT so the tree's build/microcode is untouched:
#   1. a second `make -C asm all` is up to date (`make -q`) and changes no
#      output's mtime;
#   2. touching a source WITHOUT changing it leaves every output's mtime alone
#      (outputs are replaced only when their content changes);
#   3. one `all` assembles each variant once;
#   4. every board flow's microcode tables depend on asm/src/jvm.asm, and its
#      `microcode` target reaches the assembler only through them.
#
# DISCIPLINE: assert make's own answers (`-q`, `-n`, `-p`) and file mtimes,
# never a timing or a log line someone might reword.
# PROVED RED 2026-12-08 against HEAD ae8ffd13: 1 (asm all not up to date, 18
# outputs re-dated), 2, 3 (simulation assembled 3 times) and 4 (scala.mk's
# table rule had no prerequisites; quartus.mk and vivado.mk's `microcode` ran
# `asm all` directly) all failed.
set -uo pipefail
cd "$(dirname "$0")/../.."
fail=0
bad() { echo "  FAIL $*"; fail=1; }

scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
OUT="$scratch/microcode"

make -s -C java/tools jopa >/dev/null 2>&1 || { echo "check-microcode-incremental: cannot build jopa.jar"; exit 1; }

snap() { (cd "$OUT" && find . -type f ! -name '.*' -printf '%p %T@\n' | sort); }

make -s -C asm all OUT="$OUT" >"$scratch/first.log" 2>&1 || { cat "$scratch/first.log"; echo "check-microcode-incremental: asm all failed"; exit 1; }
before=$(snap)
sleep 1.1

# 1. a second run is up to date and re-dates nothing
make -q -C asm all OUT="$OUT" >/dev/null 2>&1 || bad "asm all is not up to date right after a build (make -q)"
make -s -C asm all OUT="$OUT" >/dev/null 2>&1
after=$(snap)
changed=$(diff <(echo "$before") <(echo "$after") | command grep -c '^>')
[ "$changed" = 0 ] || bad "a second asm all re-dated $changed outputs"

# 2. an unchanged source, touched, re-dates no output
touch -d "@$(( $(date +%s) + 2 ))" asm/src/jvm.asm 2>/dev/null || touch asm/src/jvm.asm
make -s -C asm all OUT="$OUT" >/dev/null 2>&1
after2=$(snap)
changed=$(diff <(echo "$before") <(echo "$after2") | command grep -c '^>')
[ "$changed" = 0 ] || bad "touching jvm.asm without changing it re-dated $changed outputs"

# 3. one `all` assembles each variant once (from a clean OUT)
fresh="$scratch/fresh"
# (before item 201 the recipes called Jopa directly; since, assemble.sh)
n=$(make -n -C asm all OUT="$fresh" 2>/dev/null | command grep -cE "(jopa.jar -s|assemble.sh) $fresh/simulation( |$)")
[ "$n" = 1 ] || bad "one asm all assembles the simulation variant $n times"

# 4. the board flows: tables depend on the sources; `microcode` goes through them
for mk in quartus vivado; do
  db=$(make -p -n -f fpga/$mk.mk PROJECT_ROOT="$PWD" JOP_FPGA_DIR=fpga/ CFG=ep4cgx150Serial \
         CFG_DIR="$scratch/cfg" microcode 2>/dev/null)
  echo "$db" | command grep -E "^$PWD/build/microcode/simulation/JumpTableData.scala.*:.*asm/src/jvm.asm" >/dev/null ||
    bad "$mk.mk: the microcode tables do not depend on asm/src/jvm.asm"
  rule=$(echo "$db" | awk '/^microcode:/{p=1} p&&/^$/{exit} p')
  echo "$rule" | command grep -q "JumpTableData.scala" ||
    bad "$mk.mk: \`microcode\` does not depend on the tables"
  echo "$rule" | command grep -q "\$(MAKE) all\|make all" &&
    bad "$mk.mk: \`microcode\` runs the assembler itself instead of through the tables"
done

if [ $fail = 0 ]; then
  echo "  microcode build: incremental, one assembly per variant, and the board flows depend on its sources"
fi
exit $fail
