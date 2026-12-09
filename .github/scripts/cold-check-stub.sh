#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact, not the build".
# PROVED RED 2026-12-09 through cold-check.sh (status item 113), which is what
# runs it: QuartusProject made to name `<pll>_x.v`, which no generator writes
# -- the quartus_sh stub named it MISSING on four flows; the A-E115FB's pin
# script renamed -- MISSING `source`; the i9+ XDC written board-relative --
# the vivado stub, MISSING JOP_XDC; the Wukong DDR3 MIG made by the flow --
# "stale exception". All reverted, clean. See cold-check.sh's header.
# If you change this stub, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# THE VENDOR TOOLS, AS COLD-CHECK SEES THEM. One script, called by the name of
# the tool it stands in for (cold-check.sh links each name to it).
#
# cold-check runs every board flow up to and INCLUDING the recipe that hands
# files to the vendor tool -- `quartus_sh -t setup_proj.tcl`, Vivado's
# create-project or non-project script, yosys and nextpnr -- because that
# recipe is the CONSUMER, and missing the consumer is the whole class
# cold-check exists for: a file moved, its generator updated, and the step that
# reads it left pointing at the old place. In a warm tree the old file is still
# there and everything works.
#
# So no tool runs. Each stub reads what the real tool would have been told to
# read and checks that it EXISTS, then records the call in $COLD_STUB_LEDGER,
# which cold-check reads back to prove the vendor step was reached at all. No
# synthesis, no fit, no place and route, no programming: every other tool name
# refuses outright.
#
# DEFERRED INPUTS -- files a vendor tool itself makes, at a step cold-check
# cannot run without that tool:
#   build/vendor-ip/...      Intel's SDRAM controller, copied from Quartus 18.1
#                            by the .sof recipe (quartus.mk, altera-sdram-ip)
#   .../ip/ddr2_64bit/...    the A-E115FB DDR2 controller, qmegawiz (`make ip`)
#   build/ip/...             a Xilinx MIG, made by Vivado's create_mig.tcl --
#                            accepted only when this same flow ran that step
#                            (it is in the ledger) or the flow declares the gap
#                            in COLD_ALLOW_UNMADE
# Their producers' presence on the build graph is check-bitstream-prereqs.sh's
# job (status item 107); this stub only refuses to call them missing.
# ---------------------------------------------------------------------------
set -uo pipefail

tool=$(basename "$0")
ledger=${COLD_STUB_LEDGER:-/dev/null}
bad=0
checked=0

say()  { echo "cold-check stub [$tool]: $*" >&2; }
miss() { say "MISSING $1${2:+ ($2)}"; bad=1; }

