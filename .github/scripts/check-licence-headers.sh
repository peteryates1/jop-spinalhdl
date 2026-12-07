#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert the invariant, not the tally".
# PROVED RED 2026-12-07 on three defects, each alone: the SPDX header deleted
# from spinalhdl/src/main/scala/jop/pipeline/StackStage.scala ("no licence
# statement"); Intel's altera_sdram_tri_controller.v restored under fpga/ip/
# ("vendor file"); LICENSES/CERN-OHL-S-2.0.txt removed ("missing licence
# text"). Green with all three undone.
#
# EVERY SOURCE FILE STATES ITS LICENCE, AND NO VENDOR FILE IS COMMITTED.
#
# The project is GPL-3.0-or-later (README, THIRD-PARTY.md). Each tracked source
# file must carry, in its first 40 lines, an `SPDX-License-Identifier` line or
# the licence header it came with (JOP's GPL header, OpenJDK's, GNU
# Classpath's, ...). Until 2026-12-07 the README said "TBD" and 746 files had
# no statement at all.
#
# Vendor IP -- Intel's, Xilinx's -- is generated or fetched at build time into
# build/, never committed: a tracked file whose header claims it for a vendor
# fails. Intel's SDRAM controller sat in fpga/ip/ until 2026-12-07.
set -uo pipefail
cd "$(git rev-parse --show-toplevel)"
fail=0

for f in LICENSE LICENSES/GPL-3.0-or-later.txt LICENSES/CERN-OHL-S-2.0.txt THIRD-PARTY.md; do
  [ -s "$f" ] || { echo "  FAIL missing licence text: $f"; fail=1; }
done

src_re='(\.(scala|java|v|sv|vhd|py|sh|tcl|mk|asm|inc|xdc|sdc|qsf|qpf|lpf|pcf|c|h|yml|yaml|toml|sbt)$|(^|/)Makefile$)'
lic_re='SPDX-License-Identifier|General Public License|Apache License|Permission is hereby granted|Free Software Foundation|Sun Microsystems|Oracle and/or'
vendor_re='(Intel|Altera) Corporation\. All rights reserved|Xilinx, Inc\. All rights reserved|Advanced Micro Devices, Inc\. All rights reserved'

missing=(); vendor=()
while IFS= read -r f; do
  [ -f "$f" ] || continue
  head40=$(head -n 40 -- "$f" 2>/dev/null | tr -d '\r\000')
  if grep -q -E "$vendor_re" <<< "$head40"; then vendor+=("$f"); continue; fi
  is_src=0
  if grep -q -E "$src_re" <<< "$f"; then is_src=1
  elif [[ "$f" != *.* ]] && [ "$(head -c2 -- "$f")" = '#!' ]; then is_src=1   # extensionless script
  fi
  [ $is_src = 1 ] || continue
  [[ "$f" == java/lib/* ]] && continue
  grep -q -i -E "$lic_re" <<< "$head40" || missing+=("$f")
done < <(git ls-files --cached --others --exclude-standard)

if [ ${#vendor[@]} -gt 0 ]; then
  echo "  FAIL vendor file(s) committed -- fetch or generate them into build/ instead (THIRD-PARTY.md):"
  printf '        %s\n' "${vendor[@]}"
  fail=1
fi
if [ ${#missing[@]} -gt 0 ]; then
  echo "  FAIL source file(s) with no licence statement -- add '<comment> SPDX-License-Identifier: GPL-3.0-or-later':"
  printf '        %s\n' "${missing[@]:0:20}"
  [ ${#missing[@]} -gt 20 ] && echo "        ... and $(( ${#missing[@]} - 20 )) more"
  fail=1
fi
[ $fail = 0 ] && echo "  every source file states its licence; no vendor file is committed"
exit $fail
