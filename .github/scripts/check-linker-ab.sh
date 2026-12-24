#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact, not the build".
# PROVED RED 2026-12-23 against cfea68b2 (status item 213, stage 1), on its
#   first 24 inputs, after a clean run (all identical, each repeatable under
#   -XX:hashCode=2): (a) JopWriter writing the <clinit> table's count one too
#   high -- all 24 inputs DIFF, in the .jop alone ("18," against "19,");
#   (b) JopClassInfo writing " -instsize" for " -instSize" -- all 24 DIFF, in
#   .link.txt alone, so the side files are compared and not just the image.
#   Also checked: the reference link of DoAll and HelloWorld is byte-identical
#   to the images `make -C java/apps/...` builds, so this links as the build does.
# PROVED RED 2026-12-24 for HASH_ONLY=1 (status item 179): with the inliner
#   on by default and 35d027c0's MethodCode.getLineNumberEntry (the first of a
#   HashSet's line entries), ONLY=DoAll reported DoAll NONDETERMINISTIC under
#   -XX:hashCode=2 -- the line tables of Float, Integer, Short and BigDecimal,
#   and DoAll.jop.txt; all 31 inputs did without ONLY. Green with the fix.
# PROVED RED 2026-12-24 for the three rows added then (GcStressTest,
#   NCoreHelloWorld, JbeBench's DoApp): against e1e112d1, "FAIL ep4cgx150Serial
#   JbeBench: the e1e112d1 linker failed" -- PreLinker threw on DoApp ("Line
#   number entry not in the method's list"), which the 31 rows before them
#   never linked.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# A/B LINKER CHECK (status item 213). Links the same class files with two
# linkers and compares everything they write, byte for byte:
#   A, the reference: jopizer.jar built from <rev> (default HEAD), extracted
#      with `git archive` -- never `git stash`, and the working tree is not
#      touched;
#   B, the candidate: jopizer.jar built from the working tree.
# It is for a linker change that must not change any image: item 213's BCEL 6
# port and its deprecation cleanup, or a later refactor.
#
# B links every input twice, the second time with every identity hash 1
# (-XX:hashCode=2). If those two differ, the linker's output is not a function
# of its input alone and A against B proves nothing; that is reported apart.
#
# THE INPUTS are the apps CI links, in the configurations CI links them in,
# and the ones the docs build outside CI: the network and FAT32 libraries,
# Smallest, two benchmarks (the table below; keep it in step with ci.yml and
# the docs). `make -C java test-apps`, the README walk-through's step 3, is
# among them: GcStressTest, NCoreHelloWorld and JbeBench's DoApp were
# missing until 2026-12-24, when the inliner crashed PreLinker on DoApp
# alone (status item 179). Each is compiled once by its
# own Makefile's `classes` target, copied, and linked by each linker from the
# same absolute paths and working directory, so nothing differs by where it
# was written. Compared: PreLinker's whole output directory, and the .jop with
# JOPizer's side files and anything else either writes. Not compared: their
# console logs.
#
# Usage: check-linker-ab.sh [<rev>]
#   Outputs land in build/linker-ab/; an input's are kept only if it differs,
#   or always with KEEP=1. Takes about seven minutes.
#   ONLY=<extended regex> links only the inputs whose table line matches.
#   HASH_ONLY=1 builds no reference linker and checks only that the working
#   tree's linker repeats itself under -XX:hashCode=2. CI runs it on DoAll
#   (status item 179): the inliner's line numbers depended on hashing, and
#   check-clinit-order, which links only JOPizer, could not see it.
#   A <rev> before item 213's stage 4 cannot be a reference: the inputs are
#   compiled at -target 8 now, and that linker refused class-file version 52,
#   so every input fails at its reference link.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
root=$PWD

rev=${1:-HEAD}
sha=$(git rev-parse --verify -q "$rev^{commit}") ||
  { echo "check-linker-ab: no such revision: $rev"; exit 2; }
short=$(git rev-parse --short "$sha")

