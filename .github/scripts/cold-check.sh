#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "never accept an exit status as
# evidence" and "verify against the artefact, not the build".
# PROVED RED 2026-12-09 (status item 113). On its first run, on a real
# defect: wukong-sdram-exerciser, `sdram-generate` had no microcode
# prerequisite and a cold clone failed to compile (fixed in the next commit).
# Then five scratch edits in one working tree, each reaching different flows,
# 9 of 12 red and each for its own edit (4m6s):
#   QuartusProject names `<pll>_x.v`, which no generator writes
#       -> ep4cgx150-sdram, cyc5000-sdram, max1000, ep4cgx150-sd-native:
#          stub "MISSING ../../../build/<cfg>/ip/<pll>_x.v (VERILOG_FILE)"
#   Board.constraintFiles names ddr2_pins_x.qsf
#       -> a-e115fb-ddr2 and its exerciser: stub "MISSING ... (source)"
#   wukong `jop-sdram-generate` without $(UCODE_SCALA)
#       -> wukong-sdr: the Java build's sbt cannot compile
#   the i9+ XDC rule writes $(GEN_XDC), board-relative, not its abspath (the
#       defect its comment records: the file lands two directories above the
#       repo) -> colorlight-db-i9plus: stub "MISSING ... (JOP_XDC)"
#   the i5's LpfGeneratorMain renamed -> colorlight-i5
# and the three flows no edit reached stayed ok. Separately, wukong-ddr3 with
# `ddr3-build` depending on ddr3-create-ip: red, "stale exception".
# PROVED RED 2026-12-10 for cyc5000-sdram-smp (status item 204): on its first
# run, on a real defect -- every multi-word CFG asked sbt for its directory
# while make parsed, before the microcode tables existed, so `make smp` on a
# fresh clone stopped with "BuildLayoutMain produced no directory" (fixed by
# fpga/scripts/build_layout_dir); then green (73 s), and red again with the
# `cyc5000Smp` preset renamed in JopTopVerilog, at the generator.
# If you change this check, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# COLD-CHECK: every primary board's flow, from a fresh clone, up to the vendor
# tool. Run as `make cold-check` from the repository root.
#
# WHY THIS EXISTS. Relocating generated output has two halves, the producer and
# every consumer, and missing the consumer is invisible in a warm tree because
# the artefact is already there. Five regressions on 2026-08-29/30 were this
# shape (the Makefile's comment lists them); each would have failed here in
# the minute it was introduced, rather than hours later in CI or in front of a
# newcomer.
#
# WHAT A FLOW IS. One board's build, run from a clone of HEAD plus the working
# tree's uncommitted changes, with the vendor tools replaced by
# cold-check-stub.sh: the flow runs every real step -- microcode, the Java
# image, RTL, PLL, constraints, project Tcl -- and then the recipe that hands
# them to Quartus, Vivado or yosys/nextpnr, whose stub checks that every file
# it would read exists and records that it was reached. No synthesis, fit or
# place-and-route; nothing reaches a cable.
#
#   board / flow                  stops at (the stubbed consumer)
#   ep4cgx150-sdram               quartus_sh -t setup_proj.tcl   (jop_sdram)
#   ep4cgx150-sd-native           quartus_sh, an exerciser (GEN_MAKES_PROJECT)
#   cyc5000-sdram                 quartus_sh
#   cyc5000-sdram-smp             quartus_sh, `make smp` (2 cores, big/little)
#   max1000                       quartus_sh
#   a-e115fb-ddr2                 quartus_sh -- NOT `make ip`, see below
#   a-e115fb-ddr2-exerciser       quartus_sh, an exerciser
#   wukong-ddr3                   vivado_build_nonproject.tcl (ddr3-build)
#   wukong-sdr                    vivado_build_nonproject.tcl (jop-sdram-build)
#   wukong-sdram-exerciser        vivado_build_nonproject.tcl (sdram-build)
#   colorlight-db-i9plus          vivado_build_nonproject.tcl (build)
#   alchitry-au                   create_mig.tcl, vivado_create_project.tcl
#   colorlight-i5                 yosys, then nextpnr-ecp5 (pnr)
#
# THE A-E115FB's DDR2 IP IS NOT REGENERATED. `make ip` runs qmegawiz from
# Quartus 18.1, which also needs an X display (DISPLAY=:10 here): a vendor-tool
# step like the fit, and like the Xilinx MIG on the other boards. cold-check
# needs neither tool, so it can run on any machine with a JDK and sbt. The
# stub accepts the generated project naming ip/ddr2_64bit/ddr2_64bit.qip; that
# the .sof depends on the rule making it is check-bitstream-prereqs.sh's job
# (status item 107).
#
# EACH FLOW ASSERTS ARTEFACTS, NOT EXIT CODES. `generate` SUCCEEDS when the
# .jop prerequisite is missing -- the file simply is not created -- so every
# flow names the files it must have produced, and its vendor step must appear
# in the stub's ledger: a recipe that stopped calling the tool would otherwise
# pass by doing nothing.
#
# ONE CLONE PER WORKER, and an empty build/ for every flow. sbt locks target/
# and build/microcode/ is shared, so two flows cannot share a tree at once;
# COLD_JOBS clones (default 3) take flows from a queue. Before each flow its
# clone's build/ is removed, so every flow starts with no microcode, no RTL,
# no Java image and no setup cache -- only the compiled sbt and Java tools
# carry over, which is what makes the second flow in a clone cost seconds
# rather than a full compile. A flow that forgets its microcode prerequisite
# therefore fails wherever it runs, not only when it happens to run first.
#
#   COLD_DIR=/path   where the clones and logs go (default /tmp/jop-cold-check)
#   COLD_JOBS=n      parallel clones (default 3)
#   COLD_FLOWS="a b" run only these flows (to re-prove one)
# ---------------------------------------------------------------------------
set -uo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
COLD_DIR=${COLD_DIR:-/tmp/jop-cold-check}
COLD_JOBS=${COLD_JOBS:-3}

