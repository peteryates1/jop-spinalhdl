#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# Hold the i9+'s TDO high for about 80 s so a multimeter on the base board's
# JTAG connector J2 (pin 5 TDO, pin 1 GND) reads VCCO_0, the configuration
# bank's voltage. The TAP goes to BYPASS and shifts 8 Mbit of ones at 100 kHz:
# throughout the shift the FPGA drives TDO with the bypassed TDI, a 1. Read-only;
# the running design is untouched.
# Usage: vcco0.sh <probe alias>    e.g. vcco0.sh colorlight-db
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
B=$("$here/../../scripts/jtag_probe_map" --busdev "${1:?usage: vcco0.sh <probe alias>}")
svf=$(mktemp --suffix=.svf)
trap 'rm -f "$svf"' EXIT
python3 - "$svf" <<'P'
import sys
bits = 8_000_000
with open(sys.argv[1], 'w') as f:
    f.write("STATE RESET;\nSTATE IDLE;\nENDIR IDLE;\nENDDR IDLE;\n")
    f.write("SIR 6 TDI (3F);\n")                       # XC7A50T BYPASS
    f.write(f"SDR {bits} TDI ({'F' * (bits // 4)});\n")
    f.write("STATE RESET;\n")
P
echo "TDO (J2 pin 5) is high from now for about 80 s: read it against J2 pin 1."
sudo openFPGALoader -c dirtyJtag --busdev-num "$B" --freq 100000 "$svf"
echo "done: TDO released."
