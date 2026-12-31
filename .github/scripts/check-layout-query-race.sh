#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-24 against e847990d (status item 215), run in a copy of
#   its java/, fpga/scripts/ and .github/scripts/ with this guard added: 19
#   checks failed, the same 19 in each of 10 runs. java/config.mk with two
#   presets: in `after` the layoutRaceA query read build/layoutRaceB-8; in
#   `between` it stopped with the 2026-12-24 message, "wrote no directory for
#   preset"; in `failed` it named build/.buildlayout.log, which held query B's
#   run alone. With one preset asked twice, `between` and `failed` failed the
#   same way. build_layout_dir's answers were already its own and passed; a
#   failed call named no log, and the shared build/.buildlayout-dir.log held
#   B's run alone. Then red on the fix with each of five scratch edits,
#   failed checks in brackets: a file per PRESET (3: the one-preset races;
#   the two-preset ones pass), no cleanup in config.mk (6, "left behind"),
#   its error naming the shared log (4), JOP_CFG_DIR set in Make so that no
#   query ran (6, "never reached sbt"), and no cleanup in build_layout_dir
#   (6). Green on the fix: 12 of 12 races in each of 20 runs, 1.7 s a run.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: two build-directory queries at once each read their own
# answer, and a failed one names a log holding its own run (status item 215).
#
# Every Java build asks jop.generate.BuildLayoutMain for its build directory
# while make parses java/config.mk, and the board flows ask through
# fpga/scripts/build_layout_dir for a multi-word CFG. config.mk did
#   rm -f build/.buildlayout.dir; sbt ... --out build/.buildlayout.dir
#   cat build/.buildlayout.dir                      (log: build/.buildlayout.log)
# with one answer file and one log per TREE. On 2026-12-24 a Wukong and an
# A-E115FB app build ran at once: the A-E115FB's query removed the file
# between the Wukong's sbt and its cat, the Wukong build stopped ("wrote no
# directory for preset"), and the log it named held the A-E115FB's run. Had
# the A-E115FB's sbt written its answer before that cat, the Wukong build
# would have read the A-E115FB's directory and compiled against that preset's
# Const.java. build_layout_dir's answer was its own
# (mktemp, item 204), but every call truncated one shared log.
#
# THE RACE IS MADE CERTAIN, not likely. sbt is a stub, first on PATH, that
# plays BuildLayoutMain: it writes build/<preset words joined by -> to its
# --out file and logs one line naming its query. Barrier files fix the order
# of the two queries' steps, and B starts only once A's stub has acted:
#   after    A reads its answer after B's query has written its own
#            (one shared file: A reads B's directory)
#   between  A reads after B's query has started and before it writes
#            (one shared file: A reads nothing -- the 2026-12-24 failure)
#   failed   A's query fails while B's runs
#            (one shared log: A's error names a log holding B's run)
# A must get its own directory (failed: a log holding its own run), B its
# own, and a query that succeeded must leave nothing behind in build/. Each
# order runs for two presets, one of two words as `wukongSmp cores=4` is, and for
# one preset asked twice: a file per PRESET still fails the second.
#
# BOTH QUERIES. config.mk runs through the real java/Makefile with
# PROJECT_ROOT pointed at a scratch root, so nothing is written in this tree;
# build_layout_dir runs from a copy in that root, beside placeholder microcode
# tables so that it assembles nothing. No sbt, JDK or network. A query that
# never reached the stub fails the check: it cannot pass by not running. Each
# query reads /dev/null and has 60 s, so a broken one cannot hang the guard.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
REPO=$PWD

nfail=0
flunk() {
  echo "  FAIL  $1"
  [ -n "${2:-}" ] && sed 's/^/          /' <<<"$2" | tail -n 4
  nfail=$((nfail + 1))
}

T=$(mktemp -d "${TMPDIR:-/tmp}/layout-query-guard.XXXXXX") || exit 2
trap 'rm -rf "$T"' EXIT
R=$T/root     # the scratch project root
S=$T/sync     # barrier files, and each query's output
mkdir -p "$T/bin" "$R/fpga/scripts"
cp fpga/scripts/build_layout_dir "$R/fpga/scripts/"
# one_sbt has sbt calls take turns where there is flock, and then two queries never meet in it. On a
# system without they do, and that is what is staged here.
printf '#!/bin/sh\ncd "$(dirname "$0")/../.." && exec sbt "$@"\n' > "$R/fpga/scripts/one_sbt"
chmod +x "$R/fpga/scripts/one_sbt"
for t in simulation/JumpTableData serial/SerialJumpTableData flash/FlashJumpTableData; do
  mkdir -p "$R/build/microcode/${t%/*}"
  touch "$R/build/microcode/$t.scala"
