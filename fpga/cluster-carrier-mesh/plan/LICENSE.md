# Licence of the JOP cluster carrier plan

SPDX-License-Identifier: CERN-OHL-S-2.0

Copyright (C) 2026 Peter Yates

The hardware design sources in this directory -- the pin plan, the mesh net,
pad, pair, strap and UART tables (`*.csv`), the resistor placement and the
hand-off document (`JOP_cluster_carrier_handoff.md`) -- are licensed under the
**CERN Open Hardware Licence Version 2 - Strongly Reciprocal**
([`LICENSES/CERN-OHL-S-2.0.txt`](../../../LICENSES/CERN-OHL-S-2.0.txt)).
Schematics, layouts and BOMs made from them are covered the same way.

**Exception:** the per-socket constraint files in `xdc/` are build inputs that
Vivado compiles together with the GPL HDL, so they are under
**GPL-3.0-or-later**, like every other constraint file in this project.

**Source Location** (CERN-OHL-S-2.0 section 4.1), to be marked on any product
made from these sources: https://github.com/peteryates1/jop-spinalhdl

This hardware design is distributed WITHOUT ANY EXPRESS OR IMPLIED WARRANTY,
INCLUDING OF MERCHANTABILITY, SATISFACTORY QUALITY AND FITNESS FOR A
PARTICULAR PURPOSE. Please see the CERN-OHL-S v2 for applicable conditions.
