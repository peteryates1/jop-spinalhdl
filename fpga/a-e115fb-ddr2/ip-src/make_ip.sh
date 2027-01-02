#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# make_ip.sh <folder of Quartus 18.1's programs> <folder to write>
#
# The A-E115FB's DDR2 controller, by Altera's wizard, from ddr2_64bit.params.tsv: see ../Makefile, `ip`.
# The wizard opens a window even with -silent. Without a screen it prints a Java exception, leaves the
# PHY out, and ends with 0; Quartus then failed at its first step, over a file that is not there. So
# it gets a screen, and what it has made is looked at.
set -euo pipefail
bin=$1 out=$2
src=$(cd "$(dirname "$0")" && pwd)
name=ddr2_64bit
mkdir -p "$out"
cd "$out"
# What is looked at in the end is not to be an earlier run's. With the first, make takes the controller for made.
parts="$name.qip ${name}_phy.v ${name}_phy_ddr_timing.sdc"
rm -f $parts
python3 "$src/make_variation.py" "$src/$name.params.tsv" $name.v
# qmegawiz generates against the project's family/device, so it needs one.
printf 'QUARTUS_VERSION = "18.1"\nPROJECT_REVISION = "gen"\n' > gen.qpf
printf 'set_global_assignment -name FAMILY "Cyclone IV E"\nset_global_assignment -name DEVICE EP4CE115F23I7\nset_global_assignment -name TOP_LEVEL_ENTITY ddr2_64bit\n' > gen.qsf
"$src/../../scripts/on_a_screen" "Altera's wizard, which makes this board's DDR2 controller," "$bin/qmegawiz" -silent $name.v
for f in $parts; do
  [ -s $f ] || { rm -f $name.qip; echo "make_ip: Altera's wizard has not made the whole DDR2 controller: there is no $out/$f. What it says is above" >&2; exit 1; }
done