# Longest first, so the queue ends evenly.
ALL_FLOWS=(ep4cgx150-sdram a-e115fb-ddr2 wukong-ddr3 colorlight-i5 wukong-sdr
           colorlight-db-i9plus cyc5000-sdram cyc5000-sdram-smp max1000 alchitry-au
           ep4cgx150-sd-native a-e115fb-ddr2-exerciser wukong-sdram-exerciser)
read -r -a FLOWS <<< "${COLD_FLOWS:-${ALL_FLOWS[*]}}"

# ---------------------------------------------------------------------------
# Helpers. A flow runs with W (its clone), LOG, LEDGER; it sets FAILED or
# appends to MISS.
# ---------------------------------------------------------------------------

# make in a board directory, the vendor tools stubbed. JOP_SETUP points the
# host's tool roots (setup/host.toml) at the stubs as well as PATH, so a flow
# that resolves Quartus or Vivado by version reaches the stub rather than the
# real tool. The outer make's flags are dropped: a jobserver or -s from
# `make cold-check` is not the flow's.
mk() {
  local dir=$1; shift
  echo "+ make -C fpga/$dir $*" >> "$LOG"
  ( cd "$W/fpga/$dir" && env -u MAKEFLAGS -u MFLAGS -u MAKELEVEL \
      PATH="$STUB:$PATH" JOP_SETUP="$W.setup" COLD_STUB_LEDGER="$LEDGER" \
      COLD_ALLOW_UNMADE="${ALLOW_UNMADE:-}" make "$@" ) >> "$LOG" 2>&1
  local rc=$?
  [ $rc -eq 0 ] || FAILED="${FAILED:+$FAILED; }make $* exited $rc"
}

# A make expression as the board Makefile evaluates it, with any variables
# the flow passes -- the .qsf path, an exerciser's CFG/REV/GEN_MAIN set. Only
# to PRINT: a goal added with --eval travels in MAKEFLAGS to every sub-make,
# where its rule becomes the default goal of the Java build's own sub-makes.
board_expr() {
  local dir=$1 expr=$2; shift 2
  ( cd "$W/fpga/$dir" && env -u MAKEFLAGS -u MFLAGS -u MAKELEVEL JOP_SETUP="$W.setup" \
      make -s --no-print-directory --eval "cold-check-print: ; @echo $expr" cold-check-print "$@" ) 2>> "$LOG"
}

# Each pattern (relative to the clone, globs allowed) must match a file.
need() {
  local p
  for p in "$@"; do compgen -G "$W/$p" > /dev/null || MISS="$MISS $p"; done
}

# The stub ledger must show the vendor step was reached.
reached() {
  command grep -Eq -- "$1" "$LEDGER" || MISS="$MISS (vendor step never reached: $1)"
}

# Every preset flow builds the microcode and the image console.mk downloads.
preset() {
  need build/microcode/serial/mem_rom.dat "build/$1/java/apps/Smallest/HelloWorld.jop"
}