done

# Not real presets, so that PresetSelectionTest, which reads this file, sees
# none.
P1=layoutRaceA;     D1=build/layoutRaceA
P2="layoutRaceB 8"; D2=build/layoutRaceB-8

cat > "$T/bin/sbt" <<'EOF'
#!/usr/bin/env bash
# sbt, playing `runMain jop.generate.BuildLayoutMain <preset...> --out <file>`
# for check-layout-query-race.sh. Its stdout is the query's log.
S=${LAYOUT_RACE_SYNC:?}; role=${LAYOUT_RACE_ROLE:?}; mode=${LAYOUT_RACE_MODE:?}
echo "$role" >> "$S/calls"
q=""
for a in "$@"; do
  case "$a" in "runMain jop.generate.BuildLayoutMain "*) q=$a ;; esac
done
[ -n "$q" ] || { echo "stub sbt: not a layout query: $*"; exit 97; }
read -r -a w <<< "$q"
words=(); out=""; i=2
while [ "$i" -lt "${#w[@]}" ]; do
  if [ "${w[$i]}" = --out ]; then out=${w[$((i + 1))]:-}; i=$((i + 2)); continue; fi
  words+=("${w[$i]}"); i=$((i + 1))
done
[ -n "$out" ] || { echo "stub sbt: no --out in: $q"; exit 97; }
echo "stub sbt: BuildLayoutMain ${words[*]} (query $role)"
wait_for() {
  local n=0
  until [ -e "$S/$1" ]; do
    n=$((n + 1))
    [ "$n" -gt 600 ] && { echo "stub sbt: query $role waited 30 s for $1"; exit 98; }
    sleep 0.05
  done
}
answer() { mkdir -p "$(dirname "$out")" && (IFS=-; echo "build/${words[*]}") > "$out"; }
case "$mode/$role" in
  after/A)   answer; touch "$S/A.acted"; wait_for B.answered ;;
  after/B)   answer; touch "$S/B.answered" ;;
  between/A) answer; touch "$S/A.acted"; wait_for B.started ;;
  between/B) touch "$S/B.started"; wait_for release; answer ;;
  failed/A)  touch "$S/A.acted"; wait_for B.started; exit 1 ;;
  failed/B)  touch "$S/B.started"; wait_for release; answer ;;
  *) echo "stub sbt: no step for $mode/$role"; exit 97 ;;
esac
EOF
chmod +x "$T/bin/sbt"

# One query of $RUN for a preset, as its callers run it: config.mk through
# java/Makefile, printing the JOP_CFG_DIR it settled on; build_layout_dir
# with the preset split into words, as make splits $(CFG).
query_cmd() {  # query_cmd <preset>: sets CMD
  if [ "$RUN" = java/config.mk ]; then
    CMD=(env -u JOP_CFG_DIR -u MAKEFLAGS -u MFLAGS -u MAKELEVEL
         make -s --no-print-directory -C "$REPO/java" PROJECT_ROOT="$R" JOP_PRESET="$1"
         --eval '.jop-layout-probe: ; @echo "JOP_CFG_DIR=$(JOP_CFG_DIR)"' .jop-layout-probe)
  else
    local words
    read -r -a words <<< "$1"
    CMD=("$R/fpga/scripts/build_layout_dir" "${words[@]}")
  fi
}
answer_of() {  # answer_of <role>: the directory the query read, as build/<name>
  if [ "$RUN" = java/config.mk ]; then
    sed -n 's/^JOP_CFG_DIR=//p' "$S/$1.out"
  else
    sed -n 's|^\(..*\)$|build/\1|p' "$S/$1.out"
  fi
}
named_log() {  # named_log <role>: the log the query's error names
  sed -n 's/.* -- see \(.*\)$/\1/p' "$S/$1.err" | sed 's/\.  Stop\.$//' | tail -n 1
}

