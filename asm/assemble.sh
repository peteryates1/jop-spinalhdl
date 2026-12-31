#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# Assemble ONE microcode variant: assemble.sh <out dir> <jump-table object> [gcc flags...]
#
# Called by asm/Makefile, once per variant. It assembles into <out dir>/.tmp and
# then installs each output only if its CONTENT changed, so an unchanged
# microcode keeps its old timestamps and nothing downstream -- the jump tables
# sbt compiles, the RTL stamp, the fit -- is remade for it (status item 201).
# Before, every call rewrote every file, and a board's `make all` regenerated
# and refitted every time.
#
# On an error it removes the variant's outputs, as Jopa does for its own
# (status item 191): a failed assembly must not leave a previous ROM for sbt to
# compile.
set -uo pipefail
out=$1; table=$2; shift 2
src=jvm
jopa=../build/java/tools/jopa.jar
tmp="$out/.tmp"
rm -rf "$tmp" && mkdir -p "$tmp"

fail() {
  echo "assemble.sh: $*" >&2
  rm -rf "$tmp"
  rm -f "$out"/{$src.asm,$src.map,rom.mif,ram.mif,mem_rom.dat,mem_ram.dat,$table.scala}
  exit 1
}

gcc -x c -E -C -P -nostdinc "$@" src/$src.asm > "$tmp/$src.asm" || fail "the preprocessor failed"
# The same with line markers, for the map a debugger finds the source by (jvm.map).
gcc -x c -E -nostdinc "$@" src/$src.asm > "$tmp/lines" || fail "the preprocessor failed"
java -jar $jopa -s "$tmp" -d "$tmp" -n "$table" -l "$tmp/lines" $src.asm || fail "Jopa refused the source"
rm "$tmp/lines"
python3 make_ram_mif.py "$tmp/mem_ram.dat" "$tmp/ram.mif" || fail "make_ram_mif.py failed"

for f in "$tmp"/*; do
  dst="$out/$(basename "$f")"
  cmp -s "$f" "$dst" || mv -f "$f" "$dst"
done
rm -rf "$tmp"
