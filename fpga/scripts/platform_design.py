#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""The FPGA design of a platform (status item 223; java/platform.mk).

  platform_design.py find <config's build directory>
      its bitstream's path, or nothing if it has not been built
  platform_design.py add <config's build directory> <platform folder>
      copies it in as fpga/design.rbf, .svf (a MAX 10's) or .bit, which openFPGALoader
      reads, and says in platform.toml what it is and how it met timing

A bitstream that misses timing, or is older than its RTL, is refused by the rules
hw_verify refuses to test one by. That its RTL is the design's, as it would be made
today, is PlatformMain's to check.
"""
import glob
import hashlib
import os
import shutil
import subprocess
import sys

import hw_verify
import jop_setup


def find(cfg_dir):
    for pattern in ("quartus/output_files/*.sof", "vivado/build/*.bit", "nextpnr/*.bit"):
        hits = glob.glob(os.path.join(cfg_dir, pattern))
        if len(hits) > 1:
            sys.exit(f"platform_design: {len(hits)} bitstreams in {cfg_dir}: {' '.join(sorted(hits))}")
        if hits:
            return hits[0]
    return None


def add(cfg_dir, platform):
    bits = find(cfg_dir)
    if bits is None:
        return
    stale = hw_verify.stale_sources(bits, [os.path.join(cfg_dir, "rtl")], exts=(".v", ".vhd"))
    if stale:
        sys.exit(f"platform_design: {bits} is older than its RTL ({stale[0]}): build it again")
    verdict, detail = hw_verify.timing_status(cfg_dir)
    if verdict != "MET":
        sys.exit(f"platform_design: {bits}: timing {verdict or 'unknown'} ({detail}); a platform needs one that meets it")
    os.makedirs(os.path.join(platform, "fpga"))
    if bits.endswith(".sof"):
        # openFPGALoader reads no .sof. Converted here each time: an .rbf in the
        # build directory can be an earlier build's.
        with open(os.path.join(cfg_dir, "quartus", "setup_proj.tcl")) as f:
            max10 = '-name FAMILY "MAX 10"' in f.read()
        out = os.path.join(platform, "fpga", "design.svf" if max10 else "design.rbf")
        try:
            cpf = os.path.join(jop_setup.host("quartus", "25.1"), "bin", "quartus_cpf")
        except jop_setup.SetupError as e:
            sys.exit(f"platform_design: {e}")
        # A MAX 10 has no .rbf, and Quartus's own .svf writes its flash too.
        here = os.path.dirname(os.path.abspath(__file__))
        convert = [os.path.join(here, "max10_sram_svf.py"), cpf] if max10 else [cpf, "-c"]
        r = subprocess.run([*convert, bits, out], capture_output=True, text=True)
        if r.returncode != 0 or not os.path.isfile(out):
            sys.exit(f"platform_design: quartus_cpf made no {out}:\n{r.stdout[-800:]}{r.stderr[-800:]}")
    else:
        out = os.path.join(platform, "fpga", "design.bit")
        shutil.copyfile(bits, out)
    with open(out, "rb") as f:
        digest = hashlib.sha256(f.read()).hexdigest()
    with open(os.path.join(platform, "platform.toml"), "a") as f:
        f.write(f'\n[design]\nfile = "fpga/{os.path.basename(out)}"\ntiming = "met: {detail}"\nsha256 = "{digest}"\n')
    print(f"{bits}: timing met, {detail}")


if len(sys.argv) == 3 and sys.argv[1] == "find":
    print(find(sys.argv[2]) or "")
elif len(sys.argv) == 4 and sys.argv[1] == "add":
    add(sys.argv[2], sys.argv[3])
else:
    sys.exit(__doc__)
