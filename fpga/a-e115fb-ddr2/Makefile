# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# JOP DDR2 — A-E115FB (EP4CE115 + 1 GB DDR2 SODIMM)
#
# CONVERTED 2026-08-26. The Quartus flow, the console and the microcode come
# from ../quartus.mk; what is board-specific stays here.
#
# QUARTUS 18.1, NOT 25.1, and that is not a preference. Intel dropped Cyclone
# IV DDR2 ALTMEMPHY after 18.1, which is the whole reason 18.1 is installed.
# 25.1 Lite still supports Cyclone IV E itself, so only the DDR2 path is
# pinned. quartus.mk takes QUARTUS_DIR with `?=`, so this is all it takes.
#
# The Quartus project is GENERATED now, like every other converted board.
# Proven equivalent before the hand-written one was retired: the generated
# project and jop_ddr2.qsf carry the SAME 506 pin and instance assignments,
# zero differences in either direction, and the generated .sdc reproduces
# jop_ddr2.sdc exactly. DoAll 66/66 on hardware from the generated project.
#
# Two things that took finding, both recorded in status item 78:
#
#   - The DDR2 pin/PHY assignments are SOURCED from the vendor file, not
#     transcribed into board data: `Board.constraintFiles`. Only location and
#     IO_STANDARD are pin facts; the rest are ALTMEMPHY and SODIMM properties.
#
#   - The PHY brings its OWN clock constraints (ddr2_64bit_phy_ddr_timing.sdc,
#     pulled in by its .qip). Generating a second create_clock and
#     derive_pll_clocks on top re-derived the PHY's internal clocks under ours
#     and cost 5.4 ns: +0.584 became -4.807. The generated .sdc carries only
#     the JOP-side I/O false paths.

PROJECT_ROOT  = ../..
CFG          ?= ae115fbDdr2
REV          ?= jop_ddr2
# The probe and console are the unit's: fpga/unit.mk asks setup/units.toml.
QUARTUS_VERSION = 18.1

include ../quartus.mk

.PHONY: all full program assert-device ip smp eth eth-program exerciser exerciser-program clean

all:  microcode ip generate build
full: microcode ip generate build program download monitor

# --------------------------------------------------------------------------
# Vendor DDR2 IP
#
# REGENERATED from its PARAMETERS, ip-src/ddr2_64bit.params.tsv; the ~3.7 MB of
# generated Verilog is derived and is not tracked. The wizard reads its choices
# from the "Retrieval info" comments of a variation file, and
# ip-src/make_variation.py writes exactly that block from the .tsv. Among the
# choices: local_if_drate switched Full -> Half, a 256-bit local interface at
# 83 MHz rather than 128-bit at 166 MHz.
#
# The wizard's own variation file was tracked until 2026-12-07, under Altera's
# licence (THIRD-PARTY.md). Regenerating from the .tsv gave the same 68 files,
# byte for byte, apart from the working directory named in one simulation path.
# --------------------------------------------------------------------------

IP_SRC := ip-src/ddr2_64bit.params.tsv

ip: ip/ddr2_64bit/ddr2_64bit.qip

ip/ddr2_64bit/ddr2_64bit.qip: $(IP_SRC) ip-src/make_variation.py
	@echo "=== regenerating DDR2 IP (half rate) from $(IP_SRC) ==="
	rm -rf ip/ddr2_64bit
	mkdir -p ip/ddr2_64bit
	python3 ip-src/make_variation.py $(IP_SRC) ip/ddr2_64bit/ddr2_64bit.v
	@# qmegawiz generates against the project's family/device, so it needs one.
	printf 'QUARTUS_VERSION = "18.1"\nPROJECT_REVISION = "gen"\n' > ip/ddr2_64bit/gen.qpf
	printf 'set_global_assignment -name FAMILY "Cyclone IV E"\nset_global_assignment -name DEVICE EP4CE115F23I7\nset_global_assignment -name TOP_LEVEL_ENTITY ddr2_64bit\n' > ip/ddr2_64bit/gen.qsf
	cd ip/ddr2_64bit && $(QUARTUS_BIN)/qmegawiz -silent ddr2_64bit.v
	@grep -E "local_if_drate|local_if_dwidth" ip/ddr2_64bit/ddr2_64bit_phy_ddr_timing.sdc | head -2

# THE FIT READS THE IP -- the board lists its .qip (Board.extraIpFiles) -- so
# the .sof depends on it. `all: microcode ip generate build` put `ip` first
# only by LIST ORDER, which make -j does not keep: Quartus could start on a
# project whose controller was still being generated (status item 107). And
# `smp`, `eth` and `exerciser` reach `build` without naming `ip` at all.
$(SOF_FILE): ip/ddr2_64bit/ddr2_64bit.qip

# --------------------------------------------------------------------------
# Programming
#
# The Terasic blaster is this board's own cable now that the EP4CGX150 has a
# level-shifted Pico of its own, but the IDCODE check still guards the program:
# two blasters are attached at once, and quartus_pgm reports success on a chain
# it never read. It lives in quartus.mk, and `program-sof` depends on it.
# --------------------------------------------------------------------------

program: program-sof

# --------------------------------------------------------------------------
# Other configurations
# --------------------------------------------------------------------------

#   make smp            2 cores
#   make smp CORES=8
CORES ?= 2
smp:
	$(MAKE) generate build CFG="ae115fbDdr2Smp cores=$(CORES)" REV=jop_ddr2_smp

smp-program:
	$(MAKE) program CFG="ae115fbDdr2Smp cores=$(CORES)" REV=jop_ddr2_smp

#   make eth            the bottom board's 88E1111, GMII (ae115fbDdr2Eth)
eth:
	$(MAKE) generate build CFG=ae115fbDdr2Eth REV=jop_ddr2_eth

eth-program:
	$(MAKE) program CFG=ae115fbDdr2Eth REV=jop_ddr2_eth

# --------------------------------------------------------------------------
# The DDR2 exerciser — CONVERTED 2026-08-29
#
# The first hardware milestone of the bring-up (docs/boards/ae115fb-ddr2-
# bringup.md). It now has a BoardDesign, as the SD and SDRAM exercisers do, and
# builds into build/ddr2Exerciser/ like everything else.
#
# Its ports were the only ones among the standalone tops not following the JOP
# convention -- clk, uart_tx, uart_rx -- and were renamed, because the pins they
# resolve to are IDENTICAL to the ones this board\'s converted JOP DDR2 flow
# already generates (AB11, H5, N1, four LEDs), as the RTL\'s own comments said.
# The 110 mem_* assignments in the old .qsf were redundant: ddr2_pins.qsf, which
# the generated project sources, carries them.
# --------------------------------------------------------------------------

EXERCISER_FLOW = CFG=ddr2Exerciser REV=ddr2_exerciser \
  GEN_MAIN=jop.system.Ddr2ExerciserBuild GEN_ARGS= GEN_MAKES_PROJECT=yes

exerciser:
	$(MAKE) generate build $(EXERCISER_FLOW)

# The shared program-sof, in the exerciser's flow: the .sof that `exerciser`
# built under build/ddr2Exerciser/. Until 2026-11-03 this loaded
# output_files/ddr2_exerciser.sof from this directory, where nothing has
# written since the conversion above.
exerciser-program:
	$(MAKE) program-sof $(EXERCISER_FLOW)

# In-tree leftovers only; the generated tree is quartus.mk's `quartus-clean`.
clean:
	rm -rf db incremental_db output_files
