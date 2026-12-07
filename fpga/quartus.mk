# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# The Quartus flow, once.
#
# Included by every converted Altera board Makefile. The board sets what is
# genuinely board-specific -- which preset, which revision name, how to program,
# which console -- and inherits the rest.
#
# WHY THIS EXISTS. The same six rules were hand-copied into the EP4CGX150, the
# SDRAM-test and the CYC5000 Makefiles, and the copies drifted: one named
# $(QP).cdf where QP was fixed at jop_sdram, so `make program REV=jop_dbfpga`
# programmed the WRONG BITSTREAM. That is the failure mode a shared include
# removes.
#
# The board must set before including:
#   PROJECT_ROOT   path to the repo root
#   CFG            preset invocation, e.g. ep4cgx150Serial or "ep4cgx150Smp 4"
#   REV            Quartus revision name, e.g. jop_sdram
# and may set:
#   QUARTUS_VERSION  default 25.1; QUARTUS_DIR defaults to where this host
#                  keeps that version (setup/host.toml, through ../host.mk)
# The probe (BOARD_ALIAS) and console (CONSOLE_ALIAS) are NOT the board's to
# set: they are the unit's, and fpga/unit.mk gets them (status item 173). A
# design no unit covers has neither, and assert-device skips.
#   GEN_MAIN       generator main, default jop.system.JopTopVerilog
#   GEN_ARGS       its arguments, default "$(CFG) buildtree"
#   GEN_MAKES_PROJECT  yes if GEN_MAIN also writes setup_proj.tcl and the .sdc
# ---------------------------------------------------------------------------

# This file's directory, taken before any include: an include appends to
# MAKEFILE_LIST, so `lastword` names this file only until then.
JOP_FPGA_DIR := $(dir $(lastword $(MAKEFILE_LIST)))
include $(JOP_FPGA_DIR)../host.mk
QUARTUS_VERSION ?= 25.1
QUARTUS_DIR ?= $(call host_tool,quartus,$(QUARTUS_VERSION),QUARTUS_DIR)
QUARTUS_BIN  = $(QUARTUS_DIR)/bin

# The config directory name comes from BuildLayout, never from a second copy of
# its sanitising rules here. A bare preset is a Scala identifier, so sanitising
# it is the identity and costs no call; only a multi-argument invocation pays.
ifeq ($(words $(CFG)),1)
  CFG_NAME := $(CFG)
else
  CFG_NAME := $(shell cd $(PROJECT_ROOT) && sbt "runMain jop.generate.BuildLayoutMain $(CFG)" 2>/dev/null \
                | sed -n 's|^\[info\] build/\(.*\)$$|\1|p' | tail -1)
  ifeq ($(CFG_NAME),)
    $(error BuildLayoutMain produced no directory for CFG="$(CFG)")
  endif
endif

CFG_DIR      = $(PROJECT_ROOT)/build/$(CFG_NAME)
include $(JOP_FPGA_DIR)unit.mk
QUARTUS_PRJ  = $(CFG_DIR)/quartus
SOF_FILE     = $(QUARTUS_PRJ)/output_files/$(REV).sof

# A STAMP, not the .v: the entity name is derived from the config (JopSdramTop
# at one core, JopSmpSdramTop at two or more), so naming the file here would
# restate config in Make and be wrong for every SMP build.
GEN_STAMP    = $(CFG_DIR)/rtl/.generated
# SCALA_SRC: every sbt project's sources (fpga/scala.mk).
include $(JOP_FPGA_DIR)scala.mk
UCODE       := $(wildcard $(PROJECT_ROOT)/build/microcode/serial/mem_*.dat)

# UCODE_SCALA, the microcode tables sbt compiles, and the rule that makes them:
# fpga/scala.mk.

