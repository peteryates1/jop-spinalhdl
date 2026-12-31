#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Whether a design meets its timing, by the maker's own final report, in the words that the
Vivado flow writes (fpga/scripts/vivado_fit_summary.tcl; status item 247).

    design_summary.py nextpnr <nextpnr.log> <summary>
    design_summary.py quartus <revision's .sta.summary> <summary>

A report that says nothing of the timing is an error, and no pass: a clock that is not constrained
is one that nobody has looked at.
"""
import datetime
import os
import re
import sys

kind, report, summary = sys.argv[1:]
if kind == "nextpnr":
    # The estimate before the routing has the same words: what counts is what follows it.
    text = open(report).read()
    at = text.rfind("Routing complete")
    found = re.findall(r"Max frequency for clock +'(.*?)': ([\d.]+) MHz \((PASS|FAIL) at ([\d.]+) MHz\)", text[max(at, 0):])
    if at < 0 or not found:
        sys.exit(f"design_summary: {report} says nothing of the timing after the routing")
    met = all(f[2] == "PASS" for f in found)
    detail = "; ".join(f"{float(mhz):.2f} MHz of {float(want):g} for {clock.split('$')[-1]}" for clock, mhz, _, want in found)
else:
    text = open(report).read()
    found = re.findall(r"^Type +: (.*?)\n+Slack : (-?[\d.]+)", text, re.M)
    if not found:
        sys.exit(f"design_summary: {report} has no slack in it")
    worst = {k: min((float(s) for t, s in found if f" {k} " in t + " "), default=None) for k in ("Setup", "Hold")}
    slack = min(float(s) for _, s in found)
    met = slack >= 0
    detail = ", ".join(f"{k} {v:+.3f} ns" for k, v in worst.items() if v is not None) + f", worst of all {slack:+.3f} ns"
os.makedirs(os.path.dirname(os.path.abspath(summary)), exist_ok=True)
with open(summary, "w") as f:
    f.write(f"  Timing:        {'MET' if met else 'VIOLATED'}  ({detail})\n  Built:         {datetime.datetime.now():%Y-%m-%d %H:%M:%S}\n")
