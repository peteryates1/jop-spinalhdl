#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "verify against the artefact".
# PROVED RED 2026-09-04 by dropping `$(REV).sdc: $(GEN_STAMP)` from fpga/quartus.mk — it named three boards.
# EXTENDED 2026-11-03 (status item 173), section 3: every rule that elaborates
# from Scala depends on every source sbt compiles. PROVED RED the same day on
# the tree with the hardware layer moved to hardware/ and the flows not yet
# changed: it named 27 rules in 15 boards -- every RTL stamp and every unit
# descriptor -- each missing the six hardware sources. Also red on unit.mk
# alone without the hardware layer (the descriptors only), on scala.mk
# searching spinalhdl/ alone (the stamps only), and on a board Makefile that
# stops with an error, at its first line or its last; green on an untracked
# third project, which scala.mk finds.
# EXTENDED 2026-12-25 (status item 220, step 3.2.3): a preset that is a data
# file (presets/<assembly>/<name>.toml) is an input wherever the Scala sources are --
# Const.java, with ConfigToml, PresetFiles and PresetSwitches, and every rule
# that elaborates, the unit descriptor's too. PROVED RED on the first preset
# file, presets/wukong-xc7a100t/wukongSdram.toml: "Const.java does not depend on
# presets/wukong-xc7a100t/wukongSdram.toml" with java/Makefile unchanged; then, with
# fpga/scala.mk's PRESET_SRC dropped, the 14 generate stamps ("misses 1 of 1
# preset files") and, with unit.mk's dropped, the 14 unit descriptors.
# EXTENDED 2026-12-26 (status item 220, step 3.7): so is a board or an assembly
# that is a data file (boards/<name>.toml, boards/assemblies/<name>.toml), which
# Board.scala held until then. PROVED RED on the 29 of them with the three make
# files unchanged: "Const.java does not depend on boards/a-e115fb.toml"; then the
# 14 generate stamps and the 14 unit descriptors, each "misses 29 of 86 preset and
# board files".
# EXTENDED 2026-12-26 (status item 224): so are the layouts that ConstGenerator
# imports from jop.memory. PROVED RED on java/Makefile as it was: "Const.java does not
# depend on jop/memory/ClassLayout.scala". And an app whose Makefile includes another
# app's is checked by that one; PROVED RED with config.mk taken out of Small's: Small
# and Java8 both FAIL.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: a config change must reach the GENERATED CONSTRAINTS, not
# just the RTL.
#
# fpga/quartus.mk wrote the .sdc and setup_proj.tcl from rules with NO
# PREREQUISITES, so they were build-once artefacts: written on the first build
# and never regenerated, whatever changed underneath. $(GEN_STAMP) depends on
# $(SCALA_SRC), so the RTL re-elaborated on any Scala change -- but the two
# generators producing the PINS, the device string, TOP_LEVEL_ENTITY, the I/O
# standards and the CLOCK PERIOD did not. Changing a pin in Board.scala and
# running `make build` therefore SUCCEEDED, fitting new RTL against the previous
# run's assignments, and quartus_sta reported timing met against the wrong
# constraint. Nothing in the flow noticed.
#
# WHY THIS ASSERTS THE RULE DATABASE AND NOT AN OBSERVED REBUILD. The obvious
# test -- touch a Scala file, run `make -n`, look for the generators -- passes
# for the WRONG REASON on a cold tree, where every target is out of date and
# everything runs regardless. It also passes on a warm tree whose .jop is
# missing, because $(GEN_STAMP) is then permanently stale and cascades. Both
# were observed while writing this. `make -p` reports the dependency edge
# itself, which is the thing that actually has to hold.
#
# Usage: .github/scripts/check-generated-deps.sh
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
fail=0