# config (JOP_PRESET) | app directory | APP_NAME (blank: the Makefile's own) |
#   one more make argument, if any
# DhcpTest links in ep4cgx150DbFull, beside NetTest and HttpServer, not in the
# colorlightDbI5Eth its docs build it for: docs/measurement-presets.md lists
# that preset as driven by hand, and naming it here would make it a flow's
# (PresetSelectionTest). For the linker the preset only supplies Const.
inputs='ep4cgx150Serial|JvmTests|DoAll
ep4cgx150Serial|JvmTests|DeepAll
ep4cgx150Serial|JvmTests|ThreadAll
ep4cgx150Serial|JvmTests|SpOvWrap
ep4cgx150Serial|JvmTests|SpOvTwice
ep4cgx150Serial stack=2048|JvmTests|DeepAll
wukongDdr3|JvmTests|SpOvAll
ep4cgx150Serial|SmpGcTest|
ep4cgx150Serial|InterruptTest|
ep4cgx150Serial|SmpCacheTest|
ep4cgx150Serial|Small|HelloWorld
ep4cgx150Serial|Small|GenBarrierTest
ep4cgx150Serial|Small|GcTenureDrift
ep4cgx150Serial|Small|GcTenureDriftRtl
ep4cgx150Serial|Small|TimerIntTest
ep4cgx150Serial|Small|StackLimitTest
ep4cgx150Serial|Small|ExcIntTest
ep4cgx150Serial|Small|ArrayCastTest
ep4cgx150Serial|Small|IntHandlerGcTest
ep4cgx150Serial|Small|CardMarkTest
ep4cgx150Serial|Small|SmpMajorStop
ep4cgx150Serial|Small|SmpArrayCopy
ep4cgx150Serial|Small|SmpLockTest
ep4cgx150Serial|Small|LockTableFull
ep4cgx150Serial|Small|ZeroBench
ep4cgx150Serial|Small|GcPauseTest
ep4cgx150Serial|Smallest|
ep4cgx150Serial|Small|GcStressTest
ep4cgx150Serial|Small|NCoreHelloWorld
ep4cgx150Serial|JbeBench|
colorlightDbI9PlusSdram|JbeBench|LoopKfl
ep4cgx150DbFull|Small|NetTest|EXTRA_SRC=../../net/src
ep4cgx150DbFull|Small|DhcpTest|EXTRA_SRC=../../net/src
ep4cgx150DbFull|Small|HttpServer|EXTRA_SRC=../../net/src ../../fat32/src'

if [ -n "${ONLY:-}" ]; then
  inputs=$(command grep -E -- "$ONLY" <<<"$inputs") ||
    { echo "check-linker-ab: ONLY='$ONLY' matches no input"; exit 2; }
fi
hash_only=${HASH_ONLY:-0}

OUT=$root/build/linker-ab
rm -rf "$OUT"
mkdir -p "$OUT"
S=$(mktemp -d "${TMPDIR:-/tmp}/linker-ab.XXXXXX")
trap 'rm -rf "$S"' EXIT
W=$S/work   # the one place every link runs, for both linkers

die() { echo "check-linker-ab: $*"; exit 2; }
mk() { make -s --no-print-directory "$@"; }
# A make variable as the given Makefile computes it.
mkvar() {  # mkvar <dir> <expression> [make arguments...]
  local d=$1 e=$2; shift 2
  mk -C "$d" "$@" --eval "linker-ab-print: ; @echo $e" linker-ab-print
}

# 1. The configurations: Const.java and jop-linker.properties for each.
configs=$(cut -d'|' -f1 <<<"$inputs" | sort -u)
while read -r cfg; do
  mk -C java JOP_PRESET="$cfg" tools runtime >"$S/config.log" 2>&1 ||
    { tail -n 20 "$S/config.log"; die "cannot build the configuration '$cfg'"; }
done <<<"$configs"
gen=$(mkvar java '$(abspath $(GEN_SRC))' JOP_PRESET=ep4cgx150Serial)
[ -f "$gen/com/jopdesign/sys/Const.java" ] || die "no Const.java in $gen"

# 2. The two linkers, built the same way, against the same Const.java.
build_jar() {  # build_jar <tree> <out dir> -> prints the classpath to run it with
  local t=$1 o=$2 lib
  mk -C "$t/java/tools" jopizer COMMON_TOOLS_OUT="$o" JOPIZER_JAR="$o/jopizer.jar" \
    GEN_SRC="$gen" >"$o.log" 2>&1 || { tail -n 20 "$o.log" >&2; return 1; }
  lib=$(mkvar "$t/java/tools" '$(abspath $(subst :, ,$(LIB_CP)))' | tr ' ' ':')
  [ -n "$lib" ] || return 1
  echo "$o/jopizer.jar:$lib"
}
if [ "$hash_only" != 1 ]; then
  mkdir -p "$S/ref-src"
  git archive "$sha" java/tools java/lib java/runtime | tar -x -C "$S/ref-src" ||
    die "cannot extract java/ at $short"
  ref_cp=$(build_jar "$S/ref-src" "$S/ref-jar") || die "cannot build the linker at $short"
fi
cand_cp=$(build_jar "$root" "$S/cand-jar") || die "cannot build the working tree's linker"

