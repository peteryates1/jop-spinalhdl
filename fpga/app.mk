# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# THE PROGRAM IMAGE: built for every preset, and an input of the RTL only when
# the bitstream contains it. Included by quartus.mk and vivado.mk after
# CFG_DIR, and before their $(GEN_STAMP) rule, which takes
#   $(GEN_APP_PREREQ)   the image the RTL is built from, if any -- a copy that
#                       changes only with its content
#   $(GEN_APP_ORDER)    order-only: the download image, built first
#
# THE IMAGE. Nothing in any board flow built it, so a design that bakes it in
# could not be built from a clean clone at all, and `make download` had
# nothing to send. Building it here, into build/<config>/java, is what lets the
# source tree hold no build products; it is the same file console.mk
# downloads, so `make all && make download` works from cold.
#
# Smallest is a STAMP for the Java build, not necessarily the app a design
# embeds: `java all` builds Smallest, Small and InterruptTest in one pass.
#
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
# ---------------------------------------------------------------------------
ifndef JOP_APP_MK
JOP_APP_MK := 1

GEN_MAIN ?= jop.system.JopTopVerilog

ifeq ($(GEN_MAIN),jop.system.JopTopVerilog)

JOP_APP_FILE = $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop

# WHICH IMAGE THE BITSTREAM CONTAINS -- the generator's answer, not Make's
# (status item 102).
#
# Every preset's stamp used to depend on JOP_APP_FILE. Most presets boot
# SERIALLY: their program arrives over the UART at download time and the
# bitstream holds none, yet rebuilding the app made the RTL out of date and a
# 30-60 minute refit followed -- on every build, since every build relinks it
# (below). Only a design that PRELOADS main memory -- BRAM,
# not serial boot -- bakes a program in, and for one of those
# (ep4cgx150BramGc, which embeds apps/Small) the stamp named the wrong app, so
# a change to the one it did contain left the bitstream stale.
#
# Two easier fixes are both wrong. Testing the boot mode here restates
# configuration in Make -- and ep4cgx150BramGc inherits its boot mode from
# ep4cgx150Bram, which reading its own definition does not show. An
# order-only edge for everyone fixes the serial case and silently breaks the
# embedded one: a changed program would not rebuild the bitstream holding it.
#
# So the generator says, as a compiler writes a .d file: JopTopVerilog writes
# rtl/embedded-image.mk beside the RTL, naming the image it read (from the
# repository root), or none. It is rewritten with every generation, which
# every Scala change triggers, so it cannot outlive a change of boot mode.
#
# WITH NO RECORD -- a cold tree, or RTL generated before the generator wrote
# one -- the edge stays as it was, conservative: a stale program in a
# bitstream is worse than a refit. The next generation writes the record.
-include $(CFG_DIR)/rtl/embedded-image.mk
ifeq ($(wildcard $(CFG_DIR)/rtl/embedded-image.mk),)
  GEN_IMAGE_FILE = $(JOP_APP_FILE)
else
  GEN_IMAGE_FILE = $(if $(JOP_EMBEDDED_IMAGE),$(if $(filter /%,$(JOP_EMBEDDED_IMAGE)),,$(PROJECT_ROOT)/)$(JOP_EMBEDDED_IMAGE))
endif

# THE IMAGE'S CONTENT, NOT ITS TIMESTAMP. `java all` relinks every app on every
# call (an app's `jop` target is phony, behind config.mk's tools-fresh), so the
# .jop is rewritten -- byte-identical, checked 2026-12-08 -- each time this
# flow runs. Depending on the .jop itself, an embedding design regenerated its
# RTL and refitted on EVERY build, changed or not. The RTL depends instead on a
# copy that is replaced only when the bytes differ.
GEN_IMAGE_COPY = $(CFG_DIR)/rtl/embedded-image.jop
GEN_APP_PREREQ = $(if $(GEN_IMAGE_FILE),$(GEN_IMAGE_COPY))

# Built BEFORE the RTL whatever the design contains: a design that embeds its
# image reads it during generation, a cold build needs it there, and under
# `make -j` the Java build's sbt must not run beside the generator's.
GEN_APP_ORDER = $(JOP_APP_FILE)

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
# java/'s own dependency graph. What it costs when nothing changed is one sbt
# start and a relink, against a board build measured in minutes.
#
# GROUPED (&:) with the embedded image, which one `java all` also builds: the
# recipe runs once for both, and make reads both timestamps after it.
$(sort $(JOP_APP_FILE) $(GEN_IMAGE_FILE)) &: FORCE
	cd $(PROJECT_ROOT)/java && $(MAKE) all JOP_PRESET="$(CFG)" BUILDTREE=1

ifneq ($(GEN_IMAGE_FILE),)
# Runs whenever the relink touched the image; replaces the copy -- and so
# dates the RTL -- only when the program itself changed.
$(GEN_IMAGE_COPY): $(GEN_IMAGE_FILE)
	@mkdir -p $(@D)
	@cmp -s $< $@ || { cp $< $@ && echo "=== the embedded program changed: $< ==="; }
endif

else
JOP_APP_FILE   =
GEN_IMAGE_FILE =
GEN_APP_PREREQ =
GEN_APP_ORDER  =
endif

# Always-out-of-date prerequisite.
.PHONY: FORCE
FORCE:

endif
