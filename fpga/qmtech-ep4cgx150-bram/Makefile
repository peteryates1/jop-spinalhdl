# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# JOP BRAM — build & program
#
# BRAM-only JOP: no memory controller, so it isolates core problems from SDRAM
# ones. `gc` is the same board with a heap large enough to exercise the
# collector.
#
# CONVERTED 2026-08-25. The Quartus flow and the console come from
# ../quartus.mk; only what is board-specific is here.

PROJECT_ROOT  = ../..
CFG          ?= ep4cgx150Bram
REV          ?= jop_bram
# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.

include ../quartus.mk

.PHONY: all run program full gc clean
all: generate build
program: program-sof
run: program monitor
full: generate build program monitor

# A different CONFIGURATION of the same project, so it re-enters the same rules.
gc:
	$(MAKE) generate build CFG=ep4cgx150BramGc REV=$(REV)

clean: quartus-clean