# One file the tool would read. $1 = path (relative to the cwd, as the tool
# would resolve it), $2 = what it is.
need_file() {
  local f=$1 what=$2
  checked=$((checked + 1))
  [ -e "$f" ] && return 0
  case "$f" in
    */build/vendor-ip/*|*/ip/ddr2_64bit/*)
      say "deferred $what $f (a Quartus step makes it at fit time)"; return 0 ;;
    */build/ip/*)
      if command grep -q 'create_mig\.tcl' "$ledger" 2>/dev/null; then
        say "deferred $what $f (this flow ran create_mig.tcl)"; return 0
      fi
      for a in ${COLD_ALLOW_UNMADE:-}; do
        if [ "$f" -ef "$a" ] || [ "$(realpath -m "$f")" = "$(realpath -m "$a")" ]; then
          say "ALLOWED-UNMADE $what $f (declared by the flow)"
          echo "allowed-unmade $(realpath -m "$f")" >> "$ledger"
          return 0
        fi
      done
      miss "$f" "$what -- vendor IP that no step of this flow makes" ;;
    *) miss "$f" "$what" ;;
  esac
}

# The top must be a module of the RTL handed over: the entity name is derived
# from the configuration (JopSdramTop vs JopSmpSdramTop), so a flow can name a
# top its own generator no longer emits.
need_top() {
  local top=$1; shift
  [ -n "$top" ] || { miss "(no top-level entity named)"; return; }
  local f
  for f in "$@"; do
    [ -f "$f" ] && command grep -Eq "^[[:space:]]*module[[:space:]]+$top\b" "$f" && return 0
  done
  miss "module $top" "the named top is defined in none of: $*"
}

case "$tool" in

# --- Quartus: the project is created from the generated Tcl ---------------
quartus_sh)
  [ "${1:-}" = "-t" ] || { say "refusing: only 'quartus_sh -t <tcl>' is stubbed, got: $*"; exit 1; }
  tcl=$2
  [ -f "$tcl" ] || { miss "$tcl" "project Tcl"; exit 1; }
  hdl=()
  while read -r kind path; do
    path=${path%\"}; path=${path#\"}
    case "$kind" in
      VERILOG_FILE|SYSTEMVERILOG_FILE|VHDL_FILE) need_file "$path" "$kind"; hdl+=("$path") ;;
      SEARCH_PATH) [ -d "$path" ] || miss "$path" "SEARCH_PATH directory"; checked=$((checked + 1)) ;;
      *) need_file "$path" "$kind" ;;
    esac
  done < <(awk '
    $1 == "set_global_assignment" && $2 == "-name" &&
      $3 ~ /^(VERILOG_FILE|SYSTEMVERILOG_FILE|VHDL_FILE|QIP_FILE|SDC_FILE|SEARCH_PATH|TCL_SCRIPT_FILE|MIF_FILE|HEX_FILE)$/ { print $3, $4 }
    $1 == "source" { print "source", $2 }' "$tcl")
  top=$(awk '$1 == "set_global_assignment" && $3 == "TOP_LEVEL_ENTITY" { print $4 }' "$tcl" | tr -d '"' | tail -1)
  need_top "$top" "${hdl[@]}"
  command grep -q 'SDC_FILE' "$tcl" || miss "(no SDC_FILE)" "the project names no timing constraints"
  [ "$checked" -ge 2 ] || miss "(nothing)" "parsed no files from $tcl -- has its format changed?"
  [ "$bad" -eq 0 ] || exit 1
  echo "quartus_sh -t $(realpath "$tcl") top=$top files=$checked" >> "$ledger"
  say "ok: $tcl names $checked inputs, top $top"
  ;;

# --- Vivado: every flow passes its inputs in JOP_* variables --------------
vivado)
  src=""
  while [ $# -gt 0 ]; do [ "$1" = "-source" ] && src=$2; shift; done
  [ -n "$src" ] && [ -f "$src" ] || { miss "${src:-(no -source)}" "Tcl script"; exit 1; }
  case "$(basename "$src")" in
    create_mig.tcl)
      # Vendor IP generation: what it reads is the tracked .prj; what it writes
      # is the MIG, which the stub cannot make. Recorded, so the consumer can
      # accept the MIG as this flow's own.
      echo "vivado create_mig.tcl $(realpath "$src")" >> "$ledger"
      say "ok: vendor IP step (create_mig.tcl) reached"
      exit 0 ;;
    vivado_create_project.tcl|vivado_build_nonproject.tcl) ;;
    *) say "refusing: no stub for -source $src"; exit 1 ;;
  esac
  [ -n "${JOP_RTL:-}" ] || miss "JOP_RTL" "no RTL handed to Vivado"
  for f in ${JOP_RTL:-};             do need_file "$f" "JOP_RTL"; done
  for f in ${JOP_XDC:-};             do need_file "$f" "JOP_XDC"; done
  for f in ${JOP_PLL_TCL:-};         do need_file "$f" "JOP_PLL_TCL"; done
  for f in ${JOP_IP:-};              do need_file "$f" "JOP_IP"; done
  for f in ${JOP_POST_SYNTH_TCL:-};  do need_file "$f" "JOP_POST_SYNTH_TCL"; done
  if [ -n "${JOP_BIN_GLOB:-}" ]; then
    compgen -G "$JOP_BIN_GLOB" >/dev/null || miss "$JOP_BIN_GLOB" "JOP_BIN_GLOB matches nothing"
  fi
  # shellcheck disable=SC2086
  need_top "${JOP_TOP:-}" ${JOP_RTL:-}
  [ "$bad" -eq 0 ] || exit 1
  echo "vivado $(basename "$src") top=${JOP_TOP:-} files=$checked" >> "$ledger"
  say "ok: $(basename "$src") would read $checked inputs, top ${JOP_TOP:-}"
  ;;

# --- ECP5: yosys reads the RTL and the PLL; nextpnr the netlist and the LPF -
yosys)
  [ "${1:-}" = "-p" ] || { say "refusing: only 'yosys -p <script>' is stubbed"; exit 1; }
  script=$2
  files=(); top=""; json=""
  IFS=';' read -r -a cmds <<< "$script"
  for c in "${cmds[@]}"; do
    read -r -a w <<< "$c"
    [ ${#w[@]} -gt 0 ] || continue
    case "${w[0]}" in
      read_verilog)
        for a in "${w[@]:1}"; do case "$a" in -*) ;; *) need_file "$a" "read_verilog"; files+=("$a") ;; esac; done ;;
      synth_ecp5)
        for ((i = 1; i < ${#w[@]}; i++)); do
          case "${w[$i]}" in -top) top=${w[$((i + 1))]} ;; -json) json=${w[$((i + 1))]} ;; esac
        done ;;
    esac
  done
  # The first read is the design; the later `-lib` read is the cell model.
  need_top "$top" "${files[@]}"
  [ "$bad" -eq 0 ] || exit 1
  # nextpnr's stub needs the netlist to EXIST; it is an empty stand-in.
  [ -n "$json" ] && { mkdir -p "$(dirname "$json")"; echo '{"cold-check-stub": true}' > "$json"; }
  echo "yosys top=$top files=$checked" >> "$ledger"
  say "ok: synthesis would read $checked files, top $top"
  ;;

nextpnr-ecp5)
  while [ $# -gt 0 ]; do
    case "$1" in --json) need_file "$2" "--json"; shift ;; --lpf) need_file "$2" "--lpf"; shift ;; esac
    shift
  done
  [ "$checked" -ge 2 ] || miss "(--json/--lpf)" "nextpnr was given no netlist or no LPF"
  [ "$bad" -eq 0 ] || exit 1
  echo "nextpnr-ecp5 files=$checked" >> "$ledger"
  say "ok: place and route would read $checked files"
  ;;

*)
  say "refusing: $tool must never run in a cold check (args: $*)"
  exit 1 ;;
esac