# THE EMBEDDED PROGRAM. A `BootMode.Simulation` design boots from a preloaded
# image, so the .jop is baked into the bitstream. Nothing in any board flow built
# it, so those designs could not be built from a clean clone at all. They only
# worked because someone had once run `make -C java all` WITHOUT BUILDTREE,
# leaving the artefact in the source tree. Building it here, into
# build/<config>/java, is what lets the source tree hold no build products.
#
# Cheap when up to date, and it is the same file console.mk downloads, so
# `make all && make download` now works from cold.
# Smallest is a STAMP, not necessarily the app this config embeds: `java all`
# builds Smallest, Small and InterruptTest in one pass, so depending on one of
# them gets all of them. Which app a preset actually bakes in is decided in
# JopTopVerilog (`appRel`) and is deliberately not restated here -- that mapping
# is configuration, and configuration lives in the Scala.
# ONLY FOR PRESETS. A standalone top -- an exerciser, a flash programmer --
# has no JopConfig preset behind it, so `make -C java ... JOP_PRESET=<cfg>`
# cannot resolve one and ConstGeneratorMain fails; and it embeds no program
# anyway. Keyed off the generator because that is exactly what distinguishes
# the two: JopTopVerilog builds a preset, anything else builds a standalone
# top.
# THE DEFAULT MUST PRECEDE THE ifeq BELOW. Make evaluates conditionals at parse
# time in file order, so testing GEN_MAIN before its `?=` runs compares against
# an EMPTY value: every preset board fell to the else branch, JOP_APP_FILE came
# out empty, and the rule that builds the demo .jop never became a prerequisite
# of anything. Silently -- the builds all succeeded, and only `make download`
# failed, much later, on a file nothing had created.
GEN_MAIN          ?= jop.system.JopTopVerilog
ifeq ($(GEN_MAIN),jop.system.JopTopVerilog)
JOP_APP_FILE = $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop
else
JOP_APP_FILE =
endif

# ASK EVERY TIME -- the same reasoning as config.mk's `tools-fresh`.
#
# This was a file target with NO prerequisites: once the .jop existed, make
# never re-entered java/ again, so a JOPizer change, a runtime change or a new
# Const.java was compiled into nothing and the bitstream shipped the PREVIOUS
# image. That is status item 140's defect one level out, and it is worse here
# because the stale image is baked into a bitstream rather than merely linked.
#
# FORCE rather than a prerequisite list: the inputs are the whole Java tree and
# the generated Const.java, and enumerating them here would be a second copy of
# java/'s own dependency graph. The sub-make is incremental, so the cost when
# nothing changed is one sbt start, against a board build measured in minutes.
$(JOP_APP_FILE): FORCE
	cd $(PROJECT_ROOT)/java && $(MAKE) all JOP_PRESET="$(CFG)" BUILDTREE=1


.PHONY: generate constraints build program-sof assert-device quartus-clean microcode altera-sdram-ip

# The microcode is not board-specific in any way -- every Altera board ran the
# identical two lines -- and `serial` is the mode these flows boot in, which is
# also what UCODE above watches. The EP4CGX150 copy of this additionally had a
# `microcode-flash` target invoking `make flash` in asm/, and asm/Makefile has
# no `flash` target: it is `flash-altera`. Dead, and no one noticed, because
# nothing depended on it.
# `all`, NOT `serial`, even though serial is the mode these flows boot in.
#
# build.sbt declares all THREE microcode directories as Scala source roots
# (simulation, serial, flash) and JumpTable.scala references all three objects
# unconditionally -- `def flash: JumpTableInitData = from(FlashJumpTableData)`.
# So every sbt compile needs all three generated, whatever the board boots
# from. Building only `serial` leaves FlashJumpTableData undefined and the
# FIRST sbt invocation of a cold build fails:
#
#   not found: value FlashJumpTableData
#
# Invisible in a working tree, because build/microcode/flash survives from some
# earlier build and nothing invalidates it. Found 2026-08-29 by cold-building a
# fresh clone. CI already used `all` for exactly this reason -- its comment even
# records the flash variant going 16 days stale locally while CI stayed green --
# so the board flows were the half that never got the fix.
microcode:
	cd $(PROJECT_ROOT)/asm && $(MAKE) all
	@echo "=== Microcode in $(PROJECT_ROOT)/build/microcode ==="

