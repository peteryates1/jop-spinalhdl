# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# JOP -- Arrow MAX1000 (10M08SAU169C8G, 8 MB SDRAM)
#
#   make all       microcode + generate + build
#   make run       program + download + monitor
#   make full      all + run
#
# The default is the configuration that fits, `max1000Small` (status item 84).
# `make all CFG=max1000Sdram` is the core with everything at its default, which
# needs 133 % of the part: its fitter fails, and says so.
#
# The pins are the jopmin project's, cross-checked with Trenz's reference design
# (boards/max1000.toml).
# ---------------------------------------------------------------------------

PROJECT_ROOT  = ../..
CFG          ?= max1000Small
REV          ?= jop_max1000
# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.

include ../quartus.mk

.PHONY: all full run program clean

all:  microcode generate build
full: all run
run:  program download monitor

# INTO THE SRAM, AND ONLY THERE. quartus_cpf makes no .rbf of a MAX 10, and its .svf of
# a .sof erases and programs parts of the chip's own flash before it loads the SRAM:
# max10_sram_svf.py leaves that part out. So not quartus.mk's program-sof, either: what
# quartus_pgm does with a MAX 10's .sof has not been looked at.
OFL       ?= openFPGALoader
SVF_FILE   = $(QUARTUS_PRJ)/output_files/$(REV).svf

$(SVF_FILE): $(SOF_FILE)
	$(PROJECT_ROOT)/fpga/scripts/max10_sram_svf.py $(QUARTUS_BIN)/quartus_cpf $(SOF_FILE) $@

# By serial: the CYC5000's programmer and the Alchitry's have the same USB ids.
program: $(SVF_FILE) assert-device
	$(OFL) -c ft2232 --busdev-num $$($(PROJECT_ROOT)/fpga/scripts/jtag_probe_map --busdev $(BOARD_ALIAS)) $(SVF_FILE)
	@echo "=== FPGA programmed: $(SVF_FILE) ==="

# Nothing is generated in-tree any more, so `clean` is quartus.mk's
# `quartus-clean`: remove build/<config>/.
clean: quartus-clean
