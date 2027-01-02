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
# that build failed in earnest after ten minutes, at its last step. And 2027-01-01 on a recipe that
# goes on when a design cannot be described ("goes on without ecppll"), as GitHub's run found it.
# And 2027-01-02, each alone: design.mk without the board's hand-written files behind it, and those
# of the A-E115FB not in the fingerprint.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
fail() { echo "check-design-flow: FAIL $*"; exit 1; }

# Stand-ins, so that a machine without them can say what it would do.
mkdir "$out/bin"
for t in vivado quartus_sh yosys nextpnr-ecp5 ecppack; do printf '#!/bin/sh\nexit 1\n' > "$out/bin/$t"; chmod +x "$out/bin/$t"; done
export VIVADO_BIN="$out/bin/vivado" QUARTUS_BIN="$out/bin/quartus_sh" YOSYS="$out/bin/yosys" NEXTPNR="$out/bin/nextpnr-ecp5" ECPPACK="$out/bin/ecppack"
# This one is asked while the design is described, and writes a PLL into build/. So the real one if
# there is one; and what a stand-in has written is not to be found by a build: it is described anew.
if ! fpga/scripts/find_tool.py ecppll > /dev/null 2>&1; then
  cat > "$out/bin/ecppll" <<'ECPPLL'
#!/bin/sh
while [ $# -gt 1 ]; do [ "$1" = --file ] && echo "// a stand-in's" > "$2"; shift; done
ECPPLL
  chmod +x "$out/bin/ecppll"
  export ECPPLL="$out/bin/ecppll"
  trap 'rm -rf "$out" build/colorlightI5Sdram/design.mk build/colorlightDbI5Sdram/design.mk' EXIT
fi

n=0
# A tool that is missing is named, and nothing is done with half a design: until 2027-01-01 a
# design for the i5 went on without a name, where ecppll was not on the path.
rm -rf build/colorlightI5Sdram-mhz30
ECPPLL=/nonexistent make -n -C fpga/design CFG="colorlightI5Sdram mhz=30" > "$out/steps" 2>&1 && fail "goes on without ecppll"
grep -q 'ECPPLL is /nonexistent' "$out/steps" || { tail -5 "$out/steps"; fail "does not say that ecppll is missing"; }
grep -q 'Exception in thread' "$out/steps" && fail "says it by a Java exception"
rm -rf build/colorlightI5Sdram-mhz30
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
max1000Sdram design.svf max10_sram_svf.py
DESIGNS
# What is written by hand for a board, and is in its constraints or is read by name: the design is described again
# when it changes, and so its fingerprint taken. Until 2027-01-02 another pin in it was built into nothing.
while read -r design files; do
  make -pn -C fpga/design CFG="$design" > "$out/rules" 2>/dev/null || true
  grep "^$PWD/build/$design/design.mk:" "$out/rules" > "$out/edges" || fail "$design: make has no rule for its design.mk"
  for f in $files; do grep -qF -- "$PWD/$f" "$out/edges" || fail "$design: a change of $f is not noticed"; done
done <<'FILES'
xc7k325tSmp fpga/qmtech-xc7k325t/constraints/board.xdc fpga/qmtech-xc7k325t/vivado/ip/mig.prj
wukongDualIndependent fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_dual.xdc fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_dual_post_synth.tcl
ae115fbDdr2 fpga/a-e115fb-ddr2/ddr2_pins.qsf fpga/a-e115fb-ddr2/ip-src/ddr2_64bit.params.tsv
FILES
# And those that Quartus is told only by name are in the fingerprint themselves.
make -n -W "$PWD/build/ae115fbDdr2/rtl/.generated" -C fpga/design CFG=ae115fbDdr2 2>&1 | sed -e ':a' -e '/\\$/N; s/\\\n//; ta' | grep 'fingerprint.py' | grep -F ddr2_pins.qsf | grep -qF ddr2_64bit.params.tsv ||
  fail "ae115fbDdr2: its pins and its DDR2 controller's parameters are not in its fingerprint"
echo "check-design-flow: OK -- the steps for $n designs have all their files"
