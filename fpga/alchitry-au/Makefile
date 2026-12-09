# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# JOP DDR3 — Alchitry Au V2 (XC7A35T-2FTG256 + DDR3)
#
#   make all       microcode + generate + ips + project + bitstream
#   make run       program + download + monitor
#   make full      all + run
#
# Flash boot (autonomous boot from SPI config flash) — see FLASH BOOT below:
#   make flash-programmer   build and load the UART flash programmer
#   make program-flash      write flash_image.bin over UART
#
# RETIRED 2026-08-26. Three flows and one dead twin went, with 14 of the 25
# Vivado Tcl scripts:
#
#  1. SMP (generate/project/bitstream/program/run-smp). `JopDdr3SmpTopVerilog`
#     was deleted by commit 7258661 on 2026-03-13 and there is no `auSmp`
#     preset to replace it — this board has only auSerial and auMinimal, and an
#     XC7A35T is the smallest part here anyway.
#  2. GC exerciser and 3. trace replayer — superseded as diagnostics; their
#     mains are still live but nothing has run them since the DDR3 bring-up.
#  4. SPI diagnostic, whose four build scripts included two (build_spi_diagnostic
#     and build_spi_diag_minimal) that no target ever referenced, alongside
#     program_exerciser and build_bitstream_flash_launch — also unreferenced.
#
# `Ddr3GcExerciserTop.scala`, `Ddr3TraceReplayerTop.scala` and
# `SpiDiagnosticTop.scala` are now built by nothing. They are left in place
# deliberately: deleting RTL is a separate decision from deleting the
# scaffolding around it.
# ---------------------------------------------------------------------------

SHELL := /usr/bin/env bash

# Where this host keeps Vivado: setup/host.toml, through ../host.mk (vivado.mk
# includes it below; both of these are expanded only when used).
VIVADO_HOME ?= $(call host_tool,vivado,$(VIVADO_VERSION),VIVADO_HOME)
RUN_VIVADO   = VIVADO_HOME=$(VIVADO_HOME) ./scripts/run_vivado.sh

PROJECT_ROOT  = ../..
ASM_DIR       = ../../asm

# CONVERTED 2026-08-26. The config directory, the RTL generation, the probe and
# the console come from ../vivado.mk and ../console.mk; the project and
# bitstream steps come from fpga/scripts/vivado_*.tcl. Four of this board's
# eleven Tcl scripts went.
#
# BAUD_RATE = 2000000 went too -- console.mk reads the rate the bitstream
# recorded rather than a constant that is only right until the preset changes.
# The console alias resolves by product string as well as vid:pid, because the
# Alchitry's FT2232H shares 0403:6010 with the CYC5000's Arrow blaster and an
# id-only match could return the Arrow's UART.
CFG          ?= auSerial
# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.

include ../vivado.mk

PART       := xc7a35tftg256-2
XDC        := $(CURDIR)/vivado/constraints
# The generated MIG IP lives under build/, board-scoped: one board's IP serves
# every configuration built from it, so build/<config>/ would be the wrong
# home. The tracked mig.prj INPUT stays at vivado/ip/. The clock IP is the
# design's (status item 173): generating the design writes its clk_wiz
# definition into build/<config>/ip/, and the project creates it
# (JOP_PLL_TCL). Until 2026-11-02 `make ips` made one clk_wiz_0 by hand.
IP         := $(PROJECT_ROOT)/build/ip/alchitry-au
# The flash programmer is a standalone top with its own config directory.
ABS_BUILD  := $(PROJECT_ROOT)/build/flashProgrammerDdr3/vivado/build

# SST26VF032B = 4 MB total; XC7A35T bitstream ~2.1 MB; offset at 2.25 MB
JOP_OFFSET   ?= 0x240000

.PHONY: all full run microcode generate ips project bitstream program \
        download monitor check-board find-serial-port \
        microcode-flash generate-flash project-flash bitstream-flash flash-image \
        flash-programmer program-flash clean

all:  microcode generate ips project bitstream
full: all run
run:  program download monitor

# microcode comes from vivado.mk -- this copy ran `asm serial`, which leaves
# FlashJumpTableData ungenerated and breaks a cold build.


# EACH STEP NAMES WHAT IT IS BUILT FROM (status item 107). `all` lists
# microcode, generate, ips, project and bitstream in order, and `bitstream`
# and `ips` had no prerequisites: right when make ran them left to right, but
# a list is not an order under make -j, where Vivado could open a project
# another job was still creating, or create one before its MIG existed.
#
# The MIG is a FILE now, remade when its tracked inputs change: `ips`
# regenerated it -- minutes of Vivado -- on every call, which would have made
# `project` depending on it cost that too. `make -B ips` forces it.
MIG_XCI    := $(IP)/mig_7series_0/mig_7series_0.xci

