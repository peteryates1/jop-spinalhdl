#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
#
# What fpga/design would do for a design of each board, without any FPGA tool (status item 247):
# each file that it gives to the tools is there, or is made by a step of its own. make -n says the
# steps; the files that DesignFlowMain writes are written for it.
#
# PROVED RED 2026-12-31 with the constraints named before make knows them ("XDC := $(GEN_XDC)"):
# that build failed in earnest after ten minutes, at its last step.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
fail() { echo "check-design-flow: FAIL $*"; exit 1; }

# Stand-ins, so that a machine without them can say what it would do.
mkdir "$out/bin"
for t in vivado quartus_sh yosys nextpnr-ecp5 ecppack; do printf '#!/bin/sh\nexit 1\n' > "$out/bin/$t"; chmod +x "$out/bin/$t"; done
export VIVADO_BIN="$out/bin/vivado" QUARTUS_BIN="$out/bin/quartus_sh" YOSYS="$out/bin/yosys" NEXTPNR="$out/bin/nextpnr-ecp5" ECPPACK="$out/bin/ecppack"

n=0
while read -r design want; do
  # As if its fingerprint were a new one: for one that is built there is nothing to do.
  make -n -W "$PWD/build/$design/fingerprint" -C fpga/design CFG="$design" > "$out/steps" 2>&1 || { tail -5 "$out/steps"; fail "$design: make -n"; }
  # Each on one line.
  sed -e ':a' -e '/\\$/N; s/\\\n//; ta' "$out/steps" > "$out/lines"
  # file:<path> is one that DesignFlowMain has written, in build/<design>/; anything else is in a step.
  for w in $want; do
    case "$w" in
      file:*) [ -s "build/$design/${w#file:}" ] || fail "$design: there is no build/$design/${w#file:}" ;;
      *) grep -qF -- "$w" "$out/lines" || fail "$design: no step has $w" ;;
    esac
  done
  grep -qE 'JOP_XDC=""|JOP_TOP= |JOP_PART= |--lpf +--|--package CABGA +|--[k] ' "$out/lines" && fail "$design: a step has an empty name"
  n=$((n + 1))
done <<'DESIGNS'
xc7k325tSmp file:vivado/design.xdc vivado/design.xdc constraints/board.xdc JOP_TOP=JopSmpDdr3K325Top qmtech-xc7k325t-Ddr3_400/mig.prj
wukongSmp vivado/design.xdc JOP_TOP=JopSmpDdr3WukongTop JOP_PART=xc7a100tfgg676-2
wukongDualIndependent wukong_dual.xdc wukong_dual_post_synth.tcl JOP_TOP=JopDualWukongTop
wukongSdram JOP_TOP=JopSdramWukongTop vivado/design.xdc
xc7a100tDbSerial JOP_TOP=JopDdr3Top qmtech-xc7a100t-dbfpga-v5-Ddr3_400/mig.prj
auSerial JOP_PART=xc7a35tftg256-2 vivado/design.xdc
colorlightDbI9PlusSdram JOP_PART=xc7a50tfgg484-1 vivado/design.xdc
colorlightI5Sdram --25k CABGA381 file:nextpnr/JopSdramI5Top.lpf file:ip/pll_jop_i5.v
colorlightDbI5Sdram --25k CABGA381 file:nextpnr/JopSdramI5Top.lpf file:ip/pll_jop_i5.v
ep4cgx150Smp setup_proj.tcl design.sof design.rbf file:quartus/design.sdc file:quartus/setup_proj.tcl
ae115fbDdr2 18.1 design.rbf
cyc5000Serial design.rbf
max1000Sdram design.rbf
DESIGNS
echo "check-design-flow: OK -- the steps for $n designs have all their files"
