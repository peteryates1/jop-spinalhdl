#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Print the package pins of an ECP5 that take a single-ended clock on a
dedicated route: the TRUE side of each primary clock pair (PCLKTn_m) and of
each PLL input pair (xxx_GPLLnT_IN). This is where the Lattice rows of
hardware/src/main/scala/hw/ClockCapablePins.scala come from (status item 209);
rerun it when a board brings a new device or package and paste the set in.

The complement sides (PCLKC, GPLLnC_IN) are left out: they are the other half
of a differential pair. So are the GR_PCLK pins, which reach the primary clock
network through general routing.

Usage: clock_capable_pins_ecp5.py DEVICE PACKAGE [TRELLIS_DB]
       e.g. clock_capable_pins_ecp5.py LFE5U-25F CABGA381
"""
import json
import re
import sys


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    dev, pkg = sys.argv[1], sys.argv[2]
    db = sys.argv[3] if len(sys.argv) > 3 else "/usr/share/trellis/database"
    io = json.load(open(f"{db}/ECP5/{dev}/iodb.json"))
    fn = {(m["row"], m["col"], m["pio"]): m.get("function", "") for m in io["pio_metadata"]}
    pins = sorted(
        (p for p, l in io["packages"][pkg].items()
         if re.match(r"^(PCLKT\d+_\d+|\w+_GPLL\d+T_IN)$", fn.get((l["row"], l["col"], l["pio"]), ""))),
        key=lambda p: (re.sub(r"\d+", "", p), int(re.sub(r"\D", "", p))))
    print(f"{dev} {pkg}: {len(pins)} dedicated single-ended clock inputs")
    print("  " + ", ".join(f'"{p}"' for p in pins))


if __name__ == "__main__":
    main()
