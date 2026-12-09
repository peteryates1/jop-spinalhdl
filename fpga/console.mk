# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# The serial console, once. Toolchain-independent: included by quartus.mk and
# usable directly by the Vivado and nextpnr boards.
#
# The board gets SERIAL_PORT, BAUD, download, redownload, reset and monitor;
# the console alias is the unit's (fpga/unit.mk).
#
# THE BAUD COMES FROM THE BUILD, NOT FROM A CONSTANT. Every board Makefile used
# to carry its own BAUD_RATE / UART_BAUD / DDR3_UART_BAUD -- twelve of them,
# seven saying 2 M and four saying 1 M -- and none of them was what the
# bitstream actually used. The rate is baked in at elaboration and each build
# records it in <Top>.summary.txt, so that file is the authority and this reads
# it. Two boards refused to download in one session because a Makefile constant
# disagreed with the config; on the Wukong the same constant was wrong for one
# DDR3 preset and right for another. See status item 70.
#
# BAUD may still be overridden on the command line for a deliberate experiment.
# ---------------------------------------------------------------------------

# THE CONSOLE IS THE UNIT'S (status item 173, step 3): fpga/unit.mk gets
# CONSOLE_ALIAS from the unit the preset is built for -- the console wired to
# the preset's UART -- or from the unit INSTANCE=<name> names, whose image then
# comes from its own Java tree (built with JOP_INSTANCE=<name>). The board
# Makefile no longer says which console it has.
include $(dir $(lastword $(MAKEFILE_LIST)))unit.mk
ifneq ($(INSTANCE),)
  JOP_FILE ?= $(PROJECT_ROOT)/$(call unit_fact,JAVA_DIR)/apps/Smallest/HelloWorld.jop
endif

# Resolved by SERIAL, never by /dev/ttyUSBn: the numbers move on every replug,
# and more than one board of each kind is attached to this host.
SERIAL_PORT ?= $(shell $(PROJECT_ROOT)/fpga/scripts/usb_serial_map --by-id $(CONSOLE_ALIAS))

# The rate comes from fpga/scripts/summary_baud, which run_bench calls too: one
# derivation, not a grep here and a constant there (status items 125, 126). It
# reads the FIRST WORD after the label, so the per-system prefix of a dual
# summary ("  [ddr3] UART baud:   2000000") cannot shift it -- a fixed $$3 once
# yielded the literal string "baud:" -- and it refuses anything not a number.
#
# SYSTEM=<name> selects that system's rate, as it selects that system's console
# (unit.mk). This took `head -1` -- the first system's rate whatever SYSTEM said
# -- until 2026-12-08, right only because both halves of every dual build run
# at 2 Mbaud. A system the summary does not name now leaves BAUD empty.
#
# Its stderr is dropped here, where an empty BAUD is the signal; require-baud
# runs it again to say why.
BAUD ?= $(shell $(PROJECT_ROOT)/fpga/scripts/summary_baud $(CFG_DIR) $(SYSTEM) 2>/dev/null)

JOP_FILE ?= $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop

# A design whose UART is TRANSMIT-ONLY -- the SDRAM exerciser reports results
# and listens to nothing -- sets CONSOLE_TXONLY=yes. It still gets `monitor`;
# download, redownload and reset are meaningless without a receiver, and are
# replaced by targets that say so. Defining them in the board Makefile instead
# would work, but every such board would draw "overriding recipe for target"
# warnings, and warnings that are normal are warnings nobody reads.
CONSOLE_TXONLY ?= no

.PHONY: download redownload reset monitor console-info require-baud require-port

# AN UNKNOWN BAUD MUST STOP THE FLOW, NOT FALL BACK TO A CONSTANT.
#
# The BAUD assignment above is a $(shell ... 2>/dev/null), so it yields EMPTY
# whenever the summary is absent, carries no 'UART baud' line (StandaloneBuild
# omits it by design for a design with no UART), or does not name SYSTEM. An
# empty variable expands to nothing and the positional argument vanishes. Until
# 2026-12-08 download.py then substituted its own 2000000 (and monitor.py its
# own 1000000); on a 1 Mbaud design that printed garbage, indistinguishable
# from a board that never booted. Both scripts now refuse without a rate, and
# this stops the flow before either is reached.
#
# That is the exact failure this file's header says it was written to remove:
# twelve boards each carried their own BAUD_RATE and two of them refused to
# download in one session because a constant disagreed with the config.
#
# Passing BAUD=<rate> explicitly still works; the point is that it must be a
# choice someone made, not a value nobody chose.
require-baud:
	@if [ -z "$(BAUD)" ]; then \
	  echo "make: the baud rate is not known for this configuration." >&2; \
	  echo "  BAUD is read from $(CFG_DIR)/rtl/*.summary.txt by fpga/scripts/summary_baud:" >&2; \
	  $(if $(filter command line environment,$(origin BAUD)),echo "    (BAUD was given empty)" >&2;, \
	    $(PROJECT_ROOT)/fpga/scripts/summary_baud $(CFG_DIR) $(SYSTEM) 2>&1 >/dev/null | sed 's/^/    /' >&2;) \
	  echo "  Build this config first, or pass BAUD=<rate> deliberately." >&2; \
	  exit 1; \
	fi