# WHICH GENERATOR RUNS, and whether it emits the project itself.
#
# Most flows here are JopConfig presets: JopTopVerilog emits the RTL, and the
# .sdc and setup_proj.tcl come from two further generator mains. The EXERCISERS
# are not presets -- they are standalone BoardDesigns whose single `<Name>Build`
# main emits RTL, PLL, .sdc and setup_proj.tcl in one pass -- so they set
# GEN_MAIN and GEN_MAKES_PROJECT=yes and skip those two rules.
#
# This exists because the EP4CGX150 grew a `define build_exerciser` macro
# carrying its own copy of quartus_sh + the four quartus_* commands: a SIXTH
# copy of the flow, added by the same commit that deleted the other five. The
# only thing that genuinely varies is which main runs and whether it wrote the
# project, so those are the only two things parameterised.
GEN_ARGS          ?= $(CFG) buildtree
GEN_MAKES_PROJECT ?= no

$(GEN_STAMP): $(SCALA_SRC) $(UCODE) $(UCODE_SCALA) $(JOP_APP_FILE)
	cd $(PROJECT_ROOT) && sbt "runMain $(GEN_MAIN) $(GEN_ARGS)"
	@mkdir -p $(dir $@) && touch $@

ifeq ($(GEN_MAKES_PROJECT),yes)

# The generator already wrote setup_proj.tcl and the .sdc; only Quartus's own
# pass over the Tcl remains.
constraints: $(GEN_STAMP)
	@echo "=== Constraints in $(QUARTUS_PRJ) (written by $(GEN_MAIN)) ==="

$(QUARTUS_PRJ)/$(REV).qsf: $(GEN_STAMP)
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_sh -t setup_proj.tcl

else

# BOTH OF THESE HAD NO PREREQUISITES, so they were build-once artefacts: once
# written they were never regenerated, whatever changed underneath them.
#
# $(GEN_STAMP) depends on $(SCALA_SRC), so the RTL re-elaborated on any Scala
# change -- but the two generators that produce the PINS, the device string,
# TOP_LEVEL_ENTITY, the I/O standards and the CLOCK PERIOD did not. Change a pin
# in Board.scala and `make build` succeeded, fitting new RTL against the previous
# run's assignments; quartus_sta then reported timing met against the wrong
# constraint. No generator has to be wrong for this -- the correct one simply is
# not re-run. A cold clone regenerates everything and looks perfect, which is
# exactly why cold-check could not see it.
#
# The dependency is $(GEN_STAMP) rather than $(SCALA_SRC) for two reasons: it is
# what the GEN_MAKES_PROJECT=yes branch above already uses, and it SERIALISES
# these behind the RTL generate. Depending on $(SCALA_SRC) directly would give
# all three rules the same trigger, and under `make -j` two sbt processes would
# then fight over target/.
$(QUARTUS_PRJ)/$(REV).sdc: $(GEN_STAMP)
	cd $(PROJECT_ROOT) && sbt "runMain jop.generate.TimingConstraintsMain $(CFG) --write build/$(CFG_NAME)/quartus/$(REV).sdc"

$(QUARTUS_PRJ)/setup_proj.tcl: $(GEN_STAMP)
	cd $(PROJECT_ROOT) && sbt "runMain jop.generate.QuartusProjectMain $(CFG) --revision $(REV) --write build/$(CFG_NAME)/quartus/setup_proj.tcl"

# THE GENERATED CONSTRAINTS ALONE, no Quartus. Everything above this point is
# sbt, so a machine with no vendor toolchain can still prove the .sdc and the
# project Tcl generate -- which is what cold-check needs, since `generate`
# produces RTL only and left the whole constraint path uncovered.
constraints: $(QUARTUS_PRJ)/$(REV).sdc $(QUARTUS_PRJ)/setup_proj.tcl
	@echo "=== Constraints in $(QUARTUS_PRJ) ==="

# Quartus writes the .qsf/.qpf itself, from our Tcl, so their format follows the
# tool version rather than being frozen by hand.
$(QUARTUS_PRJ)/$(REV).qsf: $(QUARTUS_PRJ)/setup_proj.tcl $(QUARTUS_PRJ)/$(REV).sdc
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_sh -t setup_proj.tcl

endif

generate: $(GEN_STAMP)
	@echo "=== Generated into $(CFG_DIR)/rtl ==="

