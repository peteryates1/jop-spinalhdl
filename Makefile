# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# Cleaning, and deliberately nothing else.
#
# There is no top-level build here: each board and each flow is driven from its
# own directory (see README.md and docs/build-structure.md). This file exists
# because `make clean` at the repo root is the first thing anyone tries, and
# because everything generated now lives under one directory, which makes
# cleaning a one-liner rather than a tour of eleven board directories.

BUILD := build

.PHONY: clean mostlyclean help

## clean — remove EVERYTHING generated, including the vendor IP
#
# Costs a MIG/clock-wizard regeneration on the Xilinx boards, a few minutes per
# core, and a Quartus rebuild on the Altera ones. That is the point: `clean`
# should mean clean, and everything under build/ is reproducible from what is
# tracked. If it is not reproducible, it does not belong under build/.
clean:
	rm -rf $(BUILD)
	@# simWorkspace is Verilator's scratch, and it is NOT under build/ for most
	@# sims: only the 11 that go through JopSimDefaults.config get
	@# build/simWorkspace; the other 89 call SimConfig directly and take
	@# SpinalHDL's default, which is ./simWorkspace at the repo root. It reached
	@# 8.1 GB before anyone noticed, because .gitignore hid it and clean did not
	@# touch it. Removing it here fixes the practical harm; moving all 89 sims
	@# onto JopSimDefaults.config is the real fix and is a behavioural change
	@# (it also applies the --x-initial 0 X-state defence), so it is not being
	@# smuggled into a clean target.
	rm -rf simWorkspace
	@echo "removed $(BUILD)/ and simWorkspace/ — next build regenerates IP, microcode, RTL and images"

## mostlyclean — everything except the generated vendor IP
#
# `mostlyclean` is the GNU convention for exactly this: "like clean, but may
# refrain from deleting a few files that people normally don't want to
# recompile". Here that is build/ip/, the MIG and clock-wizard cores, which are
# slow to regenerate and change only when their tracked .prj inputs do.
#
# Use this for a normal from-scratch rebuild; use `clean` when you want to
# prove the IP still regenerates, which is worth doing after touching a .prj or
# an ip-generation script.
mostlyclean:
	@test -d $(BUILD) || { echo "nothing to clean"; exit 0; }
	@find $(BUILD) -mindepth 1 -maxdepth 1 ! -name ip -exec rm -rf {} +
	@echo "removed $(BUILD)/* except $(BUILD)/ip — vendor IP kept"

## cold-check — the few-minute test that catches build-wiring regressions
#
# Clones HEAD (plus the working tree's uncommitted changes) and runs every
# primary board's flow -- EP4CGX150, Wukong DDR3 and SDR, A-E115FB DDR2,
# Colorlight i5 and i9+ -- with the MAX1000, CYC5000, Alchitry Au and three
# exercisers, up to the recipe that hands their files to the vendor tool. No
# Quartus, no Vivado, no yosys or nextpnr: those are stubbed
# (.github/scripts/cold-check-stub.sh), and each stub checks that every file
# its tool would read exists. The script, .github/scripts/cold-check.sh, has
# the table of flows and the stage each stops at.
#
# WHY THIS EXISTS. Relocating generated output has two halves, the producer and
# every consumer, and missing the consumer is invisible in a warm tree because
# the artefact is already there. Five regressions on 2026-08-29/30 were all this
# shape, and every one of them would have failed HERE, in the minute it was
# introduced, instead of hours later in CI or in front of a newcomer:
#
#   deleted dram_pll.vhd, a generator INPUT mistaken for build output
#   JOP_APP_FILE broke the standalone tops
#   wukong `all` missing its create-ip prerequisite
#   GEN_MAIN tested before its ?= default, so the .jop was never built
#   sim logs moved to a directory nothing created
#
# IT CHECKS ARTEFACTS, NOT EXIT CODES, and that distinction is the whole point.
# `generate` SUCCEEDS when the .jop prerequisite is missing -- nothing fails,
# the file simply is not created, and the failure surfaces much later at
# `download`. Proven by reintroducing the GEN_MAIN bug: an exit-code-only
# cold-check reported "clean". So each flow asserts the files it is supposed to
# have produced, and that its vendor step was reached at all.
#
# COVERAGE (status item 113). Until 2026-12-09 it ran three boards, one per
# toolchain, and only the CYC5000 got past RTL; the EP4CGX150, the Wukong, the
# A-E115FB, the MAX1000, the i9+ and every exerciser were never cold-built.
# Now 12 flows, on 3 clones in parallel (one clone per worker: sbt locks
# target/ and build/microcode/ is shared), each flow from an empty build/:
# 4m53s and 4m6s measured on this 12-core host under load (the old 3 boards
# took 2m32s).
#   DISCIPLINE: assert on artefacts, never an exit status (docs/testing-discipline.md).
#   PROVED RED 2026-12-09: first on a real defect (the Wukong SDRAM
#   exerciser had no microcode prerequisite and could not build cold), then
#   on five scratch edits -- a PLL the project names but nothing writes, the
#   A-E115FB pin script renamed, a Wukong generate without its microcode, the
#   i9+ XDC written board-relative, the i5's LPF main renamed: 9 of 12 flows
#   red, each for its own edit. Details in the script's header.
#   NOT COVERED: the A-E115FB's `make ip` (qmegawiz, Quartus 18.1 and an X
#   display) and the Xilinx MIGs: vendor-tool steps, like the fit.
#
# Run it after ANY change to fpga/*.mk, a board Makefile, build.sbt, or
# anything that moves generated output. It is not a substitute for CI; it is
# the check that makes CI boring. COLD_JOBS=n sets the clones (default 3),
# COLD_FLOWS="a b" runs only those flows.
COLD_DIR ?= /tmp/jop-cold-check