# A Quartus flow: through `quartus_sh -t setup_proj.tcl`. The goal is the
# board's own $(QUARTUS_PRJ)/$(REV).qsf, and an exerciser passes the variable
# its own target re-enters make with.
quartus_flow() {
  local dir=$1 cfg=$2 rev=$3 var=${4:-} extra=() qsf
  if [ -n "$var" ]; then
    read -r -a extra <<< "$(board_expr "$dir" "\$($var)")"
    [ ${#extra[@]} -gt 0 ] || FAILED="the board defines no $var"
  fi
  qsf=$(board_expr "$dir" '$(QUARTUS_PRJ)/$(REV).qsf' "${extra[@]}")
  mk "$dir" "$qsf" "${extra[@]}"
  need "build/$cfg/rtl/*.v" "build/$cfg/quartus/$rev.sdc" "build/$cfg/quartus/setup_proj.tcl"
  reached "^quartus_sh -t .*/build/$cfg/quartus/setup_proj\.tcl "
}

# ---------------------------------------------------------------------------
# The flows. Each names the files its board's flow must produce; the stub
# checks what the vendor step would read.
# ---------------------------------------------------------------------------

# The primary board: SDR, so its project names Intel's SDRAM controller,
# which the .sof recipe fetches from Quartus 18.1 (deferred by the stub).
flow_ep4cgx150_sdram() {
  quartus_flow qmtech-ep4cgx150-sdram ep4cgx150Serial jop_sdram
  preset ep4cgx150Serial
  need "build/ep4cgx150Serial/ip/*pll*.v"
}

# A standalone exerciser: its Build main writes RTL, PLL, .sdc and project
# Tcl in one pass -- quartus.mk's GEN_MAKES_PROJECT=yes branch.
flow_ep4cgx150_sd_native() {
  quartus_flow qmtech-ep4cgx150-sdram sdNativeExerciser sd_native_exerciser SD_NATIVE
}

flow_cyc5000_sdram() {
  quartus_flow cyc5000-sdram cyc5000Serial jop_cyc5000
  preset cyc5000Serial
  need "build/cyc5000Serial/ip/*pll*.v"
}

# The 2-core build (status item 204), as `make smp` makes it: a two-word CFG,
# which quartus_flow's board-variable form would split, so it is passed whole.
# This reaches Quartus, not its fitter: it holds the wiring of the SMP flow,
# not whether two cores still FIT the 5CEBA2 -- only a real fit shows that.
flow_cyc5000_sdram_smp() {
  local args=("CFG=cyc5000Smp cores=2" REV=jop_smp_cyc5000) qsf
  qsf=$(board_expr cyc5000-sdram '$(QUARTUS_PRJ)/$(REV).qsf' "${args[@]}")
  mk cyc5000-sdram "$qsf" "${args[@]}"
  need "build/cyc5000Smp-cores2/rtl/*.v" "build/cyc5000Smp-cores2/quartus/jop_smp_cyc5000.sdc" \
       "build/cyc5000Smp-cores2/quartus/setup_proj.tcl" "build/cyc5000Smp-cores2/ip/*pll*.v"
  reached "^quartus_sh -t .*/build/cyc5000Smp-cores2/quartus/setup_proj\.tcl "
  preset cyc5000Smp-cores2
}

flow_max1000() {
  quartus_flow max1000 max1000Sdram jop_max1000
  preset max1000Sdram
  need "build/max1000Sdram/ip/*pll*.v"
}

# Quartus 18.1 (ALTMEMPHY). The DDR2 controller's .qip is deferred, as above;
# its pin script, ddr2_pins.qsf, is tracked and must exist.
flow_a_e115fb_ddr2() {
  quartus_flow a-e115fb-ddr2 ae115fbDdr2 jop_ddr2
  preset ae115fbDdr2
}

flow_a_e115fb_ddr2_exerciser() {
  quartus_flow a-e115fb-ddr2 ddr2Exerciser ddr2_exerciser EXERCISER_FLOW
}

# THE MIG HAS NO PRODUCER ON THIS PATH -- a declared gap, not a pass.
# `ddr3-build` hands Vivado build/ip/.../mig_7series_0.xci, and nothing it
# depends on makes it: `ddr3-create-ip` is a separate, manual target, so from
# a cold clone `make ddr3-build` stops at "IP not found". The Alchitry Au's
# `project` depends on its MIG file since item 107; the Wukong's does not.
# ALLOW_UNMADE lets the stub accept exactly that one file, and the flow
# fails if the stub no longer needed it: an exception that outlives its gap
# must be removed, not kept as a blind spot.
flow_wukong_ddr3() {
  local mig="$W/build/ip/qmtech-xc7a100t-wukong/mig_7series_0/mig_7series_0.xci"
  ALLOW_UNMADE=$mig mk qmtech-xc7a100t-wukong ddr3-build
  preset wukongDdr3
  need build/wukongDdr3/rtl/JopDdr3WukongTop.v build/wukongDdr3/vivado/wukong_ddr3_base.xdc \
       "build/wukongDdr3/ip/*.tcl"
  reached "^vivado vivado_build_nonproject\.tcl top=JopDdr3WukongTop "
  command grep -q "^allowed-unmade .*/mig_7series_0\.xci" "$LEDGER" \
    || MISS="$MISS (stale exception: ddr3-build now makes its MIG -- remove ALLOW_UNMADE)"
}

flow_wukong_sdr() {
  mk qmtech-xc7a100t-wukong jop-sdram-build
  preset wukongSdram
  need build/wukongSdram/rtl/JopSdramWukongTop.v build/wukongSdram/vivado/wukong_jop_sdram.xdc \
       "build/wukongSdram/ip/*.tcl"
  reached "^vivado vivado_build_nonproject\.tcl top=JopSdramWukongTop "
}

# A standalone top on the Vivado side: no preset, no image, its own main.
flow_wukong_sdram_exerciser() {
  mk qmtech-xc7a100t-wukong sdram-build
  need build/sdramExerciserWukong/rtl/SdramExerciserWukongTop.v "build/sdramExerciserWukong/ip/*.tcl"
  reached "^vivado vivado_build_nonproject\.tcl top=SdramExerciserWukongTop "
}

flow_colorlight_db_i9plus() {
  mk colorlight-db-i9plus build
  preset colorlightDbI9PlusSdram
  need build/colorlightDbI9PlusSdram/rtl/JopSdramI9PlusTop.v \
       build/colorlightDbI9PlusSdram/vivado/colorlight_db_i9plus_jop_sdram.xdc \
       "build/colorlightDbI9PlusSdram/ip/*.tcl"
  reached "^vivado vivado_build_nonproject\.tcl top=JopSdramI9PlusTop "
}

# `project` makes the MIG first (its file rule, item 107), so the stub sees
# create_mig.tcl in the ledger before the project names the .xci.
flow_alchitry_au() {
  mk alchitry-au project
  preset auSerial
  need build/auSerial/rtl/JopDdr3Top.v "build/auSerial/ip/*.tcl"
  reached "^vivado create_mig\.tcl "
  reached "^vivado vivado_create_project\.tcl top=JopDdr3Top "
}

# The open toolchain: yosys reads the RTL and the PLL, nextpnr the LPF.
flow_colorlight_i5() {
  mk colorlight-i5 pnr
  preset colorlightI5Sdram
  need build/colorlightI5Sdram/rtl/JopSdramI5Top.v build/colorlightI5Sdram/ip/pll_jop_i5.v \
       build/colorlightI5Sdram/nextpnr/JopSdramI5Top.lpf
  reached "^yosys top=JopSdramI5Top "
  reached "^nextpnr-ecp5 "
}

# ---------------------------------------------------------------------------
# Running them.
# ---------------------------------------------------------------------------
for f in "${FLOWS[@]}"; do
  declare -F "flow_${f//-/_}" > /dev/null || { echo "cold-check: no flow named '$f'" >&2; exit 2; }
done

rm -rf "$COLD_DIR" && mkdir -p "$COLD_DIR" || exit 2
start=$SECONDS

# TEST THE WORKING TREE, NOT JUST HEAD. `git clone` takes committed state
# only, so the first version of this silently tested the wrong thing -- an
# uncommitted fix looked broken and an uncommitted BREAKAGE looked fine, the
# opposite of what a pre-commit check is for.
git -C "$ROOT" diff --binary HEAD > "$COLD_DIR/uncommitted.diff"
if [ -s "$COLD_DIR/uncommitted.diff" ]; then
  echo "cold-check: $(git -C "$ROOT" log --oneline -1) + uncommitted changes"
else
  echo "cold-check: $(git -C "$ROOT" log --oneline -1)"
fi
# Untracked files are NOT carried over -- a new file nothing tracks will not
# exist in the clone, exactly as it would not for anyone else.
u=$(git -C "$ROOT" ls-files --others --exclude-standard | head -3)
if [ -n "$u" ]; then echo "  note: untracked files not included:"; echo "$u" | sed 's/^/    /'; fi

# The stubs: every vendor tool name, one script.
STUB=$COLD_DIR/stub/bin
mkdir -p "$STUB"
for t in quartus_sh quartus_map quartus_fit quartus_asm quartus_sta quartus_pgm \
         quartus_cpf qmegawiz vivado yosys nextpnr-ecp5 ecppack openFPGALoader; do
  ln -s "$ROOT/.github/scripts/cold-check-stub.sh" "$STUB/$t"
done
# Vivado through a settings script (the Au's run_vivado.sh sources one).
echo "export PATH=\"$STUB:\$PATH\"" > "$COLD_DIR/stub/settings64.sh"

jobs=$(( COLD_JOBS < ${#FLOWS[@]} ? COLD_JOBS : ${#FLOWS[@]} ))
echo "  ${#FLOWS[@]} flows, $jobs clones, in $COLD_DIR"

echo 0 > "$COLD_DIR/queue"
claim() {
  ( flock 9; n=$(< "$COLD_DIR/queue"); echo $((n + 1)) > "$COLD_DIR/queue"; echo "$n" ) 9> "$COLD_DIR/queue.lock"
}

# The host's tool roots, pointed at the stubs. Everything else in setup/ --
# the JDKs the Java build needs, the units -- is the clone's own.
make_setup() {
  cp -r "$W/setup" "$W.setup" || return 1
  python3 - "$W/setup/host.toml" "$W.setup/host.toml" "$COLD_DIR/stub" <<'PY' || return 1
import sys, tomllib
src, dst, stub = sys.argv[1:]
with open(src, "rb") as f:
    host = tomllib.load(f)
out = ["# cold-check: the vendor tools are stubs (.github/scripts/cold-check-stub.sh)"]
for tool, versions in host.items():
    out.append(f"[{tool}]")
    for v, path in versions.items():
        out.append(f'"{v}" = "{stub if tool in ("quartus", "vivado", "questa") else path}"')
open(dst, "w").write("\n".join(out) + "\n")
PY
}

run_flow() {
  local name=$1
  LOG=$COLD_DIR/$name.log LEDGER=$COLD_DIR/$name.ledger MISS="" FAILED=""
  rm -rf "$W/build"
  : > "$LOG"; : > "$LEDGER"
  echo "# clone: $W" >> "$LOG"
  local t0=$SECONDS
  "flow_${name//-/_}"
  local dt=$((SECONDS - t0))
  if [ -n "$FAILED" ]; then
    echo "FAILED ($FAILED) -- $LOG"
  elif [ -n "$MISS" ]; then
    echo "built, but MISSING:$MISS -- $LOG"
  else
    echo "ok (${dt}s)"
  fi > "$COLD_DIR/$name.result"
}

worker() {
  W=$COLD_DIR/clone$1
  local err=""
  if ! git clone -q "$ROOT" "$W" 2> "$W.err"; then err="git clone failed: $(cat "$W.err")"
  elif [ -s "$COLD_DIR/uncommitted.diff" ] && ! git -C "$W" apply --whitespace=nowarn "$COLD_DIR/uncommitted.diff" 2> "$W.err"; then
    err="the uncommitted changes do not apply: $(cat "$W.err")"
  elif ! make_setup 2> "$W.err"; then err="no stub setup: $(cat "$W.err")"
  fi
  local i
  while i=$(claim); [ "$i" -lt "${#FLOWS[@]}" ]; do
    if [ -n "$err" ]; then echo "FAILED ($err)" > "$COLD_DIR/${FLOWS[$i]}.result"
    else run_flow "${FLOWS[$i]}"; fi
  done
}

pids=()
trap 'kill "${pids[@]}" 2>/dev/null; exit 130' INT TERM
for ((j = 1; j <= jobs; j++)); do
  worker "$j" &
  pids+=($!)
done
wait "${pids[@]}"

fail=0
for f in "${FLOWS[@]}"; do
  r=$(cat "$COLD_DIR/$f.result" 2> /dev/null || echo "FAILED (no result)")
  printf '  %-26s %s\n' "$f" "$r"
  case "$r" in ok*) ;; *) fail=1 ;; esac
done
el=$((SECONDS - start))
if [ $fail -eq 0 ]; then echo "cold-check: clean ($((el / 60))m$((el % 60))s)"
else echo "cold-check: FAILURES above ($((el / 60))m$((el % 60))s)"; exit 1; fi