ips: $(MIG_XCI)

$(MIG_XCI): vivado/ip/mig.prj vivado/tcl/create_mig.tcl
	$(RUN_VIVADO) vivado/tcl/create_mig.tcl
	@echo "=== MIG IP generated ==="

# THE XDC IS GENERATED (status items 149, 153), from the config the RTL comes
# from, so it rides on the same stamp. This flow read the tracked
# alchitry_au_v2.xdc, which has no create_clock: `clk` was no clock at all,
# 197 register pins had none, and the build reported MET over what was left.
# The generated file clocks it (sys_clk) and declares its domain asynchronous
# (item 159). The tracked file stays: the flash programmer reads it, and
# ConstraintDriftTest holds the generated pins to it. ABSOLUTE path: the
# recipe runs from the repo root.
GEN_XDC    = $(VIVADO_PRJ)/alchitry_au_v2.xdc
$(GEN_XDC): $(GEN_STAMP)
	cd $(PROJECT_ROOT) && sbt "runMain jop.generate.XdcGeneratorMain $(CFG) --write $(abspath $(GEN_XDC))"

project: $(GEN_STAMP) $(GEN_XDC) $(MIG_XCI)
	JOP_PROJ=jop_ddr3 JOP_PART=$(PART) JOP_TOP=JopDdr3Top \
	  JOP_BUILD_DIR=$(CFG_DIR)/vivado/build \
	  JOP_RTL=$(CFG_DIR)/rtl/JopDdr3Top.v \
	  JOP_BIN_GLOB='$(CFG_DIR)/rtl/JopDdr3Top*.bin' \
	  JOP_XDC=$(GEN_XDC) \
	  JOP_IP=$(MIG_XCI) \
	  JOP_PLL_TCL="$(wildcard $(CFG_DIR)/ip/*.tcl)" \
	  JOP_IP_GEN_TARGET=yes JOP_GEN_HINT="run: make generate" \
	  $(RUN_VIVADO) $(CREATE_TCL)

# Builds the project `project` creates, so it depends on that step: a project
# is created per call (the step is phony, as on the Wukong), and the build
# must not open it before it exists.
#
# ON THE CLOSURE DIRECTIVES (status item 203), as the Wukong's JOP flows are.
# This was the one JOP flow on Vivado's defaults, and at 100 MHz the defaults
# are a coin toss: item 153's builds missed setup inside the core (-0.258, then
# -0.145 ns); at ce37f84b the defaults met by +0.091 ns, and the defaults with
# only the placer changed to Explore MISSED by -0.212 ns over 16 endpoints. On
# these, every one of six runs met (placer and synthesis directives varied,
# four distinct results, +0.047 to +0.261 ns). The margin is thin: the cone
# is decode -> the stack cache's bank check -> the pipeline's freeze enable
# -> the microcode ROM's address, so read the routed report of every build.
bitstream: project
	JOP_PROJ=jop_ddr3 JOP_BUILD_DIR=$(CFG_DIR)/vivado/build \
	  $(CLOSURE_DIRECTIVES) \
	  JOP_BIT=JopDdr3Top.bit \
	  JOP_SUMMARY=$(CFG_DIR)/rtl/JopDdr3Top.summary.txt \
	  $(RUN_VIVADO) $(PRJ_TCL)

# Through the unit's probe and loader, as every Vivado board loads and as
# hw_verify always loaded this one (vivado.mk's program-bit). Until 2026-11-03
# this ran program_bitstream.tcl through Vivado's hw_server, which took the
# first JTAG target it listed -- refusing a second, not selecting this one.
program:
	$(MAKE) program-bit BIT_FILE=$(CFG_DIR)/vivado/build/jop_ddr3/jop_ddr3.runs/impl_1/JopDdr3Top.bit


check-board:
	./scripts/check_board.sh

find-serial-port: $(UNIT_DESC)
	./scripts/find_alchitry_ports.sh --serial $(CONSOLE_ALIAS)