# 3. Each input: compile, then link with each linker in $W.
link() {  # link <classpath> <result dir> [JVM options...]
  local cp=$1 res=$2; shift 2
  rm -rf "$W/run" && mkdir -p "$W/run" || return 1
  ( cd "$W/run" &&
    java "$@" $flag -classpath "$cp" com.jopdesign.build.PreLinker \
      -c "$W/in" -o "$W/run/pp" "$pkg/$name" >"$W/run/prelinker.log" 2>&1 &&
    java "$@" -Dmgci=false $flag -classpath "$cp" com.jopdesign.build.JOPizer \
      -cp "$W/run/pp/$ppsub" -o "$W/run/$name.jop" "$pkg.$name" >"$W/run/jopizer.log" 2>&1 )
  local rc=$?
  mkdir -p "$res" && mv "$W/run" "$res/out"
  return $rc
}
same() { diff -rq -x '*.log' "$1/out" "$2/out" >"$3" 2>&1; }
report() {  # report <diff -rq output> <result dir>: the files, then the first lines that differ
  local f a b
  sed "s#$2/##g" "$1" | sed 's/^/         /' | head -n 6
  f=$(sed -n 's/^Files \(.*\) and \(.*\) differ$/\1|\2/p' "$1" | head -n 1)
  [ -n "$f" ] || return 0
  a=${f%%|*} b=${f#*|}
  file -b "$a" | command grep -q text || return 0
  diff "$a" "$b" | head -n 6 | sed 's/^/           /'
}

fail=0 nondet=0 n=0 files=0
while IFS='|' read -r cfg dir app extra; do
  n=$((n + 1))
  args=(JOP_PRESET="$cfg")
  [ -n "$app" ] && args+=(APP_NAME="$app")
  [ -n "$extra" ] && args+=("$extra")
  label="$cfg $dir${app:+ $app}"
  tag=$(printf '%02d-%s-%s' "$n" "$dir" "${app:-default}")$( [ "$cfg" = ep4cgx150Serial ] || echo "-${cfg// /_}")
  mk -C "java/apps/$dir" "${args[@]}" classes >"$S/classes.log" 2>&1 ||
    { tail -n 20 "$S/classes.log"; die "cannot compile $label"; }
  IFS='|' read -r classes ppdir ppcls pkg name flag < <(mkvar "java/apps/$dir" \
    '"$(abspath $(CLASSES_DIR))|$(abspath $(PP_DIR))|$(abspath $(PP_CLASSES_DIR))|$(APP_PKG)|$(APP_NAME)|$(LINKER_FLAG)"' \
    "${args[@]}")
  ppsub=${ppcls#"$ppdir"/}
  [ -d "$classes" ] && [ -n "$name" ] && [ "$ppsub" != "$ppcls" ] ||
    die "cannot read $label's paths from its Makefile"
  rm -rf "$W/in" && mkdir -p "$W" && cp -a "$classes" "$W/in" || die "cannot copy $label's classes"

  r=$OUT/$tag
  ok=1
  if [ "$hash_only" != 1 ]; then
    link "$ref_cp" "$r/ref" || { echo "  FAIL $label: the $short linker failed (log in $r/ref)"; ok=0; }
  fi
  link "$cand_cp" "$r/cand" || { echo "  FAIL $label: the working tree's linker failed (log in $r/cand)"; ok=0; }
  link "$cand_cp" "$r/hash" -XX:+UnlockExperimentalVMOptions -XX:hashCode=2 ||
    { echo "  FAIL $label: the working tree's linker failed under -XX:hashCode=2"; ok=0; }
  if [ "$ok" -eq 1 ]; then
    k=$(find "$r/cand/out" -type f ! -name '*.log' | wc -l)
    [ -f "$r/cand/out/$name.jop" ] && [ "$k" -ge 5 ] ||
      { echo "  FAIL $label: only $k output files, no $name.jop"; ok=0; }
  fi
  if [ "$ok" -eq 1 ] && ! same "$r/cand" "$r/hash" "$r/hash.diff"; then
    echo "  NONDETERMINISTIC $label: the working tree's linker gives other output under -XX:hashCode=2:"
    report "$r/hash.diff" "$r"
    ok=0 nondet=1
  fi
  if [ "$ok" -eq 1 ] && [ "$hash_only" != 1 ] && ! same "$r/ref" "$r/cand" "$r/ab.diff"; then
    echo "  DIFF $label: $(wc -l <"$r/ab.diff") of $k files differ from $short's:"
    report "$r/ab.diff" "$r"
    ok=0
  fi
  if [ "$ok" -eq 1 ]; then
    files=$((files + k))
    if [ "$hash_only" = 1 ]; then echo "  ok   $label: $k files repeat under -XX:hashCode=2"
    else echo "  ok   $label: $k files identical"; fi
    [ "${KEEP:-0}" = 1 ] || rm -rf "$r"
  else
    fail=1
  fi
done <<<"$inputs"

dirty=$(git status --porcelain -- java/tools java/lib | wc -l)
if [ "$dirty" -eq 0 ]; then what="the working tree (no changes under java/tools or java/lib)"
else what="the working tree ($dirty changed paths under java/tools and java/lib)"; fi
if [ "$nondet" -ne 0 ]; then
  echo "check-linker-ab: FAIL -- the linker's output depends on identity hashing, so"
  echo "       A against B proves nothing until that is fixed (status item 142's class)."
  exit 1
fi
if [ "$fail" -ne 0 ]; then
  echo "check-linker-ab: FAIL -- $what links differently from $short; outputs in $OUT"
  exit 1
fi
rmdir "$OUT" 2>/dev/null
if [ "$hash_only" = 1 ]; then
  echo "check-linker-ab: OK -- $n inputs, $files files, each repeatable under -XX:hashCode=2 with the working tree's linker"
  exit 0
fi
echo "check-linker-ab: OK -- $n inputs, $files files, identical from $short's linker and $what; each repeatable under -XX:hashCode=2"
