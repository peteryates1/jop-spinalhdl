# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# The Vivado flow, once. Sibling of quartus.mk.
#
# The board sets:
#   PROJECT_ROOT   path to the repo root
#   CFG            preset invocation, e.g. wukongDdr3 or "wukongSmp cores=4"
# The probe (BOARD_ALIAS), the loader (LOADER) and the console (CONSOLE_ALIAS)
# are the unit's, from fpga/unit.mk (status item 173), not the board's.
# and may set:
#   VIVADO_VERSION default 2025.2; VIVADO_BIN defaults to that version's
#                  vivado where this host keeps it (setup/host.toml, ../host.mk)
#   GEN_MAIN       generator main, default jop.system.JopTopVerilog
#   GEN_ARGS       its arguments, default "$(CFG) buildtree"
#
# REWRITTEN 2026-08-26. The first version wrapped a per-board BUILD_TCL and a
# BITSTREAM name, which is the wrong shape now that the build itself lives in
# fpga/scripts/vivado_build_{project,nonproject}.tcl. What is genuinely shared
# is what remains here: resolving the config directory, generating the RTL once
# per change, programming by serial, and the console.
#
# It was also included by NO board for two days -- written for the two Xilinx
# boards and then never wired up, so nothing exercised it. A shared include
# nobody includes is indistinguishable from a broken one.
#
# WHY THE CONFIG DIRECTORY COMES FROM SCALA. `wukongSmp cores=4` lands in
# build/wukongSmp-cores4. The Wukong Makefile used to spell such a name out, as
#     DDR3_SMP_DIR = $(REPO_ROOT)/build/wukongSmp-$(DDR3_SMP_CORES)
# -- a second copy of BuildLayout.configName's sanitising rules, in Make. Two
# copies of a naming rule stay in step until the day they do not, and the
# failure is a path that silently points at a stale directory or none at all.
# BuildLayoutMain is asked instead.
# ---------------------------------------------------------------------------

# VIVADO CARRIES ITS OWN LOG PATHS. Vivado writes vivado.jou and vivado.log
# into its WORKING DIRECTORY, which for these flows is the board directory --
# 36 files and 2.7 MB of them had accumulated across four boards, plus a set at
# the repo root. Same disease as everything else here: output landing in the
# source tree because nothing told it otherwise. `-journal`/`-log` must precede
# `-mode`, which is why they are folded into the command rather than appended
# at each of the dozen call sites.
# This file's directory, taken before any include: an include appends to
# MAKEFILE_LIST, so `lastword` names this file only until then.
JOP_FPGA_DIR := $(dir $(lastword $(MAKEFILE_LIST)))
include $(JOP_FPGA_DIR)../host.mk
VIVADO_VERSION ?= 2025.2
VIVADO_BIN   ?= $(call host_tool,vivado,$(VIVADO_VERSION),VIVADO_BIN)/bin/vivado
VIVADO_LOGS   = $(PROJECT_ROOT)/build/vivado-logs
VIVADO        = $(shell mkdir -p $(VIVADO_LOGS)) $(VIVADO_BIN) \
                -journal $(VIVADO_LOGS)/vivado.jou -log $(VIVADO_LOGS)/vivado.log
VIVADO_ENV   ?= export LC_ALL=en_US.UTF-8 LANG=en_US.UTF-8

# A bare preset is a Scala identifier, so sanitising it is the identity and
# costs no call; only a multi-argument invocation pays for the sbt round trip.
ifeq ($(words $(CFG)),1)
  CFG_NAME := $(CFG)
else
  # Through the script, which makes the microcode tables first on a fresh
  # clone: sbt cannot compile without them (status item 204).
  CFG_NAME := $(shell $(PROJECT_ROOT)/fpga/scripts/build_layout_dir $(CFG))
  ifeq ($(CFG_NAME),)
    $(error BuildLayoutMain produced no directory for CFG="$(CFG)" -- build_layout_dir named its log above)
  endif
endif

CFG_DIR     = $(PROJECT_ROOT)/build/$(CFG_NAME)
include $(JOP_FPGA_DIR)unit.mk
VIVADO_PRJ  = $(CFG_DIR)/vivado
VIVADO_BUILD= $(VIVADO_PRJ)/build

# A STAMP, not the .v: the entity name is derived from the config, so naming
# the file here would restate config in Make and be wrong for every SMP build.
GEN_STAMP   = $(CFG_DIR)/rtl/.generated
# SCALA_SRC: every sbt project's sources (fpga/scala.mk).
include $(JOP_FPGA_DIR)scala.mk
UCODE      := $(wildcard $(PROJECT_ROOT)/build/microcode/serial/mem_*.dat)

# UCODE_SCALA, the microcode tables sbt compiles, and the rule that makes them:
# fpga/scala.mk.

# THE PROGRAM IMAGE, and whether the RTL depends on it: fpga/app.mk. It is
# built for every preset, and is an input of the RTL only when the bitstream
# contains it (status item 102).
include $(JOP_FPGA_DIR)app.mk


