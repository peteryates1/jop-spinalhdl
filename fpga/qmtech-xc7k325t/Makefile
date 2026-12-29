# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# QMTECH XC7K325T development board: JOP on DDR3.
#
#   make create-ip   # the MIG IP, once
#   make             # Verilog and bitstream
#   make temp        # the chip's temperature and supplies, over JTAG
#   make program
#   make download    # the application, over the serial console
#   make monitor
#
# The chip has a SMALL HEAT SINK: the build ends with Vivado's power estimate,
# and the bitstream makes the FPGA shut down when it overheats
# (constraints/board.xdc).

REPO_ROOT    := $(shell cd ../.. && pwd)
PROJECT_ROOT = ../..

# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.
CFG          ?= xc7k325tDdr3

# 2025.2 on this host has no Kintex-7 device files, and its free edition did
# not cover the XC7K325T; 2026.2's Basic licence does.
VIVADO_VERSION ?= 2026.2

include ../vivado.mk

PART      := xc7k325tffg676-1
IP_DIR    := $(REPO_ROOT)/build/ip/qmtech-xc7k325t
MIG_XCI   := $(IP_DIR)/mig_7series_0/mig_7series_0.xci
XDC_GEN    = $(CFG_DIR)/vivado/qmtech_xc7k325t.xdc
BOARD_XDC := $(CURDIR)/constraints/board.xdc
BIT_FILE   = $(CFG_DIR)/vivado/build/JopDdr3K325Top.bit

.DEFAULT_GOAL := all
.PHONY: all create-ip xdc build program temp clean

all: build

create-ip:
	$(VIVADO_ENV) && $(VIVADO) -mode batch -source vivado/tcl/create_mig.tcl

xdc: generate
	cd $(REPO_ROOT) && sbt "runMain jop.generate.XdcGeneratorMain $(CFG) --write build/$(CFG_NAME)/vivado/$(notdir $(XDC_GEN))"

build: xdc
	$(VIVADO_ENV) && JOP_TOP=JopDdr3K325Top JOP_PART=$(PART) \
	  JOP_BUILD_DIR=$(CFG_DIR)/vivado/build \
	  JOP_RTL=$(CFG_DIR)/rtl/JopDdr3K325Top.v \
	  JOP_IP=$(MIG_XCI) \
	  JOP_PLL_TCL="$(wildcard $(CFG_DIR)/ip/*.tcl)" \
	  JOP_XDC="$(XDC_GEN) $(BOARD_XDC)" \
	  $(CLOSURE_DIRECTIVES) \
	  JOP_SUMMARY=$(CFG_DIR)/rtl/JopDdr3K325Top.summary.txt \
	  $(VIVADO) -mode batch -source $(NP_TCL)

program: program-bit

temp:
	openFPGALoader $(LOADER) $(BUSDEV) --read-xadc

clean: vivado-clean
