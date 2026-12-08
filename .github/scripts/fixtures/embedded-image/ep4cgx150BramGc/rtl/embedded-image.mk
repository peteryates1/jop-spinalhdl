# SPDX-License-Identifier: GPL-3.0-or-later
# Written by jop.system.JopTopVerilog beside the RTL, and read by fpga/app.mk:
# the program image this design's bitstream CONTAINS, from the repository
# root. Empty: it contains none -- its program is downloaded at run time -- so
# no .jop is an input of its RTL (status item 102).
JOP_EMBEDDED_IMAGE := build/ep4cgx150BramGc/java/apps/Small/HelloWorld.jop