start() {  # start <role> <preset>: one query in the background
  local CMD
  query_cmd "$2"
  (
    export PATH="$T/bin:$PATH" LAYOUT_RACE_SYNC="$S" LAYOUT_RACE_ROLE="$1" LAYOUT_RACE_MODE="$MODE"
    timeout -k 5 60 "${CMD[@]}" < /dev/null > "$S/$1.out" 2> "$S/$1.err"
    echo $? > "$S/$1.rc"
  ) &
}
wait_either() {  # wait_either <file> <file>: up to 30 s for either to exist
  local n=0
  until [ -e "$1" ] || [ -e "$2" ]; do
    n=$((n + 1)); [ "$n" -gt 600 ] && return 1
    sleep 0.05
  done
}

scenario() {  # scenario <java/config.mk|build_layout_dir> <two|one> <mode>
  RUN=$1 MODE=$3
  local pA=$P1 dA=$D1 pB=$P2 dB=$D2 what pa pb a b log="" e left="" r calls before=$nfail
  what="$RUN, two presets, $MODE"
  [ "$2" = one ] && { pB=$P1; dB=$D1; what="$RUN, one preset twice, $MODE"; }
  rm -rf "$S" "$R"/build/.buildlayout*
  mkdir -p "$S"
  start A "$pA"; pa=$!
  if ! wait_either "$S/A.acted" "$S/A.rc" || [ ! -e "$S/A.acted" ]; then
    wait "$pa"
    flunk "$what: query A never reached sbt" "$(cat "$S/A.err" "$S/A.out" 2>/dev/null)"
    return
  fi
  start B "$pB"; pb=$!
  wait "$pa"
  touch "$S/release"
  wait "$pb"

  for r in A B; do
    calls=$(command grep -c "^$r\$" "$S/calls" 2>/dev/null)
    [ "${calls:-0}" -ge 1 ] || flunk "$what: query $r never reached sbt" "$(cat "$S/$r.err")"
  done
  a=$(answer_of A); b=$(answer_of B)
  if [ "$MODE" = failed ]; then
    log=$(named_log A)
    if [ -n "$a" ]; then
      flunk "$what: A's query failed, and A read '$a' as its directory"
    elif [ -z "$log" ]; then
      flunk "$what: A's query failed, and its error names no log" "$(cat "$S/A.err")"
    elif [ ! -f "$log" ]; then
      flunk "$what: A's error names $log, which does not exist" "$(cat "$S/A.err")"
    elif ! command grep -q '(query A)' "$log" || command grep -q '(query B)' "$log"; then
      flunk "$what: A's error names a log that does not hold A's run alone" "$(cat "$log")"
    fi
  elif [ "$a" != "$dA" ]; then
    flunk "$what: A read '${a:-nothing}', not $dA" "$(cat "$S/A.err")"
  fi
  [ "$b" = "$dB" ] || flunk "$what: B read '${b:-nothing}', not $dB" "$(cat "$S/B.err")"
  # A query that succeeded leaves nothing; a failed one keeps only its log.
  for e in "$R"/build/.buildlayout*; do
    [ -e "$e" ] || continue
    [ -n "$log" ] && { [ "$log" = "$e" ] || [ "${log#"$e"/}" != "$log" ]; } && continue
    left="$left ${e#"$R"/}"
  done
  [ -z "$left" ] || flunk "$what: left behind in build/:$left"

  if [ "$nfail" -eq "$before" ]; then
    if [ "$MODE" = failed ]; then
      echo "  ok    $what: A's error names a log of A's run alone, B read $dB"
    else
      echo "  ok    $what: A read $dA, B read $dB, nothing left in build/"
    fi
  fi
}

n=0
for run in java/config.mk build_layout_dir; do
  for presets in two one; do
    for mode in after between failed; do
      scenario "$run" "$presets" "$mode"
      n=$((n + 1))
    done
  done
done

if [ "$nfail" -ne 0 ]; then
  echo "check-layout-query-race: FAIL -- $nfail check(s) failed. Two build-directory queries"
  echo "       at once must each read their own answer, and a failed one must name"
  echo "       its own log (status item 215): one answer file and one log per query."
  exit 1
fi
echo "check-layout-query-race: OK -- $n races, java/config.mk's and build_layout_dir's queries each read their own answer and name their own log"