.PHONY: cold-check
cold-check:
	@COLD_DIR=$(COLD_DIR) .github/scripts/cold-check.sh

# Structural checks on the build graph, in seconds and with no toolchain: they
# read make's own rule database and run the guards, rather than building
# anything. Each guards a defect that let the flow SUCCEED while being wrong:
# constraints that never regenerated, a refit for a program the bitstream does
# not contain and a step `make -j` ran too early (check-bitstream-prereqs), a
# baud nobody chose, a board nobody meant (run_bench), and a stray code fence that inverted 2,300 lines of a document
# without changing its source. check-layout-query-race races two build-directory
# queries, which shared one answer file until item 215.
# The repositories beside this one that build on hardware/ as source (the Atari
# 800's, status item 220): do they still compile, and do their pins hold? Local
# only -- CI has just this repository. Run it after changing hardware/.
.PHONY: check-users
check-users:
	@.github/scripts/check-hardware-users.sh

.PHONY: check-build
check-build:
	@.github/scripts/check-generated-deps.sh
	@.github/scripts/check-vivado-directives.sh
	@.github/scripts/check-bitstream-prereqs.sh
	@.github/scripts/check-ecp5-bram-timing.sh
	@.github/scripts/check-board-default-goal.sh
	@.github/scripts/check-sim-xstate.sh
	@.github/scripts/check-doall-verdict.sh
	@.github/scripts/check-guard-discipline.sh
	@.github/scripts/check-console-baud.sh
	@.github/scripts/check-run-bench.sh
	@.github/scripts/check-generator-fallbacks.sh
	@.github/scripts/check-docs-structure.sh
	@.github/scripts/check-docs-facts.py
	@.github/scripts/check-licence-headers.sh
	@.github/scripts/check-status-index.sh
	@.github/scripts/check-workflow-sbt-setup.sh
	@.github/scripts/check-no-legacy-rtl-path.sh
	@.github/scripts/check-no-intree-jop-path.sh
	@.github/scripts/check-no-intree-bitstream.sh
	@.github/scripts/check-probe-selection.sh
	@.github/scripts/check-setup-layer.sh
	@.github/scripts/check-app-clean.sh
	@.github/scripts/check-ddr2-ip.sh
	@.github/scripts/check-layout-query-race.sh
	@.github/scripts/check-console-session.sh
	@.github/scripts/check-test-packages.sh
	@.github/scripts/check-target-javac.sh
	@python3 fpga/scripts/test_hw_verify.py
	@python3 fpga/scripts/test_download.py
	@python3 fpga/scripts/test_jop_setup.py
	@python3 fpga/scripts/test_usb_health.py
	@python3 fpga/scripts/test_max10_sram_svf.py

help:
	@echo "make check-build  assert the build graph's guards hold (seconds)"
	@echo "make cold-check   clone HEAD and run every board flow up to the vendor tool (~5 min)"
	@echo "make clean        remove everything generated, including vendor IP"
	@echo "make mostlyclean  the same, but keep build/ip (slow to regenerate)"
	@echo
	@echo "Builds run from a board directory, not here — see README.md."