# Every board that folds onto the shared Quartus flow.
boards=$(grep -ln 'include ../quartus.mk' fpga/*/Makefile | sed 's|fpga/||;s|/Makefile||')

for board in $boards; do
  printf '  %-30s ' "$board"

  db=$(make -C "fpga/$board" -p -n 2>/dev/null)
  if [ -z "$db" ]; then
    echo "SKIP (make could not read this board)"
    continue
  fi

  # Which branch of quartus.mk is live? A board driving a standalone
  # BoardDesign sets GEN_MAKES_PROJECT=yes and its generator emits the .sdc and
  # the project Tcl in one pass, so those two rules do not exist -- there the
  # edge that matters is .qsf -> .generated.
  sdc_rule=$(grep -E '^[^ |#]*\.sdc:' <<<"$db" | head -1)
  tcl_rule=$(grep -E '^[^ |#]*setup_proj\.tcl:' <<<"$db" | head -1)

  problems=""
  if [ -n "$sdc_rule" ] || [ -n "$tcl_rule" ]; then
    for rule in "$sdc_rule" "$tcl_rule"; do
      [ -z "$rule" ] && continue
      target=${rule%%:*}
      prereqs=${rule#*:}
      # Whitespace-only prerequisites means the rule fires once and never again.
      if [ -z "${prereqs// /}" ]; then
        problems="$problems $(basename "$target")"
      fi
    done
  else
    qsf_rule=$(grep -E '^[^ |#]*\.qsf:' <<<"$db" | head -1)
    if [ -n "$qsf_rule" ]; then
      prereqs=${qsf_rule#*:}
      [ -z "${prereqs// /}" ] && problems=" $(basename "${qsf_rule%%:*}")"
    fi
  fi

  if [ -n "$problems" ]; then
    echo "FAIL — generated with no prerequisites:$problems"
    fail=1
  else
    echo "ok"
  fi
done

if [ "$fail" -ne 0 ]; then
  cat <<'EOF'

A generated project or constraint file has no prerequisites, so it is written
once and never regenerated. A later config change will reach the RTL and not
the constraints, and the build will succeed while being wrong.

Give the rule the same dependency $(GEN_STAMP) carries.
EOF
  exit 1
fi

echo "  all Quartus flows regenerate their constraints"

# ---------------------------------------------------------------------------
# THE GAP IS DECLARED, NOT SILENT.
#
# The check above enumerates boards by `include ../quartus.mk`, so it reaches
# SEVEN of twelve. Item 57 closed on 2026-08-31 claiming "every board build now
# reads generated constraints" and "the tracked .xdc/.qsf files that remain are
# no longer INPUTS" -- but the Vivado flows pass tracked .xdc on the command
# line, and two of those lines predate the item by five days. The claim was
# already false when it was written, and nothing could say so, because the
# guard's board list quietly excluded every flow that would have contradicted
# it. A guard that enumerates its own subjects decides what it is allowed to
# find.
#
# This does not close the gap -- converting the Vivado flows is item 149 -- it
# makes the gap COUNTABLE and stops it growing unnoticed. A new board outside
# the Quartus flow must be added here, which is the moment to ask whether it
# generates its constraints.
# ---------------------------------------------------------------------------
declared_unguarded="alchitry-au alchitry-au-ddr3-test cluster-carrier-mesh colorlight-db-i5 colorlight-db-i9plus colorlight-i5 qmtech-xc7a100t-dbfpga-v5 qmtech-xc7a100t-wukong qmtech-xc7k325t"

# fpga/design is no board but the one recipe for all of them (status item 247). Its constraints are
# written by jop.generate.DesignFlowMain with design.mk; the fingerprint is taken of them after that,
# and every kind of build begins at the fingerprint. Read out of the file: make's rule database would
# start sbt here, for design.mk is a makefile that it renews.
design=fpga/design/Makefile
for edge in '$(DESIGN_MK): $(SCALA_SRC)' '$(GEN_STAMP): $(SCALA_SRC)' '$(FINGERPRINT): $(GEN_STAMP) $(DESIGN_MK)' \
            '$(BIT): $(FINGERPRINT)' '$(BUILD)/$(TOP).json: $(FINGERPRINT)' '$(BUILD)/$(REV).qsf: $(FINGERPRINT)'; do
  grep -qF -- "$edge" "$design" || { echo "  FAIL $design has lost the rule  $edge"; fail=1; }
done
for flow in vivado nextpnr quartus; do
  sed -n "/,\$(FLOW)\?,\?$flow)\|($(printf '%s' '$(FLOW)'),$flow)/,/^else\|^endif/p" "$design" | grep -q '^CONSTRAINTS *=' ||
    { echo "  FAIL $design takes no constraints into the fingerprint of a $flow build"; fail=1; }
done
[ "$fail" = 0 ] && echo "  fpga/design builds from the fingerprint of what it has just written"

all_boards=$(ls fpga/*/Makefile 2>/dev/null | grep -v '^fpga/design/' | sed 's|fpga/||;s|/Makefile||' | sort)
unguarded=$(comm -23 <(printf '%s\n' "$all_boards") <(printf '%s\n' "$boards" | sort))
undeclared=$(comm -23 <(printf '%s\n' "$unguarded") <(printf '%s\n' $declared_unguarded | sort))

if [ -n "$undeclared" ]; then
  echo "  FAIL board(s) outside the constraint check and not declared:"
  printf '%s\n' "$undeclared" | sed 's/^/        /'
  echo "       Either fold the board onto quartus.mk, or add it to"
  echo "       declared_unguarded here and record why in item 149."
  fail=1
fi

# ---------------------------------------------------------------------------
# EVERY TRACKED CONSTRAINT FILE A BUILD READS IS DECLARED, BY FLOW -- items
# 149, 153 and 159.
#
# What a flow reads is taken from the board's OWN RULE DATABASE (`make -p`),
# with each `.xdc`/`.lpf` named in a recipe expanded through the database's
# variables to the path the build will pass. A path under build/ is generated;
# anything else in the tree is a TRACKED file, and every (file, target) pair
# must be declared below -- with why it is hand-written, or what blocks
# generating it -- or this fails. A declared pair no target reads any more
# fails too, so the list can only shrink by being edited.
#
# The version this replaced matched `$(CONSTRAINTS)/`, `$(XDC)/` and
# `$(SHARED_XDC)/` in the Makefile text and keyed the declarations by file
# NAME. So it missed every tracked file reached any other way -- the Alchitry
# DDR3 exerciser's `$(CURDIR)/vivado/constraints/alchitry_au_v2.xdc`, the
# i9+'s `$(CURDIR)/constraints/sdr_cdc.xdc` -- and once a name was declared
# for one flow it was allowed in all of them. Item 149's lesson again, one
# level down: a guard that enumerates its subjects by a pattern decides what
# it is allowed to find. Every board is scanned now, not only those outside
# quartus.mk.
#
# A script a recipe runs from the board's own directory is read too: a
# `.xdc` it names that exists under that board is a read by that target.
# (fpga/scripts/vivado_*.tcl read only JOP_XDC, which the recipe names.)
# Not scanned: fpga/bringup/, whose jigs are hand-constrained by design.
#
# PROVED RED 2026-12-09 on the tree before items 149/153/159 (86463914),
# with the declarations below: it named alchitry-au:project reading
# alchitry_au_v2.xdc (the JOP flow item 153 found unclocked),
# colorlight-db-i9plus:build reading sdr_cdc.xdc, the Wukong's
# jop-sdram-build and jop-sdram-smp-bitstream reading wukong_sdr_cdc.xdc,
# and its ddr3-build and ddr3-smp-bitstream reading wukong_ddr3.xdc -- six
# reads, two of which the old regex could not see. Also red on a declared
# pair no flow reads (stale), and on an `.xdc` token that does not expand.
# ---------------------------------------------------------------------------
cons_out=$(python3 - <<'PY'
import os, re, subprocess

root = os.getcwd()

# path | board:target | kind | why. kind is `design` (hand-written on purpose:
# no JopConfig knows these facts, or the design is not a JopConfig build) or
# `gap` (should be generated; what blocks it).
DECLARED = """
fpga/constraints/sdram_sdr.xdc|qmtech-xc7a100t-wukong:sdram-build|design|SDR SDRAM interface timing for the stand-alone SdramExerciserWukongTop, not a JOP build
fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_sdram.xdc|qmtech-xc7a100t-wukong:sdram-build|design|stand-alone bring-up exerciser (SdramExerciserWukongTop): a j10_led debug bank and a clk_in port no JopTop has
fpga/qmtech-xc7a100t-dbfpga-v5/vivado/constraints/uart_echo.xdc|qmtech-xc7a100t-dbfpga-v5:create-uart-echo|design|stand-alone bring-up exerciser, not a JOP build
fpga/qmtech-xc7a100t-dbfpga-v5/vivado/constraints/uart_loopback.xdc|qmtech-xc7a100t-dbfpga-v5:loopback-create|design|stand-alone bring-up exerciser, not a JOP build
fpga/qmtech-xc7a100t-dbfpga-v5/vivado/constraints/uart_txgen.xdc|qmtech-xc7a100t-dbfpga-v5:txgen-create|design|stand-alone bring-up exerciser, not a JOP build
fpga/qmtech-xc7k325t/constraints/board.xdc|qmtech-xc7k325t:build|design|shut-down on overheating (small heat sink), and no DCI on the DDR3 (no reference resistors): facts no JopConfig knows
fpga/alchitry-au/vivado/constraints/alchitry_au_v2.xdc|alchitry-au:flash-programmer|design|FlashProgrammerDdr3Top is a stand-alone top, not a JopConfig preset, and names its UART usb_rx/usb_tx
fpga/alchitry-au/vivado/constraints/flash.xdc|alchitry-au:flash-programmer|design|SPI configuration-flash pins and properties for the stand-alone flash programmer
fpga/alchitry-au-ddr3-test/vivado/constraints/alchitry_au_v2.xdc|alchitry-au-ddr3-test:project|design|stand-alone DDR3 exerciser (Ddr3ExerciserTop), not a JopConfig preset
fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_dual.xdc|qmtech-xc7a100t-wukong:dual-build|gap|XdcGeneratorMain calls JopConfig.system, which requires a single-system config; a two-system preset needs the generator to iterate .systems and merge their pins and clocks. Generator feature, no hardware risk to develop
fpga/alchitry-au/vivado/constraints/alchitry_au_v2.xdc|alchitry-au:project-flash|gap|BLOCKED with the flash-boot flow (item 82): it depends on generate-flash, which stops before Vivado runs, and create_project_flash.tcl reads the tracked file. A flash preset must take the generated XDC plus flash.xdc
fpga/alchitry-au/vivado/constraints/flash.xdc|alchitry-au:project-flash|design|SPI configuration-flash properties, read beside the pins (item 82 blocks the flow)
"""
declared = {}
for line in DECLARED.strip().splitlines():
    path, where, kind, why = line.split('|', 3)
    assert kind in ('design', 'gap'), line
    declared[(path, where)] = kind

var_re = re.compile(r'^([A-Za-z_][A-Za-z0-9_.-]*) (?::{1,3}=|\?=|=) ?(.*)$')
rule_re = re.compile(r'^([^\s#:][^:=]*?):(?:\s|$)')
ref_re = re.compile(r'\$[({]([A-Za-z0-9_]+)[)}]')
tok_re = re.compile(r'((?:\$[({][A-Za-z0-9_]+[)}]|[A-Za-z0-9_./+-])+\.(?:xdc|lpf))(?![A-Za-z0-9_])')
tcl_re = re.compile(r'((?:\$[({][A-Za-z0-9_]+[)}]|[A-Za-z0-9_./+-])+\.tcl)(?![A-Za-z0-9_])')

fails, seen, reads = [], set(), 0

def expand(s, vs, depth=0):
    if depth > 20:
        return s
    return ref_re.sub(lambda m: expand(vs[m.group(1)], vs, depth + 1) if m.group(1) in vs else m.group(0), s)

def classify(board, target, path, via=''):
    global reads
    rel = os.path.relpath(os.path.normpath(path), root)
    if rel.startswith('build' + os.sep):
        return
    if rel.startswith('..'):
        fails.append(f'{board}:{target} reads {path}, outside the repository')
        return
    reads += 1
    key = (rel, f'{board}:{target}')
    seen.add(key)
    if key not in declared:
        fails.append(f'{board}:{target} reads TRACKED {rel}{via} -- not declared')

for b in sorted(os.listdir('fpga')):
    bdir = os.path.join(root, 'fpga', b)
    if not os.path.isfile(os.path.join(bdir, 'Makefile')):
        continue
    db = subprocess.run(['make', '-C', bdir, '-p', '-n', '--eval', '.jop-no-goal: ;', '.jop-no-goal'],
                        capture_output=True, text=True).stdout
    vs, recipes, target, cmd = {}, {}, None, ''
    for line in db.splitlines():
        if line.startswith('\t'):
            if target is None:
                continue
            cmd += line[1:]
            if cmd.endswith('\\'):
                cmd = cmd[:-1] + ' '
                continue
            if not cmd.lstrip().startswith('#'):
                recipes.setdefault(target, set()).add(cmd)
            cmd = ''
            continue
        cmd = ''
        m = var_re.match(line)
        if m and not line.startswith('#'):
            vs.setdefault(m.group(1), m.group(2))
            continue
        m = rule_re.match(line)
        if m:
            target = m.group(1).strip()
        elif not line.startswith('#'):
            target = None
    for target, cmds in sorted(recipes.items()):
        for raw in cmds:
            # The whole line, so a file named through a variable whose VALUE
            # ends in .xdc (JOP_XDC=$(GEN_XDC)) is seen too. Make functions
            # ($(abspath ...)) are left as they are; the paths inside expand.
            c = expand(raw, vs)
            for m in tok_re.finditer(c):
                if c[:m.start()].rstrip().endswith('--write'):
                    continue  # an output: a generator writing a constraint file
                path = m.group(1)
                if '$' in path:
                    fails.append(f'{b}:{target}: cannot expand {path} in: {raw.strip()[:120]}')
                    continue
                classify(b, target, path if os.path.isabs(path) else os.path.join(bdir, path))
            for m in tcl_re.finditer(c):
                tcl = m.group(1)
                tcl = tcl if os.path.isabs(tcl) else os.path.join(bdir, tcl)
                if not (os.path.isfile(tcl) and os.path.normpath(tcl).startswith(bdir + os.sep)):
                    continue
                for tl in open(tcl, errors='replace'):
                    if tl.lstrip().startswith('#'):
                        continue
                    for name in re.findall(r'([A-Za-z0-9_]+\.xdc)', tl):
                        hits = [os.path.join(d, name) for d, _, fs in os.walk(bdir) if name in fs]
                        for h in hits:
                            classify(b, target, h, via=f' (through {os.path.relpath(tcl, root)})')

for key in sorted(set(declared) - seen):
    fails.append(f'declared, and no target reads it any more: {key[1]} -> {key[0]}')

for f in fails:
    print('FAIL ' + f)
n_design = sum(1 for k in seen if declared.get(k) == 'design')
n_gap = sum(1 for k in seen if declared.get(k) == 'gap')
print(f'COUNTS {reads} {n_design} {n_gap}')
PY
)
if command grep -q '^FAIL' <<<"$cons_out" || ! command grep -q '^COUNTS' <<<"$cons_out"; then
  command grep '^FAIL' <<<"$cons_out" | sed 's/^FAIL /  FAIL /'
  command grep -q '^COUNTS' <<<"$cons_out" || echo "  FAIL the constraint scan printed no counts: it did not run"
  cat <<'EOF'

A build reads a tracked constraint file that is not declared for that target,
or a declaration names a read no target makes any more.

A JopConfig build takes its constraints from XdcGenerator/LpfGenerator/
QuartusProject, written under build/. If a hand-written file really is needed,
declare the (file, board:target) pair in this script with why no JopConfig
can know it, or with what blocks generating it (items 149, 153, 159).
EOF
  exit 1
fi
read -r _ n_reads n_design n_gap <<<"$(command grep '^COUNTS' <<<"$cons_out")"
echo "  tracked constraints read by a build: $n_reads, $n_design by design, $n_gap gap -- items 149, 153, 159"

# ---------------------------------------------------------------------------
# No board may shadow a rule from a shared include.
#
# fpga/qmtech-xc7a100t-wukong/Makefile redefined `generate:`, which
# fpga/vivado.mk also defines. Make keeps the LAST recipe and accumulates the
# prerequisites of both, so `make ddr3-smp-generate` re-entered with
# CFG="wukongSmp 4", satisfied the stamp for that config, and then ran the
# board's own recipe -- hardcoded to $(BRAM_CFG) -- elaborating wukongBram on
# top. Make had been printing "overriding recipe for target" on every build of
# that board for as long as it existed, and nobody read it.
#
# A warning that is normal is a warning nobody reads, so this makes it fatal.
# ---------------------------------------------------------------------------
shadow_fail=0
for mk in fpga/*/Makefile; do
  board=$(basename "$(dirname "$mk")")
  warns=$(make -C "fpga/$board" -n -p 2>&1 >/dev/null \
          | grep -E 'warning: (overriding|ignoring old) recipe' | head -4)
  if [ -n "$warns" ]; then
    echo "  FAIL $board shadows a shared rule:"
    sed 's/^/       /' <<<"$warns"
    shadow_fail=1
  fi
done

if [ "$shadow_fail" -ne 0 ]; then
  cat <<'EOF'

A board Makefile redefines a target that a shared include also defines. Make
keeps the last recipe but the prerequisites of BOTH, so the surviving recipe can
run against a config it was not written for -- silently, since it succeeds.

Rename the board-local target, or make it honour $(CFG) so the shared rule can
stand on its own.
EOF
  exit 1
fi

echo "  no board shadows a shared rule"

# ---------------------------------------------------------------------------
# (A check stood here until 2026-11-02 that the Wukong's DDR3 clk_wiz script
# sourced MigProfile's frequency fragment from where it was written. The
# script and the fragment are gone: the design's PLL definition carries MIG's
# input, and JopConfig refuses one its MigProfile does not demand -- status
# item 173.)
# ---------------------------------------------------------------------------

# ---------------------------------------------------------------------------
# Const.java must depend on everything that decides an I/O address.
#
# Status item 120, from the B2 boundary review. `java/Makefile` listed
# ConstGenerator.scala, JopConfig.scala and JopCoreConfig.scala -- and none of
# the files that actually assign addresses. The RTL regenerates from Scala on
# every build; Const.java did not, so moving a device or changing an addrBits
# left the hardware in one place and the constants in another.
#
# That is the same defect as the .sdc above, one directory over: a generated
# artefact whose prerequisites omit an input that determines its content. Its
# failure is TROUBLESHOOTING.md's first entry -- reads and writes land on the
# wrong device and the board looks dead.
# ---------------------------------------------------------------------------
# ABSENCE MUST FAIL, NOT SKIP. This searched for a rule under
# runtime/src/jop/com/jopdesign/sys/, where Const.java lived before the
# build-tree move; it now lives at build/<config>/java/gen/com/jopdesign/sys/.
# The pattern matched nothing, and because the whole block was wrapped in
# `if [ -n "$const_rule" ]` it skipped in SILENCE -- it did not even print its
# own ok line, so nothing among the other passes showed it had stopped
# checking. It has been asserting nothing since the move, while being cited as
# evidence in item 120's record. A guard that cannot find its subject must say
# so.
#
# JOP_PRESET is passed because config.mk resolves the config directory through
# sbt when JOP_CFG_DIR is unset; without it an sbt failure yields the same
# empty result as a missing rule.
# REQUIRE A PREREQUISITE AFTER THE COLON. `make -p` lists the SAME target once
# per path spelling it was reached by -- absolute from a sub-make, ../../ from
# an app directory, ../ from java/ -- and only the last carries the
# prerequisite list; the others are bare "Implicit rule search" stubs. Taking
# head -1 of the bare form made this guard report that Const.java depends on
# nothing, which is a false FAIL on a correct Makefile.
# RESOLVE THE CONFIG DIR WITHOUT sbt. config.mk only shells out to sbt when
# JOP_CFG_DIR is undefined, and on a cold checkout that run has nothing to
# resolve against, so config.mk hits its own $(error) and `make -p` emits no
# database at all -- indistinguishable from a missing rule. That is exactly how
# this guard failed in CI while passing locally: `check-build-guards` is
# checkout + `make check-build` with no build step and a 5-minute budget, so it
# is ALWAYS cold, and every local tree that has ever built is warm.
#
# The value is synthetic on purpose. This guard asserts the SHAPE of the rule --
# which prerequisites sit after the colon -- and that text is identical whatever
# the config directory is called. Setting it keeps the guard hermetic: no sbt,
# no network, no dependence on build/ existing.
const_rule=$(make -C java -p -n JOP_PRESET="${JOP_PRESET:-ep4cgx150Serial}" \
                  JOP_CFG_DIR="${JOP_CFG_DIR:-build/${JOP_PRESET:-ep4cgx150Serial}}" 2>/dev/null \
             | grep -E '^[^ |#]*/gen/com/jopdesign/sys/Const\.java: +[^ ]' | head -1)
if [ -z "$const_rule" ]; then
  echo "  FAIL no rule in the database builds Const.java"
  echo "       the guard could not find its subject -- the path moved, or the"
  echo "       config directory did not resolve. It is not passing; it is blind."
  exit 1
fi
if [ -n "$const_rule" ]; then
  missing=""
  for f in IoAddressAllocator.scala DeviceTypes.scala DeviceInstance.scala JopMemoryConfig.scala; do
    grep -qF "$f" <<<"$const_rule" || missing="$missing $f"
  done
  if [ -n "$missing" ]; then
    echo "  FAIL Const.java does not depend on:$missing"
    echo "       these decide I/O addresses; without them it goes silently stale"
    exit 1
  fi
  echo "  Const.java depends on everything that decides an I/O address"
  # A UNIT'S NETWORK IDENTITY TOO (status item 174, step 2): its MAC and
  # hostname come from its board instance, so a changed MAC must regenerate
  # Const.java -- the same class of defect as item 120, for a different input.
  # Since 2026-11-01 (status item 173, step 2) the units are setup/units.toml
  # -- or $JOP_SETUP/units.toml -- and jop/setup/*.scala is only their reader.
  # PROVED RED that day on java/Makefile still listing Instances.scala alone.
  if ! grep -qE "(^|[ /])setup/units\.toml( |$)" <<<"$const_rule"; then
    echo "  FAIL Const.java does not depend on setup/units.toml"
    echo "       a unit's MAC and hostname come from there; without it a changed"
    echo "       MAC leaves every image with the old one"
    exit 1
  fi
  if ! grep -qF "jop/setup/Instances.scala" <<<"$const_rule"; then
    echo "  FAIL Const.java does not depend on jop/setup/Instances.scala"
    echo "       it reads the units; a change to how it reads them must regenerate"
    exit 1
  fi
  # And the type that formats it, with the shared MAC every unit-less image
  # gets (status item 173, 2026-10-31: moved out of Board.scala, which was
  # never a prerequisite, so a changed fallback MAC went stale until then).
  if ! grep -qF "jop/config/UnitFacts.scala" <<<"$const_rule"; then
    echo "  FAIL Const.java does not depend on jop/config/UnitFacts.scala"
    echo "       NetIdentity -- the MAC format and the shared fallback MAC -- is"
    echo "       there; without it a changed fallback leaves images stale"
    exit 1
  fi
  echo "  Const.java depends on the board instances that give a unit its MAC"
  # A PRESET THAT IS A DATA FILE (status item 220, step 3.2.3) decides
  # Const.java as JopConfig.scala did: presets/<assembly>/<name>.toml, and what reads it
  # (ConfigToml, PresetFiles) and varies it (PresetSwitches).
  for f in $(git ls-files --cached --others --exclude-standard -- 'presets/*.toml') \
           jop/config/ConfigToml.scala jop/config/PresetFiles.scala jop/config/PresetSwitches.scala \
           $(git ls-files --cached --others --exclude-standard -- 'boards/*.toml') hw/BoardFiles.scala; do
    if ! grep -qF "$f" <<<"$const_rule"; then
      echo "  FAIL Const.java does not depend on $f"
      echo "       a preset or a board as data, or what reads it: without it a changed one"
      echo "       leaves Const.java and every image built on it stale"
      exit 1
    fi
  done
  echo "  Const.java depends on the presets and boards that are data files, and on what reads them"
  # A REGIF DEVICE'S OWN SOURCE (status item 220, step 3.3.3): its registers are
  # described there, and Const.java, its Java driver and the SVD are written
  # from that description. So the RTL source is an input here, with what reads
  # the description and what writes from it. The devices are found, not listed.
  # PROVED RED 2026-12-25 on java/Makefile without them: "Const.java does not
  # depend on jop/io/Gpio.scala".
  devices=$(command grep -rlE 'with RegIfDevice( |$|\{)' --include='*.scala' spinalhdl/src/main/scala | sed 's|.*/scala/||' | sort)
  if [ -z "$devices" ]; then
    echo "  FAIL no RegIf device found under spinalhdl/src/main/scala: the scan is blind"
    exit 1
  fi
  for f in $devices jop/io/RegIfMap.scala jop/io/JopIoBusInterface.scala jop/io/DeviceRegisters.scala \
           jop/config/DeviceRegistry.scala jop/generate/JavaDriver.scala \
           $(cd hardware/src/main/scala && ls hw/periph/*.scala); do
    if ! grep -qF "$f" <<<"$const_rule"; then
      echo "  FAIL Const.java does not depend on $f"
      echo "       a device's registers, or what writes its driver and constants from"
      echo "       them: without it a moved register leaves Java addressing the old one"
      exit 1
    fi
  done
  echo "  Const.java depends on the register descriptions its drivers are written from"
  # AND ON THE LAYOUTS IT COPIES (status item 224): the class structures, the handles,
  # the exception codes and the I/O addresses are objects of jop.memory that
  # ConstGenerator imports by name. Until 2026-12-26 none of their files was listed: a
  # change of one left Const.java, and so the runtime and the linker, with the old one.
  names=$(sed -n 's/^import jop\.memory\.{\(.*\)}$/\1/p' spinalhdl/src/main/scala/jop/generate/ConstGenerator.scala | tr -d ' ' | tr ',' '\n')
  if [ -z "$names" ]; then
    echo "  FAIL ConstGenerator.scala has no 'import jop.memory.{...}' line: the scan is blind"
    exit 1
  fi
  for n in $names; do
    f=$(command grep -rlE "^object $n( |\$|\{)" --include='*.scala' spinalhdl/src/main/scala | sed 's|.*/scala/||')
    if [ -z "$f" ] || ! grep -qF "$f" <<<"$const_rule"; then
      echo "  FAIL Const.java does not depend on ${f:-the file of $n}, which $n is in"
      exit 1
    fi
  done
  echo "  Const.java depends on the layouts it copies: $(echo $names)"
  # A NAMED UNIT GETS ITS OWN JAVA TREE (status item 174, step 4): its image
  # carries its MAC, so two units of one preset must not share one. With
  # JOP_INSTANCE set, Const.java must be written under java/<instance>/ and
  # generated for that instance.
  inst_db=$(make -C java -p -n JOP_PRESET="${JOP_PRESET:-ep4cgx150Serial}" \
                 JOP_CFG_DIR="${JOP_CFG_DIR:-build/${JOP_PRESET:-ep4cgx150Serial}}" \
                 JOP_INSTANCE=jop-check-unit 2>/dev/null)
  if ! grep -qE '^[^ |#]*/java/jop-check-unit/gen/com/jopdesign/sys/Const\.java: +[^ ]' <<<"$inst_db"; then
    echo "  FAIL JOP_INSTANCE does not move Const.java into the unit's own Java tree"
    echo "       two units of one preset would overwrite each other's MAC"
    exit 1
  fi
  if ! grep -qE '^CONST_ARGS :?= .*--instance jop-check-unit' <<<"$inst_db"; then
    echo "  FAIL JOP_INSTANCE is not passed to ConstGeneratorMain as --instance"
    exit 1
  fi
  echo "  a named unit's Const.java goes into its own Java tree, for that unit"
fi

# ---------------------------------------------------------------------------
# 2. THE APP'S .jop MUST DEPEND ON THE TOOL THAT PRODUCES IT — status item 140.
#
# `make -C java/apps/<X>` ran JOPizer from whatever tools/dist/jopizer.jar
# happened to be on disk. A change under java/tools/src compiled into nothing:
# timestamps fresh, exit 0, and the .jop emitted by the OLD linker. It cost two
# wrong conclusions during item 136, and was caught only because a result was
# impossible.
#
# ASSERTED WITHOUT RUNNING MAKE. The obvious check -- `make -pn jop | grep
# tools-fresh` -- reads the real rule database, but `-pn` still executes
# sub-makes, so it recurses into java/tools, emits a 200-line dump and gives an
# ORDER-DEPENDENT answer: it reported PerfTest as failing on one run and passing
# on the next, with the edge present both times. A guard that is flaky is worse
# than none. This checks the three facts that produce the edge instead, which is
# deterministic and needs no build.
# ---------------------------------------------------------------------------
echo
printf '  %-30s ' "java/config.mk"
if grep -qE '^jop: *tools-fresh' java/config.mk && grep -qE '^tools-fresh:' java/config.mk; then
  echo "declares jop: tools-fresh"
else
  echo "FAIL — java/config.mk no longer declares 'jop: tools-fresh'"
  echo "       every app links with a jar nothing rebuilds"
  fail=1
fi

for mk in java/apps/*/Makefile; do
  app=$(basename "$(dirname "$mk")")
  printf '  %-30s ' "$app"
  # One that is another app's Makefile with a different package: that one is checked.
  via=$(sed -n 's|^include \(\.\./[A-Za-z0-9]*/Makefile\)$|\1|p' "$mk")
  [ -z "$via" ] || mk=$(dirname "$mk")/$via
  if ! grep -qE '^include .*config\.mk' "$mk"; then
    echo "FAIL — does not include config.mk, so gets no tools dependency"; fail=1; continue
  fi
  if ! grep -qE '^jop:' "$mk"; then
    echo "FAIL — no 'jop' target for config.mk's prerequisite to attach to"; fail=1; continue
  fi
  echo "ok"
done

if [ "$fail" -ne 0 ]; then
  cat <<'EOF'

An app links with a jar nothing rebuilt. A change to JOPizer or PreLinker will
compile into nothing, the build will exit 0, and the .jop will be produced by
the previous linker.

java/config.mk declares `jop: tools-fresh` for every app that includes it.
EOF
  exit 1
fi

# ---------------------------------------------------------------------------
# 3. ELABORATION DEPENDS ON EVERY SCALA SOURCE THE BUILD COMPILES -- status
#    item 173: the hardware layer is an sbt project of its own since
#    2026-11-03.
#
# A flow re-elaborates when a Scala source is newer than its stamp, and every
# flow found its sources by searching spinalhdl/src/main/scala. The boards,
# parts and PLL builders moved to hardware/src/main/scala, which that search
# does not reach: a changed pin, clock or PLL builder would have rebuilt the
# previous run's RTL and constraints, and succeeded -- the .sdc defect above,
# for a different input. The unit descriptor (fpga/unit.mk) reads the
# assemblies, which are hardware-layer data too.
#
# The expected set comes from the tree, not from a list here: every main
# source of every sbt project (*/src/main/scala/), tracked or not, so a third
# project cannot be missed the same way. A rule with any Scala source among
# its prerequisites must have all of them -- except the unit descriptor's,
# which by design takes only the config, setup and hardware sources, and must
# have all of the hardware layer's.
#
# AND it must depend on the three microcode tables sbt compiles as sources
# (build.sbt's build/microcode/* roots), with a rule in the database that makes
# them. Without that the flow builds only where an earlier build left them: a
# cold clone stops at "object JumpTableData is not a member of package jop".
# fpga/vivado.mk fixed that for three boards on 2026-08-29; the cluster
# carrier's flow, written outside vivado.mk, had it again until 2026-11-08,
# found by a cold clone. PROVED RED 2026-11-08 on that flow.
#
# Each board's OWN rule database, read with a goal that builds nothing: a plain
# `make -p -n` builds the default goal, and the sub-makes it runs add their
# databases to the dump. A board whose Makefile make cannot read fails, and
# one on a shared flow (quartus.mk, vivado.mk) or with a SCALA_SRC of its own
# must show at least one such rule, so no board passes unread.
# ---------------------------------------------------------------------------
echo
src_out=$(python3 - <<'PY'
import os, re, subprocess
root = os.getcwd()
expected = set(subprocess.run(
    ['git', 'ls-files', '--cached', '--others', '--exclude-standard', '--',
     '*/src/main/scala/*.scala', ':!examples/*'], capture_output=True, text=True, check=True).stdout.split())
hw = {p for p in expected if p.startswith('hardware/src/main/scala/')}
# PRESETS AS DATA (status item 220, step 3.2.3): presets/<assembly>/<name>.toml is a
# preset as the resolver reads it, so every rule that elaborates from Scala --
# the unit descriptor's too, which resolves the preset -- depends on each. So
# are the boards and assemblies (step 3.7).
data = set(subprocess.run(
    ['git', 'ls-files', '--cached', '--others', '--exclude-standard', '--',
     'presets/*.toml', 'boards/*.toml'], capture_output=True, text=True, check=True).stdout.split())
if not any(f.startswith('boards/') for f in data):
    print('FAIL no board files under boards/: this check asserts nothing about them')
if not hw:
    print('FAIL no hardware-layer sources under hardware/src/main/scala: this check asserts nothing')
rule = re.compile(r'^([^\s#][^:=]*?):(?:\s|$)(.*)$')
ucode = {'build/microcode/simulation/JumpTableData.scala',
         'build/microcode/serial/SerialJumpTableData.scala',
         'build/microcode/flash/FlashJumpTableData.scala'}
flow = re.compile(r'^(include \.\./(quartus|vivado)\.mk|SCALA_SRC\s*:?=)', re.M)
rules = 0
for b in sorted(os.listdir('fpga')):
    mk = os.path.join('fpga', b, 'Makefile')
    # fpga/design is no board, and has its own check above.
    if b == 'design' or not os.path.isfile(mk):
        continue
    bdir = os.path.join(root, 'fpga', b)
    run = subprocess.run(['make', '-C', bdir, '-p', '-n', '--eval', '.jop-no-goal: ;', '.jop-no-goal'],
                         capture_output=True, text=True)
    # make prints the database even when it stops on an error, holding what it
    # read up to there -- so a board that fails to parse must fail here, not
    # pass on half its rules.
    if run.returncode != 0:
        err = (run.stderr.strip().splitlines() or ['no message'])[-1]
        print(f'FAIL fpga/{b}: make could not read its rules ({err})')
    db = run.stdout
    deps, gens, tomls, targets = {}, {}, {}, set()
    for line in db.splitlines():
        m = rule.match(line)
        if not m:
            continue
        rel = lambda t: os.path.relpath(os.path.normpath(os.path.join(bdir, t)), root)
        targets.update(rel(t) for t in m.group(1).split())
        scala = {rel(t) for t in m.group(2).split() if t.endswith('.scala')}
        # Sources only: the generated microcode tables are .scala too, and a
        # phony target that depends on them alone runs every time anyway.
        srcs = {p for p in scala if re.search(r'(^|/)src/main/scala/', p)}
        if srcs:
            deps.setdefault(m.group(1).strip(), set()).update(srcs)
            gens.setdefault(m.group(1).strip(), set()).update(scala & ucode)
            tomls.setdefault(m.group(1).strip(), set()).update(
                rel(t) for t in m.group(2).split() if t.endswith('.toml'))
    if not deps and flow.search(open(mk).read()):
        print(f'FAIL fpga/{b}: no rule depends on a Scala source -- its rules could not be read')
    for tgt, srcs in sorted(deps.items()):
        rules += 1
        want = hw if tgt.endswith('desc') else expected
        miss = sorted(want - srcs)
        if miss:
            print(f'FAIL fpga/{b}: {tgt} misses {len(miss)} of {len(want)} Scala sources, e.g. {miss[0]}')
        dmiss = sorted(data - tomls[tgt])
        if dmiss:
            print(f'FAIL fpga/{b}: {tgt} misses {len(dmiss)} of {len(data)} preset and board files, e.g. {dmiss[0]}')
        if not tgt.endswith('desc'):  # the hardware layer compiles without microcode
            if ucode - gens[tgt]:
                print(f'FAIL fpga/{b}: {tgt} does not depend on the microcode tables sbt compiles, '
                      f'e.g. {sorted(ucode - gens[tgt])[0]}: it cannot build from a cold clone')
            elif ucode - targets:
                print(f'FAIL fpga/{b}: no rule makes {sorted(ucode - targets)[0]}')
print(f'RULES {rules}')
PY
)
src_rules=$(sed -n 's/^RULES //p' <<<"$src_out")
if command grep -q '^FAIL' <<<"$src_out" || [ "${src_rules:-0}" -lt 10 ]; then
  command grep '^FAIL' <<<"$src_out" | sed 's/^/  /'
  [ "${src_rules:-0}" -lt 10 ] && echo "  FAIL only ${src_rules:-0} rules depend on Scala sources; the board databases were not read"
  cat <<'EOF'

A rule that elaborates from Scala does not depend on every source sbt
compiles, so a change there will not rebuild its RTL and constraints: the
flow will succeed on the previous run's output. Find the sources with
fpga/scala.mk's SCALA_SRC, which searches every sbt project; the unit
descriptor's search is fpga/unit.mk's UNIT_DESC_SRC.

Or it does not depend on the microcode tables, so it builds only after
something else has run asm: give it fpga/vivado.mk's UCODE_SCALA and the
grouped rule that makes them.
EOF
  exit 1
fi
echo "  $src_rules rules elaborate from Scala, each from every source sbt compiles, the microcode tables included"

# A COMPONENT PLUGGED INTO components/ (status item 220, step 3.8) is an input
# like the rest: its Scala and presets of whatever elaborates, its simulator model
# of jopsim.jar. Read with JOP_COMPONENTS at examples/, whose `component` is one,
# so this touches nothing.
# PROVED RED 2026-12-26 with each make file's lines taken out, one file at a time:
# fpga/scala.mk (the RTL), fpga/unit.mk (the descriptor), java/Makefile
# (Const.java) and java/tools/Makefile (jopsim.jar), each naming the files missed.
comp="$PWD/examples"
comp_scala=examples/component/src/main/scala/example/Popcount.scala
comp_preset=examples/component/presets/qmtech-ep4cgx150-db-v4/examplePopcount.toml
comp_sim=examples/component/java/sim/example/PopcountSim.java
for f in "$comp_scala" "$comp_preset" "$comp_sim"; do
  [ -f "$f" ] || { echo "  FAIL the example component has no $f: this check asserts nothing"; exit 1; }
done
comp_fail=0
comp_needs() {   # what, the database, a target's pattern, then the files it must list
  local what=$1 db=$2 target=$3 rule f; shift 3
  rule=$(command grep -E "^[^#[:space:]][^:=]*$target[^:=]*:( |\$)" <<<"$db")
  for f in "$@"; do
    command grep -qF "$f" <<<"$rule" || { echo "  FAIL $what does not depend on a component's $f"; comp_fail=1; }
  done
}
java_db=$(make -C java -p -n JOP_COMPONENTS="$comp" JOP_PRESET=ep4cgx150Serial \
               JOP_CFG_DIR=build/ep4cgx150Serial 2>/dev/null)
comp_needs "Const.java" "$java_db" 'Const\.java' "$comp_scala" "$comp_preset"
tools_db=$(make -C java/tools -p -n TOOLS_OUT=/nowhere COMPONENT_SIM="$comp/component/java/sim" COMPONENT_JAVA= jopizer 2>/dev/null)
comp_needs "jopsim.jar" "$tools_db" 'jopsim\.jar' "$comp_sim"
for b in qmtech-ep4cgx150-sdram qmtech-xc7a100t-wukong; do
  board_db=$(make -C "fpga/$b" -p -n JOP_COMPONENTS="$comp" --eval '.jop-no-goal: ;' .jop-no-goal 2>/dev/null)
  comp_needs "fpga/$b's RTL" "$board_db" '\.generated' "$comp_scala" "$comp_preset"
  comp_needs "fpga/$b's unit descriptor" "$board_db" 'unit[^ ]*desc' "$comp_scala" "$comp_preset"
done
[ "$comp_fail" -eq 0 ] || { echo "  a changed component would leave the last build's output in place"; exit 1; }
echo "  a component plugged in is an input of Const.java, jopsim.jar, the RTL and the unit descriptor"

# --- a preset with switches reaches the Wukong's flows ---------------------
# `make ddr3-build DDR3_CFG="wukongDdr3 xadc"` spelled its directory out as
# build/$(DDR3_CFG), space and all, and stopped at once (2026-12-30); the SDRAM
# flow beside it had asked BuildLayoutMain since long before. Both must name
# the one directory the generator writes.
# PROVED RED 2026-12-30 on the DDR3 flow as it was, and with its app's preset
# left unquoted.
# The job that runs this on GitHub has no sbt (it failed there the day it was
# written), and the question here is make's: so BuildLayoutMain is stood in for,
# by its rule for one switch without a value.
stub=$(mktemp -d); trap 'rm -rf "$stub"' EXIT
cat > "$stub/sbt" <<'EOF'
#!/usr/bin/env bash
read -r _ main preset switch _ out <<<"$1"
[ "$main" = jop.generate.BuildLayoutMain ] && [ -n "$out" ] || { echo "stub sbt: $*" >&2; exit 1; }
echo "build/$preset-$switch" > "$out"
EOF
chmod +x "$stub/sbt"
for f in "ddr3-generate DDR3_CFG wukongDdr3" "jop-sdram-generate SDRAM_CFG wukongSdram"; do
  read -r target var preset <<<"$f"
  steps=$(PATH="$stub:$PATH" make -n -C fpga/qmtech-xc7a100t-wukong "$target" "$var=$preset xadc" 2>&1)
  if ! command grep -qF "XdcGeneratorMain $preset xadc --write build/$preset-xadc/" <<<"$steps" ||
     ! command grep -qF "JOP_PRESET=\"$preset xadc\"" <<<"$steps"; then
    echo "  FAIL make $target $var=\"$preset xadc\" does not build in build/$preset-xadc:"
    tail -2 <<<"$steps" | cut -c1-200 | sed 's/^/    /'
    exit 1
  fi
done
echo "  the Wukong's DDR3 and SDRAM flows take a preset with switches"
