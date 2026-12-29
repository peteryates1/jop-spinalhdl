# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# What the QMTECH XC7K325T development board needs and no JopConfig knows, so
# XdcGenerator cannot write it.

# THE FPGA SHUTS DOWN WHEN IT OVERHEATS: the board has a small heat sink (user,
# 2026-12-29). This line alone does not do it: the sensor's own setup has the
# limit, 125 C, and can turn the signal off, as the MIG's does. The design's
# keeps it on (hw.periph.XadcSensor; status item 238).
set_property BITSTREAM.CONFIG.OVERTEMPPOWERDOWN ENABLE [current_design]

# NO ON-CHIP TERMINATION ON THE DDR3 DATA LINES. It is calibrated against two
# resistors, on VRN (U4) and VRP (T7), and this board has neither (schematic
# V01, sheet 1). The MIG gives these pins an SSTL15_T_DCI standard on a
# high-performance bank whatever its project file says; this overrides it.
# LiteX does the same on QMTECH's core board; the vendor's example leaves DCI on.
set_property IOSTANDARD SSTL15      [get_ports {ddr3_dq[*]}]
set_property IOSTANDARD DIFF_SSTL15 [get_ports {ddr3_dqs_p[*] ddr3_dqs_n[*]}]
