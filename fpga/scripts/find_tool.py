#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Where an FPGA maker's tool is, on anybody's computer (status item 247).

    find_tool.py vivado|quartus|yosys|nextpnr-ecp5|ecppack|ecppll|openFPGALoader [--for <part>]

Prints the program. In this order: what the environment says ($VIVADO_BIN, $QUARTUS_BIN, a
program or its folder), the path, and where the maker's own installer puts it; of several
the newest, unless this lab's setup/host.toml, for the lab's own builds, is asked for by the Makefiles
of the boards. One that is not there is an error which says where to get it.

Not every version has every FPGA: with --for, one whose device files are not installed is
passed over (Vivado).
"""
import argparse
import glob
import os
import re
import shutil
import sys

HOME = os.path.expanduser("~")
TOOLS = {
    "vivado": ("VIVADO_BIN", "vivado", [f"{r}/{v}" for r in ("/opt/[Xx]ilinx", "/tools/Xilinx", f"{HOME}/Xilinx", f"{HOME}/[Xx]ilinx", "/opt/AMD", f"{HOME}/AMD") for v in ("*/Vivado/bin/vivado", "Vivado/*/bin/vivado")],
               "AMD's Vivado; its free licence covers these boards: https://www.xilinx.com/support/download.html"),
    "quartus": ("QUARTUS_BIN", "quartus_sh", [f"{r}/*/quartus/bin/quartus_sh" for r in ("/opt/altera", "/opt/intelFPGA_lite", "/opt/intelFPGA", f"{HOME}/intelFPGA_lite", f"{HOME}/altera", f"{HOME}/altera_lite")],
                "Altera's Quartus Prime Lite, which is free: https://www.altera.com/downloads"),
    "yosys": ("YOSYS", "yosys", ["/opt/oss-cad-suite/bin/yosys", f"{HOME}/oss-cad-suite/bin/yosys"], "yosys, which your system may have as a package, or https://github.com/YosysHQ/oss-cad-suite-build"),
    "nextpnr-ecp5": ("NEXTPNR", "nextpnr-ecp5", ["/opt/oss-cad-suite/bin/nextpnr-ecp5", f"{HOME}/oss-cad-suite/bin/nextpnr-ecp5"], "nextpnr for ECP5, which your system may have as a package, or https://github.com/YosysHQ/oss-cad-suite-build"),
    "ecppack": ("ECPPACK", "ecppack", ["/opt/oss-cad-suite/bin/ecppack", f"{HOME}/oss-cad-suite/bin/ecppack"], "Project Trellis, which your system may have as fpga-trellis, or https://github.com/YosysHQ/oss-cad-suite-build"),
    "ecppll": ("ECPPLL", "ecppll", ["/opt/oss-cad-suite/bin/ecppll", f"{HOME}/oss-cad-suite/bin/ecppll"], "Project Trellis, which your system may have as fpga-trellis, or https://github.com/YosysHQ/oss-cad-suite-build"),
    "openFPGALoader": ("OPENFPGALOADER", "openFPGALoader", ["/usr/local/bin/openFPGALoader", "/opt/oss-cad-suite/bin/openFPGALoader", f"{HOME}/oss-cad-suite/bin/openFPGALoader"], "openFPGALoader, which your system may have as a package, or https://github.com/trabucayre/openFPGALoader"),
}


def version(path):
    return [int(n) for m in re.findall(r"/(\d+(?:\.\d+)+)/", path) for n in m.split(".")]


def has_device(vivado, part):
    """Whether this Vivado has the device's files: xc7k325tffg676-1 is in data/parts/xilinx/kintex7. None if it cannot be seen."""
    parts = os.path.join(os.path.dirname(os.path.dirname(os.path.realpath(vivado))), "data/parts/xilinx")
    family = {"xc7a": "artix7", "xc7k": "kintex7", "xc7s": "spartan7", "xc7z": "zynq", "xc7v": "virtex7"}.get(part[:4])
    if family is None or not os.path.isdir(parts):
        return None
    device = re.match(r"xc7\w\d+t?", part)[0]
    at = os.path.join(parts, family)
    return os.path.isdir(at) and any(device in d for d in os.listdir(os.path.join(at, "devint", family) if os.path.isdir(os.path.join(at, "devint", family)) else at))


def find(tool, part=None, exactly=None, having=None):
    variable, program, places, get = TOOLS[tool]
    said = os.environ.get(variable)
    if said:
        for p in (said, os.path.join(said, program), os.path.join(said, "bin", program)):
            if os.path.isfile(p) and os.access(p, os.X_OK):
                return p, None
        return None, f"${variable} is {said}, and there is no {program}"
    found = [p for p in [shutil.which(program)] if p] + sorted((p for g in places for p in glob.glob(g) if os.access(p, os.X_OK)), key=version, reverse=True)
    found = list(dict.fromkeys(found))
    if not found:
        program += f" {exactly}" if exactly else ""
        return None, f"{program} is not installed, or not where it was looked for (${variable} can say where): it is {get}"
    if exactly or having:
        # quartus_sh is in <quartus>/bin, and what it brings along in <quartus>/../ip.
        root = lambda p: os.path.dirname(os.path.dirname(os.path.dirname(os.path.realpath(p))))
        fit = [p for p in found if (not exactly or f"/{exactly}/" in os.path.realpath(p)) and (not having or os.path.exists(os.path.join(root(p), having)))]
        if not fit:
            return None, f"this design needs {program} {exactly or 'of a version'}{f' that has {having}, as 18.1 does' if having else ''}, beside any other. There are: {', '.join(found)}"
        found = fit
    if part and tool == "vivado":
        fit = [p for p in found if has_device(p, part) is not False]
        if not fit:
            return None, f"none of these has the files of {part}: {', '.join(found)}. The installer adds them (Add Design Tools or Devices)"
        found = fit
    return found[0], None


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("tool", choices=TOOLS)
    a.add_argument("--for", dest="part")
    a.add_argument("--exactly", help="this version and no other")
    a.add_argument("--having", help="one whose installation has this")
    a.add_argument("--version", action="store_true", help="its version, as its folder says it, in place of the program")
    o = a.parse_args()
    at, why = find(o.tool, o.part, o.exactly, o.having)
    if at is None:
        sys.exit(f"find_tool: {why}")
    print(".".join(map(str, version(os.path.realpath(at)))) or "unknown" if o.version else at)