# AN UNRESOLVED PORT MUST STOP THE FLOW TOO.
#
# SERIAL_PORT is a $(shell usb_serial_map ...) that yields EMPTY whenever the
# board is unplugged, the adapter has stalled its control endpoint, or the alias
# is not in the registry. With it empty the recipe becomes
#
#   download.py -R  2000000
#
# and download.py binds the BAUD as the positional PORT -- so it fails with
# "could not open port 2000000", naming the baud as the port. Loud but
# misleading, and the same shape as the baud defect: a value nobody chose
# arriving where a real one was expected. Status item 126.
#
# A SERIAL_PORT given on the command line is used as it is, so the unit is not
# looked up at all (and no sbt starts): check-console-baud.sh relies on that.
require-port: $(if $(filter command line,$(origin SERIAL_PORT)),,$(UNIT_DESC))
	@if [ -z "$(SERIAL_PORT)" ]; then \
	  echo "make: the serial port could not be resolved for '$(CONSOLE_ALIAS)'." >&2; \
	  if [ -z "$(CONSOLE_ALIAS)" ]; then \
	    echo "  No unit has a console for CFG=$(CFG)$(if $(SYSTEM), SYSTEM=$(SYSTEM)): the console" >&2; \
	    echo "  is the unit's, in setup/units.toml (fpga/unit.mk)." >&2; \
	    exit 1; \
	  fi; \
	  echo "  SERIAL_PORT comes from fpga/scripts/usb_serial_map --by-id, which" >&2; \
	  echo "  found no match. The board may be unplugged, the alias may be" >&2; \
	  echo "  missing from the registry, or the adapter may have stalled its" >&2; \
	  echo "  control endpoint (try: usb_serial_map --reset $(CONSOLE_ALIAS))." >&2; \
	  exit 1; \
	fi

console-info: $(UNIT_DESC)
	@echo "console : $(CONSOLE_ALIAS) -> $(SERIAL_PORT)"
	@echo "baud    : $(BAUD)  (from $(CFG_DIR)/rtl/*.summary.txt)"
	@echo "image   : $(JOP_FILE)"

ifeq ($(CONSOLE_TXONLY),yes)

download redownload reset:
	@echo "N/A: this design's UART is transmit-only — use 'make monitor'." >&2
	@exit 1

else

# `download` and `monitor` run until killed. To bound one, or to run it in the
# background and stop it later, use fpga/scripts/run_session.py, which stops
# everything the run started:
#   fpga/scripts/run_session.py for 60 -- make download
#   fpga/scripts/run_session.py start --pidfile dl.pid --log dl.log -- make download
#   fpga/scripts/run_session.py stop --pidfile dl.pid
# NOT `setsid make download &` followed by `kill -TERM -$$!`. Under job control
# that kill misses, and download.py keeps the port open (status item 143).
download: require-baud require-port
	python3 $(PROJECT_ROOT)/fpga/scripts/download.py -e $(JOP_FILE) $(SERIAL_PORT) $(BAUD)

# Swap the running application without reprogramming the FPGA. Needs a
# bitstream containing UartResetEscape (2026-08-18 or later).
redownload: require-baud require-port
	python3 $(PROJECT_ROOT)/fpga/scripts/download.py -e -r $(JOP_FILE) $(SERIAL_PORT) $(BAUD)

reset: require-baud require-port
	python3 $(PROJECT_ROOT)/fpga/scripts/download.py -R $(SERIAL_PORT) $(BAUD)

endif

monitor: require-baud require-port
	python3 $(PROJECT_ROOT)/fpga/scripts/monitor.py $(SERIAL_PORT) $(BAUD)
