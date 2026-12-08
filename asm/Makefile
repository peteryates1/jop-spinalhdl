# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

GCC_PARAMS=
ASM_SRC=jvm
JVM_TYPE=SIMULATION

# Where the generated microcode goes: build/microcode/<variant>/, one directory
# per BOOT MODE. This tree is NOT per-configuration -- it is keyed by boot mode,
# and its JumpTableData.scala siblings are compile INPUTS to the SpinalHDL build
# (build.sbt lists them as unmanagedSourceDirectories), so it cannot live under
# build/<config>/ the way generated RTL does. See docs/current-status.md item 60.
#
# Every variant now gets its own directory, INCLUDING simulation, which used to
# be written to the tree root while the others got subdirectories. That
# asymmetry is why JopConfig needed a special case, and why the two LPM
# simulation blackboxes in fpga/ip/altera_lpm/ point at a path that never
# existed -- they already assumed the uniform layout.
OUT ?= ../build/microcode

# =========================================================================
# Superset ROM — ALL hardware AND software handlers in one ROM.
# Per-bytecode config is done via jump table patching at SpinalHDL elaboration.
#
# Both HW and SW handlers exist unconditionally in the ROM:
#   <op>: / <op>_hw: → CU handler (sthw/ldop)
#   <op>_sw:         → pure microcode or I/O-based handler
# resolveJumpTable() selects the right one based on JopCoreConfig.
#
# Covered operations:
#   imul, lmul (integer/long multiply)
#   lneg, ladd, lsub, lcmp, lushr, lshr, lshl (long arithmetic/shifts)
#   fadd, fsub, fmul, fdiv (float via CU)
#   fcmpl, fcmpg, i2f, f2i (float CU only, no _sw variant)
# =========================================================================

# FLASH IS PART OF `all` NOW. JumpTableInitData references FlashJumpTableData
# unconditionally, so the SpinalHDL build does not compile without it -- but
# `all` built only simulation and serial, and the flash directory survived
# only because someone had once run flash-altera by hand. A clean checkout could
# not compile. flash-altera is the default of the two flash variants; the
# Alchitry one differs in FLASH_ADDR_B2 and SKIP_FLASH_RESET and is still built
# explicitly.
all: simulation serial flash-altera

# All handlers are unconditional — no preprocessor flags needed.
# SUPERSET_FLAGS kept empty for future use.
SUPERSET_FLAGS =

# -nostdinc: gcc otherwise includes stdc-predef.h ahead of the source, and -C
# keeps its licence comment in the output. That preamble used to be cut by a
# sed deleting the first 35 lines, which held only while it was exactly that long -- its
# length is the installed gcc's, not ours (status item 191). jvm.asm includes
# only local "..." files, which -nostdinc still finds.
# EACH VARIANT IS A REAL TARGET (status item 201): a stamp that depends on the
# sources, so an unchanged microcode is not reassembled, and assemble.sh
# installs only the outputs whose CONTENT changed, so nothing downstream is
# remade for an assembly that produced the same ROM. These were phony targets
# that rewrote every file on every call, and `serial` and `flash-altera` each
# re-ran `simulation`: `all` assembled it three times, concurrently under -j,
# and a board's `make all` re-dated the tables and refitted every time.
ASM_DEPS := $(wildcard src/*.asm src/*.inc) assemble.sh make_ram_mif.py Makefile ../build/java/tools/jopa.jar

simulation: $(OUT)/simulation/.stamp
serial: $(OUT)/serial/.stamp
flash-altera: $(OUT)/flash/.stamp-altera

$(OUT)/simulation/.stamp: $(ASM_DEPS)
	mkdir -p $(dir $@)
	./assemble.sh $(OUT)/simulation JumpTableData $(GCC_PARAMS) -D$(JVM_TYPE) $(SUPERSET_FLAGS)
	touch $@

$(OUT)/serial/.stamp: $(ASM_DEPS)
	mkdir -p $(dir $@)
	./assemble.sh $(OUT)/serial SerialJumpTableData $(GCC_PARAMS) -DSERIAL $(SUPERSET_FLAGS)
	touch $@

# Flash-boot for Altera (Cyclone IV GX, EPCS64 serial flash)
# FLASH_ADDR_B2=128 (default); clock divider set by hardware init
$(OUT)/flash/.stamp-altera: $(ASM_DEPS)
	mkdir -p $(dir $@)
	./assemble.sh $(OUT)/flash FlashJumpTableData $(GCC_PARAMS) -DFLASH $(SUPERSET_FLAGS)
	touch $@

# Flash-boot for Xilinx (Artix-7, 4 MB SPI flash, offset 0x240000). It writes
# the SAME directory as flash-altera with other flags, so it is always run when
# asked for, and it removes flash-altera's stamp: the next `all` puts the
# Altera variant back rather than trusting the stamp.
flash-alchitry: ../build/java/tools/jopa.jar
	mkdir -p $(OUT)/flash
	./assemble.sh $(OUT)/flash FlashJumpTableData $(GCC_PARAMS) -DFLASH $(SUPERSET_FLAGS) -DFLASH_ADDR_B2=36 -DSKIP_FLASH_RESET
	rm -f $(OUT)/flash/.stamp-altera

# jopa is the CONFIG-INDEPENDENT tool -- it never references Const -- so it
# lives in the common build tree and needs no preset to build. Always asked
# of java/tools, whose rule rebuilds it only when Jopa's sources changed: this
# rule used to make it only when MISSING, so an edit to Jopa.java never
# reached the microcode.
../build/java/tools/jopa.jar: FORCE
	cd ../java/tools && $(MAKE) -s jopa

FORCE:

.PHONY: all simulation serial flash-altera flash-alchitry clean FORCE

clean:
	rm -rf $(OUT)
