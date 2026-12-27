# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# JOP on the fpga-db-colorlight-i5 base board -- its SECOND unit -- with a
# Colorlight i5 v7.0 (ECP5), from the module's 8 MB SDRAM. Open-source flow:
# yosys -> nextpnr-ecp5 -> ecppack -> openFPGALoader.
#
#   make               generate RTL + LPF + PLL, then synthesise, place, pack
#   make program       --assert-device, then load the .bit into SRAM through
#                      the unit's RP2040-STAMP (dirtyJtag); volatile
#   make download      send HelloWorld.jop over the stamp's CDC0 (console.mk)
#   make monitor | reset | redownload
#
# With Ethernet (RJ1, RGMII at 100 Mb/s through jop.io.Rgmii100 on ECP5
# output cells): CFG=colorlightDbI5Eth on each of the above.
#
# This is ../colorlight-i5 (the i5 on its ext board) with the base board's
# stamp in place of the DAPLink: the same generators, toolchain and PLL. The
# preset carries the rest -- the console and parking on SODIMM pins, the reset
# button, the PHY. The module's flash holds ../bringup/colorlight-i5-idle; a
# power cycle returns to it.
# ---------------------------------------------------------------------------
CFG           ?= colorlightDbI5Sdram
# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.
TOP           := JopSdramI5Top

ROOT          := ../..
PROJECT_ROOT   = ../..
# Assigned before any rule uses them: Make expands a rule's prerequisites when
# it reads the rule (see ../colorlight-i5/Makefile).
# A preset alone is its folder's name; with switches ("colorlightDbI5Sdram debug") the
# build says what that is.
ifeq ($(words $(CFG)),1)
  CFG_NAME    := $(CFG)
else
  CFG_NAME    := $(shell $(ROOT)/fpga/scripts/build_layout_dir $(CFG))
  ifeq ($(CFG_NAME),)
    $(error no folder for "$(CFG)" -- build_layout_dir named its log above)
  endif
endif
CFG_DIR       := $(ROOT)/build/$(CFG_NAME)
include ../unit.mk
include ../ecp5.mk
GENDIR        := $(CFG_DIR)/rtl
BUILD         := $(CFG_DIR)/nextpnr
LPF           := $(BUILD)/$(TOP).lpf
BIT           := $(BUILD)/$(TOP).bit
SCRIPTS       := $(ROOT)/fpga/scripts

DEVICE        := --25k
PACKAGE       := CABGA381
SPEED         := 6
SEED          := 1

# The first rule below is $(APP)'s, and the first rule is make's default goal:
# without this a bare `make` builds only the Java app.
.DEFAULT_GOAL := all

# Built here, not assumed -- ASK EVERY TIME, as in ../colorlight-i5/Makefile.
APP           := $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop
$(APP): FORCE
	cd $(ROOT)/java && $(MAKE) all JOP_PRESET="$(CFG)" BUILDTREE=1

.PHONY: all generate synth pnr bitstream program clean FORCE

all: bitstream

# --- 1. SpinalHDL -> Verilog, the LPF and the PLL, all from the preset -------
generate: $(APP)
	cd $(ROOT) && sbt "runMain jop.system.JopTopVerilog $(CFG) buildtree"
	cd $(ROOT) && sbt "runMain jop.generate.LpfGeneratorMain $(CFG) --write build/$(CFG_NAME)/nextpnr/$(TOP).lpf"
	cd $(ROOT) && sbt "runMain jop.generate.PllGenMain $(CFG) --module pll_jop_i5 --out build/$(CFG_NAME)/ip"

# SCALA_SRC: every sbt project's sources.
include ../scala.mk
UCODE     := $(wildcard $(ROOT)/build/microcode/serial/mem_*.dat)
$(GENDIR)/$(TOP).v: $(SCALA_SRC) $(UCODE) $(UCODE_SCALA)
	$(MAKE) generate

# --- 2. Synthesis: in $(GENDIR), where the $readmemb files are, with the block
# RAM's clock-to-out (../ecp5.mk, status item 175) ----------------------------
$(BUILD)/$(TOP).json: $(GENDIR)/$(TOP).v $(ECP5_DP16KD)
	mkdir -p $(BUILD)
	cd $(GENDIR) && $(call ecp5_synth,$(TOP),$(TOP).v $(abspath $(CFG_DIR))/ip/pll_jop_i5.v,$(abspath $(BUILD))/$(TOP).json,$(abspath $(BUILD))/yosys.log)

synth: $(BUILD)/$(TOP).json

# --- 3. Place and route ------------------------------------------------------
$(BUILD)/$(TOP).config: $(BUILD)/$(TOP).json
	nextpnr-ecp5 $(DEVICE) --package $(PACKAGE) --speed $(SPEED) \
	    --json $< --lpf $(LPF) --seed $(SEED) --textcfg $@ \
	    > $(BUILD)/nextpnr.log 2>&1 || { tail -20 $(BUILD)/nextpnr.log; exit 1; }

pnr: $(BUILD)/$(TOP).config

# --- 4. Bitstream -------------------------------------------------------------
$(BIT): $(BUILD)/$(TOP).config
	ecppack --compress $< $@

# Post-route figures only: nextpnr prints an estimate after placement as well.
bitstream: $(BIT)
	@echo "--- timing (post-route) ---"
	@sed -n '/Routing complete/,$$p' $(BUILD)/nextpnr.log | grep -E 'Max frequency'
	@echo "--- utilisation ---"
	@grep -E "(TRELLIS_COMB|TRELLIS_FF|DP16KD|MULT18X18D|EHXPLLL):" $(BUILD)/nextpnr.log | tail -6

# --- 5. Program (SRAM) through the stamp, selected by SERIAL ------------------
# --assert-device first: it proves the probe reaches an ECP5 (41111043) before
# anything is sent. The patched openFPGALoader in /usr/local/bin honours
# --busdev-num for dirtyJtag; two stamps are attached to this host.
program: $(BIT) $(UNIT_DESC)
	@test -n "$(BOARD_ALIAS)" || { echo "make: no unit has a probe for CFG=$(CFG) (setup/units.toml)" >&2; exit 1; }
	$(SCRIPTS)/jtag_probe_map --assert-device $(BOARD_ALIAS)
	sudo openFPGALoader -c dirtyJtag --busdev-num $$($(SCRIPTS)/jtag_probe_map --busdev $(BOARD_ALIAS)) $(BIT)
	@echo "=== programmed: $(BIT) ==="

# Guarded: `make clean CFG=` would otherwise remove the whole build tree.
clean:
	@test -n "$(strip $(CFG))" || { echo "CFG is empty -- refusing to remove $(CFG_DIR)"; exit 1; }
	rm -rf $(CFG_DIR)

# download / redownload / reset / monitor: the console by alias, the baud from
# the build's own summary.
include ../console.mk

FORCE:
