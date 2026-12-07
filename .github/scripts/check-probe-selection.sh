#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-09-11 against Board.scala at 39611af, which is the tree as it
# stood when the CYC5000 and the Alchitry Au could not be programmed. It named
# both defects: "alchitry-au-v2 — consoleAlias 'alchitry' but NO probeAlias" and
# "cyc5000 — probe 'cyc5000' is kind arrow-usb-blaster, tool is quartus".
# Also proved red on a typo'd alias ('cyc5OOO' -> not in the registry) and on
# the no-parse tripwire (renaming the Board( constructor).
#
# Running the red proof is what found this guard's OWN bug: the first version
# was tab-separated, bash collapsed the Alchitry's empty probeAlias field, and
# the guard flagged the right board with the wrong reason. Reading a green run
# would never have shown that.
# EXTENDED 2026-10-28 (status item 174): board INSTANCES (jop.setup.Instances)
# now carry the unit facts of the boards they cover, so the guard reads them
# too. Moving the two Atari-800 units there would otherwise have dropped them
# from this guard silently -- 9 boards checked became 7, and nothing failed.
# PROVED RED the same day on an instance alias missing from the registry and
# on the instances no-parse tripwire (BOARD_SCALA / INSTANCES / REGISTRY can
# point at copies for exactly that).
# NARROWED 2026-10-31 (status item 173): every unit's facts moved to
# Instances.scala and Board lost the fields, so the Board.scala parse went. A
# board design that grew them back would be checked by nobody -- hence the
# tripwire below, which fails on any of them declared in Board.scala.
# PROVED RED the same day four ways: an alias added back to a board design, an
# instance alias missing from the registry, a CYC5000 unit with no loader (the
# Quartus fallback), and the instances no-parse tripwire.
# MOVED 2026-11-01 (status item 173): the registry is read from the setup
# through jop_setup.py instead of from jtag_probe_map's heredoc. PROVED RED the
# same day on a setup copy with the `wukong` probe deleted (named the
# jop-wukong-1 instance) and with its kind changed to usb-blaster (named the
# tool mismatch).
# MOVED AGAIN 2026-11-01 (step 2): the units are setup/units.toml, read
# through jop_setup.py, so the awk parse of Instances.scala went. PROVED RED
# the same day on a setup copy whose jop-cyc5000-1 lost its loader-board (the
# Quartus fallback, named), one whose units.toml had no unit with a probe (the
# tripwire), and one naming a probe the registry lacks (jop_setup.py refuses
# it before this guard runs).
# EXTENDED 2026-11-03: a load goes through the unit's probe, never through
# Vivado's hw_server (the last section). PROVED RED the same day on the tree
# before the Au moved to openFPGALoader: it named fpga/alchitry-au/Makefile's
# `program` and `flash-programmer`.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: a board that is physically attached must be programmable,
# and the tool it declares must be one that can actually drive its probe.
#
# TWO DEFECTS, ONE CLASS (2026-09-11, items 156/157). Both boards had been
# attached for weeks and neither could be programmed:
#
#   Alchitry Au V2  had consoleAlias but no probeAlias, so hw_verify refused it
#                   before doing anything: "board 'alchitry-au-v2' has no
#                   PROBE_ALIAS in its config". It was the ONE attached board
#                   that could not be hardware-verified at all -- which is why
#                   item 153's 197 unclocked pins survived undetected. Nothing
#                   notices a board that is never tested.
#
#   CYC5000         named no loaderBoard, so HwVerifyDescriptor computed
#                   PROGRAM_TOOL=quartus (the fallback when neither loaderCable
#                   nor loaderBoard is set). Quartus never enumerates this
#                   board's Arrow blaster on 18.1 or 25.1 -- "Error (213013):
#                   Programming hardware cable not detected".
#
# WHY A GUARD AND NOT TWO FIXES. Board.scala's tool choice is a FALLBACK: a
# board that declares neither loader field silently becomes a quartus board. A
# fallback that is wrong for a given probe cannot announce itself, so the cost
# lands on whoever next tries to use the board -- and the failure they see is
# never "the config is wrong". The CYC5000's read as "Read ID failed / SPI
# flash write failed", i.e. dead hardware. It was not.
#
# The probe registry (setup/probes.toml since 2026-11-01, jtag_probe_map's own
# heredoc before) records what is PHYSICALLY attached and what kind of probe
# each unit has. This guard is the join between that physical truth and the
# instances' declarations.
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

BOARD_SCALA=${BOARD_SCALA:-hardware/src/main/scala/hw/Board.scala}
# The probe registry is the setup's (status item 173): setup/probes.toml, or
# $JOP_SETUP/probes.toml -- point JOP_SETUP at a copy to prove this red.
REGISTRY="$(python3 fpga/scripts/jop_setup.py where 2>/dev/null || echo setup)/probes.toml"

INSTANCES="${REGISTRY%probes.toml}units.toml"

[ -r "$BOARD_SCALA" ] || { echo "  FAIL cannot read $BOARD_SCALA"; exit 2; }
PROBES=$(python3 fpga/scripts/jop_setup.py table probes) || {
  echo "  FAIL cannot read the probe registry ($REGISTRY)"; exit 2; }
UNITS=$(python3 fpga/scripts/jop_setup.py table units) || {
  echo "  FAIL cannot read the units ($INSTANCES)"; exit 2; }

# --- probe registry: alias -> kind ----------------------------------------
# `alias|serial|kind|description` rows, one per probe.
kind_of() {
  command grep -E "^$1\|" <<<"$PROBES" | cut -d'|' -f3
}

# Which tool can drive which kind. `usb-blaster` is the odd one out: the
# openFPGALoader busdev patch covers dirtyJtag only, so its usb-blaster driver
# still grabs the first vid:pid match and Quartus is the correct tool there.
# Everything else -- FTDI parts, CMSIS-DAP, RP2040 dirtyJtag -- Quartus cannot
# see at all.
tool_for_kind() {
  case "$1" in
    usb-blaster) echo quartus ;;
    *)           echo openfpgaloader ;;
  esac
}

fail=0
problems=""
checked=0

instances=0

note() { problems="$problems        $1"$'\n'; fail=1; }

# --- walk the Board( ... ) blocks -----------------------------------------
# Each board is `  def Name = Board(` down to the next such line. awk emits one
# record per board: name|probeAlias|consoleAlias|loader
#
# NOT tab-separated. Bash treats tab as IFS WHITESPACE, so `read` collapses a
# run of them into one delimiter and an empty middle field shifts everything
# left. That is not hypothetical: with tabs, the Alchitry's empty probeAlias
# made `read` slide its consoleAlias into $probe, and this guard reported the
# right board for the wrong reason -- a tool mismatch rather than the missing
# probeAlias that was actually there.
while IFS='|' read -r kind bname probe console loader; do
  [ -n "$bname" ] || continue

  # A board with a serial console is a board someone talks to, i.e. one that is
  # attached and meant to be run. It must also be programmable.
  if [ -n "$console" ] && [ -z "$probe" ]; then
    note "$bname — consoleAlias '$console' but NO probeAlias; hw_verify refuses this board outright, so it can never be hardware-verified"
    continue
  fi

  [ -n "$probe" ] || continue
  checked=$(( checked + 1 ))
  instances=$(( instances + 1 ))

  kind=$(kind_of "$probe")
  if [ -z "$kind" ]; then
    note "$bname — probeAlias '$probe' is not in $REGISTRY; jtag_probe_map cannot resolve it to a serial"
    continue
  fi

  want=$(tool_for_kind "$kind")
  # HwVerifyDescriptor.scala: loaderCable or loaderBoard => openfpgaloader,
  # otherwise quartus. Mirror that rule here rather than guessing.
  if [ -n "$loader" ]; then have=openfpgaloader; else have=quartus; fi

  if [ "$want" != "$have" ]; then
    if [ "$want" = openfpgaloader ]; then
      note "$bname — probe '$probe' is kind $kind, tool is quartus; quartus cannot enumerate it. Declare loaderBoard or loaderCable."
    else
      note "$bname — probe '$probe' is kind $kind, tool is openfpgaloader; the busdev patch does not cover usb-blaster, so it takes whichever probe enumerated first. Drop loaderBoard/loaderCable and use quartus."
    fi
  fi
done < <(
# The units, as jop_setup.py reads setup/units.toml:
# name|assemblies|macs|probe|console|loader-cable|loader-board|...
# -> instance|name|probe|console|loader
cut -d'|' -f1,4,5,6,7 <<<"$UNITS" |
  awk -F'|' '{ print "instance|" $1 "|" $2 "|" $3 "|" $4 $5 }'
)

# Unit facts belong to instances (UnitFacts.scala defines their type), and
# no board design may carry one, nor may Board declare the fields.
leaked=$(command grep -nE '(probeAlias|consoleAlias|loaderCable|loaderBoard)[[:space:]]*(=|:)' "$BOARD_SCALA")
if [ -n "$leaked" ]; then
  echo "  FAIL $BOARD_SCALA carries unit facts again -- they belong to an instance in $INSTANCES:"
  printf '        %s\n' "$leaked"
  exit 1
fi
if [ "$instances" -eq 0 ]; then
  echo "  FAIL read no units with a probe out of $INSTANCES"
  echo "       It is asserting nothing."
  exit 1
fi

if [ "$fail" -ne 0 ]; then
  echo "  FAIL board probe/tool declarations do not match the probe registry:"
  printf '%s' "$problems"
  echo "       $REGISTRY records what is physically attached and what kind of"
  echo "       probe each board has. An instance's tool choice is a FALLBACK --"
  echo "       a unit naming neither loaderCable nor loaderBoard silently"
  echo "       becomes a quartus unit -- so a mismatch surfaces as a hardware"
  echo "       fault, not a config error. The CYC5000's read as a dead board."
  exit 1
fi

# --- a load goes through the unit's probe, not Vivado's hw_server ---------
# Vivado's hw_server takes whatever JTAG targets it finds, and nothing here
# maps a unit's probe onto one of them: jtag_probe_map resolves a probe to a
# bus:dev for openFPGALoader and to a cable for quartus_pgm. The Au's program
# scripts took hw_server's first target (refusing a second), and its DDR3
# exerciser's took the first outright, while hw_verify loaded the same board
# through its probe. A make target that runs a script which loads through
# hw_server -- program_hw_devices, program_hw_cfgmem -- fails here.
hw_loads=""
while IFS= read -r t; do
  [ -f "$t" ] || continue
  sed -e 's/#.*//' "$t" | command grep -qE 'program_hw_(devices|cfgmem)' || continue
  s=$(basename "$t")
  while IFS= read -r m; do
    [ -f "$m" ] || continue
    h=$(sed -e 's/#.*//' "$m" | command grep -nF "$s" | sed "s|^|$m:|")
    [ -n "$h" ] && hw_loads="$hw_loads$h"$'\n'
  done < <(git ls-files --cached --others --exclude-standard -- 'fpga/*Makefile' 'fpga/*.mk')
done < <(git ls-files --cached --others --exclude-standard -- 'fpga/*.tcl')
if [ -n "$hw_loads" ]; then
  echo "  FAIL a make target loads an FPGA through Vivado's hw_server, not the unit's probe:"
  printf '%s' "$hw_loads" | sed 's/^/        /'
  echo "       Load through openFPGALoader with the unit's loader and probe, as"
  echo "       vivado.mk's program-bit and hw_verify do (fpga/unit.mk: LOADER, BOARD_ALIAS)."
  exit 1
fi

echo "  $instances board instances with a probe, all reachable and on a tool that can drive it"
echo "  no make target loads an FPGA through Vivado's hw_server"