# INTEL'S SDRAM CONTROLLER IS NOT IN THE REPO (vendor files are not; see
# THIRD-PARTY.md). An SDR project names it under build/vendor-ip/, and
# fetch-altera-sdram-ip.sh copies it there from a Quartus that still ships it
# -- 18.1; 25.1 does not -- and applies JOP's one-line DQ patch. Fetched only
# when the project refers to it, so a BRAM or DDR2 build never needs 18.1.
ALTERA_SDRAM_IP_QUARTUS_VERSION ?= 18.1
ALTERA_SDRAM_IP_QUARTUS_DIR = $(call host_tool,quartus,$(ALTERA_SDRAM_IP_QUARTUS_VERSION),ALTERA_SDRAM_IP_QUARTUS_DIR)
ALTERA_SDRAM_IP_DIR := $(PROJECT_ROOT)/build/vendor-ip/altera_sdram_tri_controller

$(ALTERA_SDRAM_IP_DIR)/altera_sdram_tri_controller.v: $(JOP_FPGA_DIR)scripts/fetch-altera-sdram-ip.sh
	$(JOP_FPGA_DIR)scripts/fetch-altera-sdram-ip.sh $(ALTERA_SDRAM_IP_QUARTUS_DIR) $(ALTERA_SDRAM_IP_DIR)

altera-sdram-ip: $(ALTERA_SDRAM_IP_DIR)/altera_sdram_tri_controller.v

$(SOF_FILE): $(GEN_STAMP) $(QUARTUS_PRJ)/$(REV).qsf
	@if grep -q 'vendor-ip/altera_sdram_tri_controller' $(QUARTUS_PRJ)/setup_proj.tcl; then \
	  $(MAKE) --no-print-directory altera-sdram-ip; fi
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_map $(REV)
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_fit $(REV)
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_asm $(REV)
	cd $(QUARTUS_PRJ) && $(QUARTUS_BIN)/quartus_sta $(REV)
	@echo "=== Build complete: $(SOF_FILE) ==="

build: $(SOF_FILE)

# A read-only JTAG chain scan that refuses unless the FPGA on the cable is the
# one BOARD_ALIAS names. Every .sof program blocks on it for TWO reasons:
#
#   1. quartus_pgm EXITS 0 ON A BROKEN CHAIN. Powered-off board, JTAG header
#      unplugged, level shifter with no Vref -- all of them "succeed". This
#      scan is the only thing in the flow that notices. (Observed 2026-08-29:
#      both Altera boards were off and every tool reported success.)
#   2. Two USB-Blasters are attached to this host, so a mis-resolved cable
#      programs the OTHER board -- also silently.
#
# Cheap, configures nothing, and passes with a note for an alias that has no
# IDCODE recorded. Boards that program some other way (a .rbf through
# openFPGALoader, say) define their own `program` and should depend on this
# too.
assert-device: $(UNIT_DESC)
	@test -z "$(BOARD_ALIAS)" \
	  || $(PROJECT_ROOT)/fpga/scripts/jtag_probe_map --assert-device $(BOARD_ALIAS)

# The cable is resolved by SERIAL, never by a bare "USB-Blaster": more than one
# blaster is attached to this host and a bare name takes whichever enumerated
# first. Takes the .sof directly, so no .cdf is needed.
# Named program-sof, not program: some boards load a .rbf or go through
# openFPGALoader instead, and they define their own `program`. A board whose
# programming is just "quartus_pgm the .sof" writes `program: program-sof`.
program-sof: $(SOF_FILE) assert-device
	$(QUARTUS_BIN)/quartus_pgm \
	    -c "$$($(PROJECT_ROOT)/fpga/scripts/jtag_probe_map --cable $(BOARD_ALIAS))" \
	    -m JTAG -o "p;$(SOF_FILE)"
	@echo "=== FPGA programmed: $(SOF_FILE) ==="

quartus-clean:
	rm -rf $(CFG_DIR)

# The console is not Quartus-specific, but every board that uses this flow needs
# it, and it must come after CFG_DIR is defined -- it reads the build's summary.
include $(JOP_FPGA_DIR)console.mk

# Always-out-of-date prerequisite; see the note above.
FORCE:
