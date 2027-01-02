# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# ANY PRESET, WITH ANY SWITCHES, BUILT FOR ITS BOARD (status item 247).
#
#   make -C fpga/design CFG="wukongFullSmp"
#   make -C fpga/design CFG="xc7k325tSmp cores=4 debug=PICO_UART0"
#
# There is one recipe for each maker's tools. What it has to be told of a design --
# its top, the FPGA's part, its constraints, its DDR3 controller -- is in
# build/<config>/design.mk, which jop.generate.DesignFlowMain writes from the
# design itself; DesignFlowTest holds that to be there for every preset.
#
# FOR ANY USER: nothing of setup/ is read. The tools are found by
# fpga/scripts/find_tool.py, or named by $VIVADO_BIN and the like.
#
# The boards' own Makefiles are what these recipes were read out of. They stay for
# the lab, with their exercisers and flash images.
# ---------------------------------------------------------------------------

PROJECT_ROOT := ../..
REPO_ROOT    := $(abspath $(PROJECT_ROOT))
SCRIPTS      := $(REPO_ROOT)/fpga/scripts
.DEFAULT_GOAL := bitstream
# What a step has half made is no reason not to do it again.
.DELETE_ON_ERROR:

ifeq ($(strip $(CFG)),)
  $(error which design? make -C fpga/design CFG="<preset> [<switch>...]"; jop presets lists them)
endif

# The folder's name is Scala's to say (BuildLayout.configName). The script makes the
# microcode's tables first in a fresh clone: sbt does not compile without them.
CFG_NAME := $(shell $(SCRIPTS)/build_layout_dir $(CFG))
ifeq ($(CFG_NAME),)
  $(error no folder for "$(CFG)": build_layout_dir names its log above)
endif
CFG_DIR   := $(REPO_ROOT)/build/$(CFG_NAME)
DESIGN_MK := $(CFG_DIR)/design.mk

# WHEN THIS BEGAN, before a source is looked at; what is built gets this time at the end. So jop sees
# what was changed while the tools ran as newer than the design, which it is. make begins anew when it
# has made design.mk, and that is no later beginning.
BEGAN     := $(CFG_DIR)/.began
ifeq ($(MAKE_RESTARTS)$(findstring n,$(firstword -$(MAKEFLAGS))),)
  ifneq ($(filter bitstream,$(or $(MAKECMDGOALS),bitstream)),)
    $(shell mkdir -p $(CFG_DIR) && touch $(BEGAN))
  endif
endif

JOP_FPGA_DIR := ../
include ../scala.mk
UCODE     := $(wildcard $(REPO_ROOT)/build/microcode/serial/mem_*.dat)

# make reads this file again once it has been made, and goes no further if it cannot be.
include $(DESIGN_MK)
$(DESIGN_MK): $(SCALA_SRC) $(UCODE_SCALA) $(BY_HAND)
	$(SCRIPTS)/one_sbt "runMain jop.generate.DesignFlowMain $(CFG)"
	@touch $@

# The program image, which is in the bitstream of a design whose memory is block RAM, and
# which is an input of the Verilog then: fpga/app.mk.
include ../app.mk
GEN_STAMP = $(CFG_DIR)/rtl/.generated
$(GEN_STAMP): $(SCALA_SRC) $(UCODE) $(UCODE_SCALA) $(GEN_APP_PREREQ) | $(GEN_APP_ORDER)
	$(SCRIPTS)/one_sbt "runMain jop.system.JopTopVerilog $(CFG) buildtree"
	@mkdir -p $(dir $@) && touch $@

# How long, how fast and how full, by the tools' last report.
SUMMARY = $(BUILD)/fit_summary.txt