# --------------------------------------------------------------------------
# FLASH BOOT — the programmer works; the image it programs cannot be built
#
# This board booted autonomously from SPI flash in March 2026 and
# docs/boards/flash-boot-artix7.md still records every milestone as Done,
# including "Autonomous boot after power-cycle".
#
# It has been unbuildable since 2026-03-13. Commit 7258661 ("Remove IoConfig
# and legacy tops JopSdramTop/JopDdr3Top") deleted JopDdr3Top.scala, which
# carried `JopDdr3FlashTopVerilog` -- the main that generated the flash-boot
# top. The refactor moved every SERIAL flow to JopTopVerilog preset names and
# provided no flash equivalent: NO JopConfig preset anywhere sets
# `bootMode = BootMode.Flash`. The capability was removed as collateral and
# nothing noticed, because no CI job builds an FPGA and the targets stayed.
#
# Everything else survived intact: asm/Makefile still builds flash microcode in
# its `all` (build/microcode/flash/ is populated right now), MicrocodePaths is
# keyed on the mode, the XDC and the Tcl are here, and the UART flash
# programmer below is live and unaffected.
#
# The fix is a preset, not a Makefile: an `auFlash` with bootMode Flash, which
# would restore this board and the EP4CGX150 (whose JopCfgFlashTopVerilog went
# in the same commit) together. Tracked as status item 82.
# --------------------------------------------------------------------------

microcode-flash:
	cd $(ASM_DIR) && $(MAKE) flash-alchitry
	@echo "=== Flash microcode generated (Artix-7, offset $(JOP_OFFSET)) ==="

generate-flash:
	@echo "BLOCKED: flash boot needs a JopConfig preset with bootMode = BootMode.Flash." >&2
	@echo "  JopDdr3FlashTopVerilog was deleted by 7258661 (2026-03-13) and nothing" >&2
	@echo "  replaced it. See the FLASH BOOT note in this Makefile and status item 82." >&2
	@exit 1

# Both depend on generate-flash so they FAIL with the item 82 explanation
# rather than quietly building whatever RTL happens to be in spinalhdl/generated
# -- which, now that the main flow writes to build/auSerial/, would be stale
# bytes from before the conversion. These two scripts are also the only pair
# left unconverted: build_bitstream_flash.tcl is a third shape (it opens a
# project but runs the non-project command sequence inside it, plus
# write_cfgmem), and converting a flow that cannot run is work on dead code.
project-flash: generate-flash
	$(RUN_VIVADO) vivado/tcl/create_project_flash.tcl

bitstream-flash: generate-flash
	$(RUN_VIVADO) vivado/tcl/build_bitstream_flash.tcl

flash-image:
	python3 ../scripts/make_flash_image.py --no-bitrev \
		vivado/build/jop_flash.bin $(JOP_FILE) \
		vivado/build/flash_image.bin --jop-offset $(JOP_OFFSET)

# The UART flash programmer itself — LIVE. Vivado cannot program an
# SST26VF032B, so the FPGA is loaded with a bitstream that does it over UART.
# LIVE, and the half of flash boot that still works. Vivado cannot program an
# SST26VF032B, so the FPGA is loaded with a bitstream that does it over UART.
# Its RTL still generates in-tree: FlashProgrammerDdr3Top is a standalone top,
# not a JopConfig preset, so it has no config directory to belong to.
FLASH_PRG_RTL = $(PROJECT_ROOT)/build/flashProgrammerDdr3/rtl

flash-programmer:
	cd $(PROJECT_ROOT) && sbt "runMain jop.system.FlashProgrammerDdr3TopVerilog"
	JOP_PROJ=flash_programmer JOP_PART=$(PART) JOP_TOP=FlashProgrammerDdr3Top \
	  JOP_BUILD_DIR=$(ABS_BUILD) \
	  JOP_RTL=$(CURDIR)/$(FLASH_PRG_RTL)/FlashProgrammerDdr3Top.v \
	  JOP_XDC="$(XDC)/alchitry_au_v2.xdc $(XDC)/flash.xdc" \
	  JOP_GEN_HINT="run: make flash-programmer" \
	  $(RUN_VIVADO) $(CREATE_TCL)
	JOP_PROJ=flash_programmer JOP_BUILD_DIR=$(ABS_BUILD) \
	  JOP_BIT=FlashProgrammerDdr3Top.bit \
	  $(RUN_VIVADO) $(PRJ_TCL)
	$(MAKE) program-bit BIT_FILE=$(ABS_BUILD)/flash_programmer/flash_programmer.runs/impl_1/FlashProgrammerDdr3Top.bit

program-flash: $(UNIT_DESC)
	sudo python3 ../scripts/flash_program.py --sst26 \
		vivado/build/flash_image.bin --port $(SERIAL_PORT) -v

clean:
	rm -rf vivado/build .Xil Xil *.jou *.log *.str
