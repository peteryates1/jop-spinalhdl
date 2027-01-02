#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2027 Peter Yates
"""A MAX 10's design as a file that openFPGALoader loads into its SRAM, and only there
(status item 84).

    max10_sram_svf.py <quartus_cpf> <design.sof> <design.svf>

A MAX 10 has no passive serial scheme, so quartus_cpf makes no .rbf of it. What it does make
of a .sof is an .svf. BUT THAT ONE WRITES THE CHIP'S FLASH FIRST: it enables in-system
programming, erases the DSM bits (instruction 3F2) and programs the ICB (3F4), which outlive
a power cycle and can leave the design that the board boots unable to start. Only then comes
the SRAM's part. So this keeps that part alone, and refuses to write a file with any
instruction but those that it takes:

    002  PROGRAM: the configuration, into the SRAM
    004  CHECK_STATUS: CONF_DONE
    003  STARTUP
    3FF  BYPASS

Tests: test_max10_sram_svf.py.
"""
import os
import re
import subprocess
import sys
import tempfile

ALLOWED = ("002", "004", "003", "3FF")
HEAD = "TRST ABSENT;\nENDDR IDLE;\nENDIR IRPAUSE;\nSTATE RESET;\nSTATE IDLE;\n"


def commands(svf):
    """Its commands, each with its line breaks and without the comments."""
    text = "".join(l for l in svf.splitlines(True) if not l.lstrip().startswith("!"))
    return [c.strip() for c in text.split(";") if c.strip()]


def instructions(svf):
    """Each JTAG instruction in it, in order. One that is not ten bits long is refused."""
    found = []
    for c in commands(svf):
        if re.match(r"(?i)(SIR|HIR|TIR|PIO|PIOMAP)\b", c):
            m = re.fullmatch(r"(?i)SIR\s+10\s+TDI\s*\(\s*([0-9A-F]+)\s*\)", c)
            if not m:
                raise ValueError(f"not an instruction of a MAX 10 by itself: {c[:60]}")
            found.append(m[1].upper().zfill(3))
    return found


def sram_only(svf):
    all_ = commands(svf)
    starts = [i for i, c in enumerate(all_) if re.fullmatch(r"(?i)SIR\s+10\s+TDI\s*\(\s*002\s*\)", c)]
    if len(starts) != 1:
        raise ValueError(f"{len(starts)} configurations of an SRAM in it, not one")
    frequency = [c + ";\n" for c in all_[:starts[0]] if c.upper().startswith("FREQUENCY")]
    out = "".join(frequency) + HEAD + "".join(c + ";\n" for c in all_[starts[0]:])
    bad = [i for i in instructions(out) if i not in ALLOWED]
    if bad:
        raise ValueError(f"instructions that are not for the SRAM: {' '.join(bad)}")
    if instructions(out) != list(ALLOWED):
        raise ValueError(f"not the steps of a configuration: {' '.join(instructions(out))}")
    if not re.search(r"SIR 10 TDI \(004\);\s*(RUNTEST[^;]*;\s*)?SDR[^;]*TDO[^;]*MASK[^;]*;", out):
        raise ValueError("it does not check that the configuration is done")
    return out


def main(cpf, sof, to):
    with tempfile.TemporaryDirectory() as d:
        whole = os.path.join(d, "whole.svf")
        r = subprocess.run([cpf, "-c", "-q", "10MHz", "-g", "3.3", "-n", "p", sof, whole], capture_output=True, text=True)
        if r.returncode != 0 or not os.path.isfile(whole):
            sys.exit(f"max10_sram_svf: quartus_cpf made no .svf of {sof}:\n{r.stdout[-800:]}{r.stderr[-800:]}")
        with open(whole) as f:
            text = f.read()
    try:
        out = sram_only(text)
    except ValueError as e:
        sys.exit(f"max10_sram_svf: {sof}: {e}")
    with open(to, "w") as f:
        f.write(out)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
