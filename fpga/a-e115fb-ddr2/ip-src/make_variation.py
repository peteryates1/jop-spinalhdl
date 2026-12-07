#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Write the DDR2 controller's wizard variation file from its parameters.

    make_variation.py ddr2_64bit.params.tsv ddr2_64bit.v

qmegawiz -silent regenerates an IP Toolbench MegaCore from the "Retrieval
info" block of its variation file -- the wizard's record of every choice made.
That block is all this writes, with the two header lines that name the wizard;
the parameters come from the .tsv, which is this project's own data. The
Verilog wrapper the wizard also puts in the file is output, and qmegawiz writes
it again. Until 2026-12-07 the wizard's whole file was tracked, under
Altera's licence; see THIRD-PARTY.md.

The block is laid out exactly as the 18.1 wizard writes it -- two spaces
between attributes, one more indent per level -- so a round trip of the
original file reproduces its Retrieval info lines byte for byte.
"""
import sys


def main(params_path, out_path):
    core = netlist = None
    namespaces = []                       # [(name, [(param, value), ...])]
    with open(params_path, encoding='utf-8') as f:
        for raw in f:
            line = raw.rstrip('\n')
            if not line or line.startswith('#'):
                continue
            fields = line.split('\t')
            kind = fields[0]
            if kind == 'core':
                core = fields[1:]
            elif kind == 'netlist':
                netlist = fields[1:]
            elif kind == 'ns':
                namespaces.append((fields[1], []))
            elif kind == 'p':
                if not namespaces:
                    sys.exit(f'{params_path}: parameter before any namespace: {line}')
                namespaces[-1][1].append((fields[1], fields[2]))
            else:
                sys.exit(f'{params_path}: unknown line: {line}')
    if core is None or netlist is None or len(core) != 5 or len(netlist) != 2:
        sys.exit(f'{params_path}: needs one core line (5 fields) and one netlist line (2)')

    title, version, build, iptb, fmt = core
    ri = ['<?xml version="1.0"?>',
          f'<MEGACORE title="{title}"  version="{version}"  build="{build}"  '
          f'iptb_version="{iptb}"  format_version="{fmt}" >',
          f' <NETLIST_SECTION class="{netlist[0]}"  active_core="{netlist[1]}" >',
          '  <STATIC_SECTION>',
          '   <PRIVATES>']
    for name, params in namespaces:
        if not params:
            ri.append(f'    <NAMESPACE name = "{name}"/>')
            continue
        ri.append(f'    <NAMESPACE name = "{name}">')
        for p, v in params:
            ri.append(f'     <PRIVATE name = "{p}" value="{v}"  type="STRING"  enable="1" />')
        ri.append('    </NAMESPACE>')
    ri += ['   </PRIVATES>', '   <FILES/>', '   <PORTS/>', '   <LIBRARIES/>',
           '  </STATIC_SECTION>', ' </NETLIST_SECTION>', '</MEGACORE>']

    with open(out_path, 'w', encoding='utf-8') as f:
        f.write(f'// megafunction wizard: %DDR2 High Performance Controller v{version}%\n')
        f.write('// GENERATION: XML\n')
        for l in ri:
            f.write(f'// Retrieval info: {l}\n')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit('usage: make_variation.py <params.tsv> <out.v>')
    main(sys.argv[1], sys.argv[2])