GEN_ARGS    ?= $(CFG) buildtree

# The shared Vivado scripts. The board passes the design's fields to these
# rather than keeping its own copy of the flow -- see their headers.
CREATE_TCL  = $(PROJECT_ROOT)/fpga/scripts/vivado_create_project.tcl
PRJ_TCL     = $(PROJECT_ROOT)/fpga/scripts/vivado_build_project.tcl
NP_TCL      = $(PROJECT_ROOT)/fpga/scripts/vivado_build_nonproject.tcl

# THE CLOSURE DIRECTIVES, once: what holds the JOP core at 100 MHz on an
# Artix-7. Both build scripts apply them -- the non-project one as arguments,
# the project one as run properties (status item 203, which found the Au's
# project flow on Vivado's defaults while the Wukong's passed these). The
# Wukong and the i9+ each carried a copy of this line until then.
# .github/scripts/check-vivado-directives.sh holds every flow that must close
# to exactly this set, and every script to reading what it is passed.
CLOSURE_DIRECTIVES := JOP_SYNTH_DIRECTIVE=PerformanceOptimized JOP_SYNTH_RETIMING=yes \
                      JOP_OPT_DIRECTIVE=Explore JOP_PLACE_DIRECTIVE=ExtraTimingOpt \
                      JOP_PHYS_OPT_DIRECTIVE=AggressiveExplore JOP_ROUTE_DIRECTIVE=AggressiveExplore

.PHONY: generate program-bit vivado-clean microcode

# The Vivado side had NO microcode rule, so a cold build of a Vivado board
# failed before it reached Vivado at all. See the long note in quartus.mk for
# why this is `all` and not `serial`: every sbt compile needs all three
# variants generated, regardless of which one the board boots from.
# Through the tables' rule (fpga/scala.mk), not a second call of the
# assembler: the stamp depends on the same files, and two routes into asm ran
# it twice at once under a cold `make -j all` (status item 201).
microcode: $(UCODE_SCALA)
	@echo "=== Microcode in $(PROJECT_ROOT)/build/microcode ==="

$(GEN_STAMP): $(SCALA_SRC) $(UCODE) $(UCODE_SCALA) $(GEN_APP_PREREQ) | $(GEN_APP_ORDER)
	cd $(PROJECT_ROOT) && sbt "runMain $(GEN_MAIN) $(GEN_ARGS)"
	@mkdir -p $(dir $@) && touch $@

generate: $(GEN_STAMP)
	@echo "=== Generated into $(CFG_DIR)/rtl ==="

# Resolved by SERIAL. More than one dirtyJtag probe is attached to this host, so
# a bare `-c dirtyJtag` takes whichever enumerated first -- i.e. possibly
# another board. Needs the PATCHED openFPGALoader in /usr/local/bin; a bogus
# `--busdev-num 099:099` must FAIL for the selection to mean anything.
BUSDEV ?= --busdev-num $(shell $(PROJECT_ROOT)/fpga/scripts/jtag_probe_map --busdev $(BOARD_ALIAS))

# The board sets BIT_FILE for the flow being programmed; a board with several
# flows re-enters this with a different one rather than repeating the command.
# The PATCHED loader also starts CFG_IN 16 TCK after INIT, and refuses the
# load if the FPGA has already configured itself from flash. Stock v1.1.1
# waits 120,000 TCK, which is 240 ms on dirtyJtag. A fast flash image (the
# Colorlight i9+ idle image, ~55 ms) finishes first, and the bitstream lands
# on a running FPGA: `done 1`, but no flip-flop starts from INIT. See
# bringup/colorlight-db-i9plus-eth/README.md.
#
# THE LOADER IS THE UNIT'S TOO (fpga/unit.mk): `-c dirtyJtag` for the Picos,
# `-b alchitry_au` for the Au's FT2232H. It was `-c $(LOADER_CABLE)`, default
# dirtyJtag -- a second copy of setup/units.toml, and wrong for the one Vivado
# unit not on a dirtyJtag probe, so until 2026-11-03 the Au loaded through
# Vivado's hw_server instead, taking whichever target that listed first.
program-bit: $(UNIT_DESC)
	@test -n "$(BOARD_ALIAS)" || { echo "make: no unit has a probe for CFG=$(CFG) (setup/units.toml)" >&2; exit 1; }
	@test -n "$(LOADER)" || { echo "make: the unit for CFG=$(CFG) names no openFPGALoader board or cable (setup/units.toml)" >&2; exit 1; }
	sudo openFPGALoader $(LOADER) $(BUSDEV) $(BIT_FILE)
	@echo "=== programmed: $(BIT_FILE) ==="

vivado-clean:
	rm -rf $(CFG_DIR)

# Must come after CFG_DIR is defined -- it reads the build's own summary for
# the baud rather than trusting a Makefile constant. See its header, status 70.
include $(JOP_FPGA_DIR)console.mk

# Lets a board ask for another flow's config directory without restating
# BuildLayout's naming rules in Make.
.PHONY: print-cfg-dir
print-cfg-dir:
	@echo $(CFG_DIR)

