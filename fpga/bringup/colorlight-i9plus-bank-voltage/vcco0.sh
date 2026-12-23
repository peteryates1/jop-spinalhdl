#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# Read VCCO_0, the configuration bank's voltage, of a Colorlight i9+ with a
# multimeter on the base board's JTAG connector J2 (pin 5 TDO, pin 1 GND).
#
# At rest the FPGA leaves TDO undriven, so a meter reads whatever pulls the
# line, not VCCO_0. This script puts the TAP in BYPASS and shifts 4 Mbit of
# ones, then 4 Mbit of zeros, at 100 kHz: about 40 s with the FPGA driving TDO
# high, at VCCO_0, then about 40 s driving it low. The low phase proves the
# FPGA, not a pull-up, holds the line. Read-only; the running design is
# untouched.
# Usage: vcco0.sh <probe alias>    e.g. vcco0.sh colorlight-db
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
B=$("$here/../../scripts/jtag_probe_map" --busdev "${1:?usage: vcco0.sh <probe alias>}")
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
python3 - "$dir" <<'P'
import sys
bits = 4_000_000
for name, digit in (("high", "F"), ("low", "0")):
    with open(f"{sys.argv[1]}/{name}.svf", "w") as f:
        f.write("STATE RESET;\nSTATE IDLE;\nENDIR IDLE;\nENDDR IDLE;\n")
        f.write("SIR 6 TDI (3F);\n")                   # XC7A50T BYPASS
        f.write(f"SDR {bits} TDI ({digit * (bits // 4)});\n")
        f.write("STATE RESET;\n")
P
load() { sudo openFPGALoader -c dirtyJtag --busdev-num "$B" --freq 100000 "$dir/$1.svf"; }
echo "$(date +%T) TDO (J2 pin 5) HIGH for about 40 s: VCCO_0. Read it against J2 pin 1."
load high
echo "$(date +%T) TDO LOW for about 40 s: the FPGA drives it."
load low
echo "$(date +%T) done: TDO released."
