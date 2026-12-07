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
declared_unguarded="alchitry-au alchitry-au-ddr3-test cluster-carrier-mesh colorlight-db-i5 colorlight-db-i9plus colorlight-i5 qmtech-xc7a100t-dbfpga-v5 qmtech-xc7a100t-wukong"

all_boards=$(ls fpga/*/Makefile 2>/dev/null | sed 's|fpga/||;s|/Makefile||' | sort)
unguarded=$(comm -23 <(printf '%s\n' "$all_boards") <(printf '%s\n' "$boards" | sort))
undeclared=$(comm -23 <(printf '%s\n' "$unguarded") <(printf '%s\n' $declared_unguarded | sort))

if [ -n "$undeclared" ]; then
  echo "  FAIL board(s) outside the constraint check and not declared:"
  printf '%s\n' "$undeclared" | sed 's/^/        /'
  echo "       Either fold the board onto quartus.mk, or add it to"
  echo "       declared_unguarded here and record why in item 149."
  fail=1
else
  # TWO CATEGORIES, BOTH EXPLICIT. A file that is hand-written ON PURPOSE is not
  # a gap; a file that ought to be generated and is not, is. Item 57 closed
  # claiming "every board build now reads generated constraints" partly because
  # those two were never separated -- and this guard repeated the mistake one
  # level down: it matched only $(CONSTRAINTS)/ and $(XDC)/, so the three
  # $(SHARED_XDC)/ references to the deliberately hand-written set in
  # fpga/constraints/ were excluded BY A REGEX rather than by a decision.
  #
  # BY DESIGN: nothing in a JopConfig knows these facts.
  by_design="
sdram_sdr.xdc|SDR SDRAM interface timing, shared across boards
wukong_ddr3.xdc|timing exceptions, incl. set_clock_groups on e_rxc -- a clock the generated base file creates for a GMII design; reading it first gives 'No clocks matched'
flash.xdc|SPI configuration-flash properties, not pin assignment
uart_echo.xdc|stand-alone bring-up exerciser, not a JOP build
uart_loopback.xdc|stand-alone bring-up exerciser, not a JOP build
uart_txgen.xdc|stand-alone bring-up exerciser, not a JOP build
wukong_sdram.xdc|stand-alone bring-up exerciser (SdramExerciserWukongTop) -- j10_led debug bank and a clk_in port no JopTop has
wukong_sdr_cdc.xdc|asynchronous clock groups for the SDR core<->sys_clk crossings. Hand-written because no JopConfig knows which crossings carry a BufferCC, and because declaring them async MASKS any future crossing added without one -- scoping that decision to one flow is the point. Item 159 tracks generating it
"
  # GAP: should be generated. Each line is remaining work for item 149.
  gap="
wukong_dual.xdc|XdcGeneratorMain calls JopConfig.system, which requires a single-system config (JopConfig.scala:352). A dual-cluster preset needs the generator to iterate .systems and merge. Generator feature, no hardware risk to develop
alchitry_au_v2.xdc|tracked has NO create_clock at all while the generated file adds one on the top-level \`clk\` port (the clk_wiz IP constrains \`clk_in\`, its own boundary). Converting may therefore expose a pre-existing timing hole -- it needs a build and a timing check, not a swap. The 4 usb_rx/usb_tx lines in the tracked file are already dead: the RTL has zero such ports. Item 153
"

  declared="$by_design$gap"
  undeclared=""; seen=""; n_design=0; n_gap=0
  for b in $unguarded; do
    for f in $(sed -e 's:#.*::' "fpga/$b/Makefile" 2>/dev/null \
               | command grep -oE '\$\((CONSTRAINTS|XDC|SHARED_XDC)\)/[A-Za-z0-9_]+\.(xdc|lpf)' \
               | sed 's:.*/::'); do
      if command grep -q "^$f|" <<<"$by_design"; then n_design=$(( n_design + 1 ))
      elif command grep -q "^$f|" <<<"$gap"; then n_gap=$(( n_gap + 1 ))
      else undeclared="$undeclared        fpga/$b/Makefile -> $f"$'\n'; fi
      case " $seen " in *" $f "*) ;; *) seen="$seen $f" ;; esac
    done
  done

  if [ -n "$undeclared" ]; then
    echo "  FAIL tracked constraint file(s) read by a build and NOT declared:"
    printf '%s' "$undeclared"
    echo "       Generate it, or add it to by_design (with why it CANNOT be"
    echo "       generated) or to gap (with what blocks it). Item 149."
    fail=1
  fi

  stale=""
  while IFS='|' read -r f _; do
    [ -z "$f" ] && continue
    case " $seen " in *" $f "*) ;; *) stale="$stale $f" ;; esac
  done <<EOF
$declared
EOF
  if [ -n "$stale" ]; then
    echo "  FAIL declared constraint(s) no build reads any more:$stale"
    echo "       Converted? Delete the declaration, so the list stays the gap."
    fail=1
  fi

  echo "  constraint check reaches $(printf '%s\n' "$boards" | wc -l) of $(printf '%s\n' "$all_boards" | wc -l) boards; tracked constraints: $n_design by design, $n_gap gap -- item 149"

fi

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
     '*/src/main/scala/*.scala'], capture_output=True, text=True, check=True).stdout.split())
hw = {p for p in expected if p.startswith('hardware/src/main/scala/')}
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
    if not os.path.isfile(mk):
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
    deps, gens, targets = {}, {}, set()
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
    if not deps and flow.search(open(mk).read()):
        print(f'FAIL fpga/{b}: no rule depends on a Scala source -- its rules could not be read')
    for tgt, srcs in sorted(deps.items()):
        rules += 1
        want = hw if tgt.endswith('desc') else expected
        miss = sorted(want - srcs)
        if miss:
            print(f'FAIL fpga/{b}: {tgt} misses {len(miss)} of {len(want)} Scala sources, e.g. {miss[0]}')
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