# WHAT THE DESIGN IS, in eight digits: its Verilog and its memories' contents, its constraints, its FPGA,
# and this recipe. A bitstream is made anew when they change, and not when something in the
# repository is newer. They are in the bitstream too, as the chip's user code, by which
# jop knows what a board holds. RECIPE goes up when a step here changes what comes out.
RECIPE       := 1
FINGERPRINT   = $(CFG_DIR)/fingerprint
USER_CODE     = $$(cat $(FINGERPRINT))
$(FINGERPRINT): $(GEN_STAMP) $(DESIGN_MK) $(SCRIPTS)/fingerprint.py Makefile ../closure.mk
	@$(SCRIPTS)/fingerprint.py $@ "$(FLOW)" "$(PART)" "$(RECIPE)" "$(CLOSURE_DIRECTIVES)" "$(SEED)" -- \
	  $$(ls $(CFG_DIR)/rtl/$(TOP).v $(CFG_DIR)/rtl/$(TOP).v_*.bin $(CFG_DIR)/ip/*.tcl $(CFG_DIR)/ip/*.v $(if $(MIG_DIR),$(MIG_DIR)/mig.prj) $(CONSTRAINTS) $(TOLD_BY_NAME) 2>/dev/null)

.PHONY: bitstream where flow
# What is built, for a program to read.
where:
	@echo "=== $(BIT)"
	@echo "=== $(SUMMARY)"
flow:
	@echo "$(FLOW) $(TOP) $(PART)"

# ---- Vivado ----
ifeq ($(FLOW),vivado)

BUILD      = $(CFG_DIR)/vivado/build
BIT        = $(BUILD)/$(TOP).bit
GEN_XDC    = $(CFG_DIR)/vivado/design.xdc
# Made by one version of Vivado, and of no use to another.
MIG_IP    := $(if $(MIG_DIR),$(MIG_DIR)/vivado-$(shell $(SCRIPTS)/find_tool.py vivado --for $(PART) --version))
MIG_XCI    = $(if $(MIG_DIR),$(MIG_IP)/mig_7series_0/mig_7series_0.xci)
VIVADO_LOGS = $(CFG_DIR)/vivado/logs
# Its journal and log go where it is started, if it is not told.
VIVADO     = vivado=$$($(SCRIPTS)/find_tool.py vivado --for $(PART)) && mkdir -p $(VIVADO_LOGS) && \
             export LC_ALL=en_US.UTF-8 LANG=en_US.UTF-8 && $(1) \
             "$$vivado" -journal $(VIVADO_LOGS)/vivado.jou -log $(VIVADO_LOGS)/vivado.log -mode batch -source $(SCRIPTS)/$(2)

CONSTRAINTS = $(XDC) $(POST_SYNTH)

# What holds the cores at 100 MHz on a series 7: CLOSURE_DIRECTIVES.
include ../closure.mk

$(MIG_DIR)/mig.prj $(GEN_XDC): $(DESIGN_MK)

$(MIG_XCI): $(MIG_DIR)/mig.prj
	$(call VIVADO,JOP_MIG_PRJ=$< JOP_IP_DIR=$(MIG_IP) JOP_PART=$(PART),vivado_create_mig.tcl)

$(BIT): $(FINGERPRINT) $(MIG_XCI)
	@# A build whose constraints do not reach it fails at its very end.
	@test -n "$(strip $(XDC))" || { echo "$(CFG) has no constraint file: what does $(DESIGN_MK) say?" >&2; exit 1; }
	$(call VIVADO,JOP_USER_CODE=$(USER_CODE) JOP_TOP=$(TOP) JOP_PART=$(PART) JOP_BUILD_DIR=$(BUILD) \
	  JOP_RTL=$(CFG_DIR)/rtl/$(TOP).v JOP_BIN_GLOB='$(CFG_DIR)/rtl/$(TOP).v_*.bin' \
	  JOP_IP="$(MIG_XCI)" JOP_PLL_TCL="$$(ls $(CFG_DIR)/ip/*.tcl 2>/dev/null | tr '\n' ' ')" \
	  JOP_XDC="$(XDC)" JOP_POST_SYNTH_TCL="$(POST_SYNTH)" JOP_SUMMARY=$(CFG_DIR)/rtl/$(TOP).summary.txt $(CLOSURE_DIRECTIVES),vivado_build_nonproject.tcl)

else ifeq ($(FLOW),nextpnr)

# ---- yosys and nextpnr, for a Lattice ECP5 ----
BUILD    = $(CFG_DIR)/nextpnr
BIT      = $(BUILD)/$(TOP).bit
# LFE5U-25F-6BG381C: 25 thousand cells, speed 6, the package that nextpnr calls CABGA381.
ECP5_SIZE  := $(shell echo $(PART) | sed -n 's/^LFE5U-\([0-9]*\)F-.*/\1/p')
ECP5_SPEED := $(shell echo $(PART) | sed -n 's/^LFE5U-[0-9]*F-\([0-9]\)BG.*/\1/p')
ECP5_BALLS := $(shell echo $(PART) | sed -n 's/^LFE5U-[0-9]*F-[0-9]BG\([0-9]*\).*/\1/p')
SEED     ?= 1
TOOL       = tool=$$($(SCRIPTS)/find_tool.py $(1)) &&
include ../ecp5.mk

CONSTRAINTS = $(BUILD)/$(TOP).lpf

$(BUILD)/$(TOP).json: $(FINGERPRINT) $(ECP5_DP16KD)
	@$(call TOOL,yosys) test -n "$$tool" && mkdir -p $(BUILD)
	export PATH="$$(dirname $$($(SCRIPTS)/find_tool.py yosys)):$$PATH" && cd $(CFG_DIR)/rtl && \
	  $(call ecp5_synth,$(TOP),$(TOP).v $$(ls $(CFG_DIR)/ip/*.v),$@,$(BUILD)/yosys.log)

$(BUILD)/$(TOP).config: $(BUILD)/$(TOP).json
	$(call TOOL,nextpnr-ecp5) "$$tool" --$(ECP5_SIZE)k --package CABGA$(ECP5_BALLS) --speed $(ECP5_SPEED) \
	  --json $< --lpf $(BUILD)/$(TOP).lpf --seed $(SEED) --textcfg $@ > $(BUILD)/nextpnr.log 2>&1 || { tail -20 $(BUILD)/nextpnr.log; exit 1; }

$(BIT): $(BUILD)/$(TOP).config
	$(call TOOL,ecppack) "$$tool" --usercode $$(printf %d 0x$(USER_CODE)) --compress $< $@
	$(SCRIPTS)/design_summary.py nextpnr $(BUILD)/nextpnr.log $(SUMMARY)

else ifeq ($(FLOW),quartus)

# ---- Quartus ----
BUILD    = $(CFG_DIR)/quartus
REV     := design
# What openFPGALoader takes. The .sof is beside it, for quartus_pgm. Of a MAX 10 there is no .rbf,
# and Quartus's own .svf writes its flash too: max10_sram_svf.py takes that part out.
BIT      = $(BUILD)/output_files/$(REV).$(if $(filter 10M%,$(PART)),svf,rbf)
QUARTUS  = quartus=$$(dirname "$$($(SCRIPTS)/find_tool.py quartus $(if $(TOOL_VERSION),--exactly $(TOOL_VERSION)))") && test -x "$$quartus/quartus_sh" && cd $(BUILD) &&

CONSTRAINTS = $(BUILD)/$(REV).sdc $(BUILD)/setup_proj.tcl
# What setup_proj.tcl only names: the DDR2 controller's pins and its parameters.
TOLD_BY_NAME = $(BY_HAND)

$(BUILD)/$(REV).qsf: $(FINGERPRINT)
	$(QUARTUS) rm -f $(REV).qsf $(REV).qpf && "$$quartus/quartus_sh" -t setup_proj.tcl && \
	  printf '\nset_global_assignment -name USE_CHECKSUM_AS_USERCODE OFF\nset_global_assignment -name STRATIX_JTAG_USER_CODE %s\n' "$(USER_CODE)" >> $(REV).qsf

# Altera's SDRAM controller and its DDR2 one are not in the repository: they are Altera's. The
# first is taken out of an older Quartus that has it, the second is made by one.
SDRAM_IP := $(REPO_ROOT)/build/vendor-ip/altera_sdram_tri_controller/altera_sdram_tri_controller.v
$(SDRAM_IP):
	from=$$($(SCRIPTS)/find_tool.py quartus --having ip/altera/altera_sdram_tri_controller) && \
	  $(SCRIPTS)/fetch-altera-sdram-ip.sh "$$(dirname "$$(dirname "$$from")")" $(dir $@)

$(BUILD)/output_files/$(REV).sof: $(BUILD)/$(REV).qsf
	@if grep -q 'vendor-ip/altera_sdram_tri_controller' $(BUILD)/setup_proj.tcl; then $(MAKE) --no-print-directory CFG="$(CFG)" $(SDRAM_IP); fi
	@if grep -q 'fpga/a-e115fb-ddr2/ip/' $(BUILD)/setup_proj.tcl; then \
	  quartus=$$($(SCRIPTS)/find_tool.py quartus --exactly $(TOOL_VERSION)) && \
	  $(MAKE) --no-print-directory -C ../a-e115fb-ddr2 ip QUARTUS_DIR="$$(dirname "$$(dirname "$$quartus")")"; fi
	$(QUARTUS) for step in map fit asm sta; do "$$quartus/quartus_$$step" $(REV) || exit 1; done

$(BIT): $(BUILD)/output_files/$(REV).sof
	$(QUARTUS) $(if $(filter %.svf,$@),$(SCRIPTS)/max10_sram_svf.py "$$quartus/quartus_cpf","$$quartus/quartus_cpf" -c) $(BUILD)/output_files/$(REV).sof $@
	$(SCRIPTS)/design_summary.py quartus $(BUILD)/output_files/$(REV).sta.summary $(SUMMARY)

endif

bitstream: $(BIT)
	@test -n "$(FLOW)" || { echo "fpga/design: what $(CFG) is built by is not known" >&2; exit 1; }
	@sed -n 's|^ *Timing: *MET *(\(.*\))|=== $(CFG): built, and it meets its timing (\1)|p;s|^ *Timing: *VIOLATED *(\(.*\))|=== $(CFG): built, but it MISSES ITS TIMING (\1)|p' $(SUMMARY)
	@# For jop: Project.java reads it.
	@printf 'file=%s\nfingerprint=%s\ntiming=%s\nslack=%s\n' "$(BIT)" "$(USER_CODE)" "$$(grep -q 'Timing: *MET' $(SUMMARY) && echo met || echo missed)" \
	  "$$(sed -n 's/^ *Timing: *[A-Z]* *(\(.*\))/\1/p' $(SUMMARY))" > $(CFG_DIR)/bitstream.properties
	@touch -r $(BEGAN) $(CFG_DIR)/bitstream.properties
	@echo "=== $(BIT)"
