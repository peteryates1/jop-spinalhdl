#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert the invariant, not the tally".
# PROVED RED 2026-12-08 on the unfixed tree (status items 102 and 107), 27
# failures: on all 11 boards on quartus.mk/vivado.mk, the serial-boot stamp
# depended on Smallest/HelloWorld.jop and the ep4cgx150BramGc stamp did not
# depend on the Small image it embeds; `all` unordered under -j on
# alchitry-au and alchitry-au-ddr3-test (generate, ips, project before
# bitstream) and a-e115fb-ddr2 (ip before build). Also red, each alone, on:
# an order-only edge for every design (the item's "wrong fix"); a record
# ignored; no rule building the embedded image; the RTL dated by the image's
# timestamp instead of the content copy; alchitry-au's `bitstream:` and
# a-e115fb's `.sof` edge removed; a stale declared exception.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: a bitstream's prerequisites are what it is built from --
# no more (item 102) and no fewer (item 107).
#
# 1. THE RTL DEPENDS ON A PROGRAM IMAGE EXACTLY WHEN THE BITSTREAM CONTAINS ONE.
#
# fpga/quartus.mk and fpga/vivado.mk made every preset's generate stamp depend
# on build/<config>/java/apps/Smallest/HelloWorld.jop, through a FORCE rule.
# A serial-boot design contains no program -- it arrives over the UART at
# download time -- yet rebuilding that app made its RTL out of date, and a
# 30-60 minute refit followed for a file the bitstream never held. Found
# rebuilding the SmpGcTest apps after an 8-core bitstream: `make smp-program`
# started a fresh Quartus fit. Worse than filed: `java all` relinks every app
# on every call, so the FORCE rule re-dated the .jop each time and EVERY
# build of EVERY preset regenerated its RTL (two plain re-runs of the
# ep4cgx150Serial stamp with HEAD's quartus.mk, 2026-12-08: both regenerated).
#
# The dependency is right for a design that PRELOADS main memory (BRAM, not
# serial boot): there the .jop is baked in. And there the stamp named the
# wrong file for ep4cgx150BramGc, which embeds apps/Small/HelloWorld.jop: a
# change to that app left Smallest untouched and the bitstream stale.
#
# Which designs embed what is the GENERATOR's knowledge, so it says: beside
# the RTL it writes rtl/embedded-image.mk naming the image it read, or none
# (fpga/app.mk reads it). The fixtures are what it writes for ep4cgx150Serial
# (none) and ep4cgx150BramGc (Small) -- byte-identical to a real generation,
# and EmbeddedImageTest holds the generator to them. Each board's real rule
# database is read with CFG_DIR at a fixture, so this asserts the EDGE, not an
# observed rebuild -- and a third CFG_DIR with no record (a tree generated
# before it existed) must keep the conservative edge rather than drop it. An
# embedded image must reach the RTL through a copy compared by content (`cmp
# -s`), since its timestamp moves on every relink.
#
# 2. `make -j all` BUILDS WHAT `make all` BUILDS.
#
# fpga/alchitry-au had `all: microcode generate ips project bitstream`, and
# `bitstream:` and `ips:` had no prerequisites at all: right when make ran them
# left to right, racy under -j, where Vivado could open a project another job
# was still creating. A list in `all` is not an order. So the last target of
# every board's `all` must reach every earlier one through prerequisites --
# by name, or, for a phony step that only echoes, through what it depends on.
# Every board is read, not the three the item named: the A-E115FB's `ip` was
# the same shape and was found this way. cyc5000-sdram and max1000, named in
# the item, were not: their `generate` and `build` meet at the RTL stamp.
#
# Usage: .github/scripts/check-bitstream-prereqs.sh
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
FIX=$PWD/.github/scripts/fixtures/embedded-image
T=$(mktemp -d "${TMPDIR:-/tmp}/bitstream-prereqs.XXXXXX")
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/no-fragment/rtl"

FIX="$FIX" NOFRAG="$T/no-fragment" python3 - <<'PY'
import os, re, subprocess, sys

root = os.getcwd()
fix, nofrag = os.environ['FIX'], os.environ['NOFRAG']
fails = []

def database(board, *extra):
    """The board's own rule database, read with a goal that builds nothing (a
    plain `make -p -n` builds the default goal, and the sub-makes it runs add
    their databases to the dump)."""
    run = subprocess.run(['make', '-C', os.path.join(root, 'fpga', board), '-p', '-n',
                          '--eval', '.jop-no-goal: ;', '.jop-no-goal', *extra],
                         capture_output=True, text=True)
    if run.returncode != 0:
        err = (run.stderr.strip().splitlines() or ['no message'])[-1]
        fails.append(f'fpga/{board}: make could not read its rules ({err})')
        return None
    return run.stdout

rule = re.compile(r'^([^\s#][^:=]*?)(::?)(?:\s|$)(.*)$')

def parse(db):
    """target -> (normal prerequisites, order-only prerequisites, recipe lines),
    from the first database make prints, plus the phony set."""
    rules, phony, cur = {}, set(), None
    for line in db.splitlines():
        if line.startswith('\t'):
            if cur is not None:
                rules[cur][2].append(line[1:])
            continue
        if not line.strip():
            cur = None
            continue
        if line.startswith('#'):
            continue
        m = rule.match(line)
        cur = None
        if not m:
            continue
        targets, rhs = m.group(1).split(), m.group(3)
        normal, _, order = rhs.partition('|')
        if targets == ['.PHONY']:
            phony.update(normal.split())
            continue
        t = targets[0]
        if len(targets) != 1 or t in rules:   # the first record of a target
            continue
        rules[t] = (normal.split(), order.split(), [])
        cur = t
    return rules, phony

def norm(board, p):
    return os.path.normpath(os.path.join(root, 'fpga', board, p))

# ---------------------------------------------------------------------------
# 1. The program image.
# ---------------------------------------------------------------------------
boards = sorted(b for b in os.listdir('fpga')
                if os.path.isfile(f'fpga/{b}/Makefile')
                and re.search(r'^include \.\./(quartus|vivado)\.mk', open(f'fpga/{b}/Makefile').read(), re.M))
if len(boards) < 8:
    fails.append(f'only {len(boards)} boards on quartus.mk/vivado.mk: this check reached too few to mean anything')

small = os.path.join(root, 'build/ep4cgx150BramGc/java/apps/Small/HelloWorld.jop')
checked = 0
for b in boards:
    for state, cfg_dir in (('serial', f'{fix}/ep4cgx150Serial'),
                           ('embedded', f'{fix}/ep4cgx150BramGc'),
                           ('no fragment', nofrag)):
        db = database(b, f'CFG_DIR={cfg_dir}')
        if db is None:
            break
        rules, phony = parse(db)
        stamp = [t for t in rules if norm(b, t) == os.path.join(cfg_dir, 'rtl/.generated')]
        if not stamp:
            fails.append(f'fpga/{b}: no rule makes {cfg_dir}/rtl/.generated -- the check is blind here')
            break
        normal, order, _ = rules[stamp[0]]
        # Every .jop the stamp is OUT OF DATE against: reached through normal
        # prerequisites, the copy fpga/app.mk keys on the image's content
        # included. Order-only edges build a file first without dating the RTL.
        reach, todo = set(), list(normal)
        while todo:
            p = todo.pop()
            if p in reach:
                continue
            reach.add(p)
            if p in rules and p != 'FORCE':
                todo.extend(rules[p][0])
        jops = sorted(norm(b, p) for p in reach if p.endswith('.jop')
                      and not norm(b, p).endswith('/rtl/embedded-image.jop'))
        ojops = [norm(b, p) for p in order if p.endswith('.jop')]
        gen = re.search(r'^GEN_MAIN :?= *(\S*)', db, re.M)
        preset = gen is not None and gen.group(1) == 'jop.system.JopTopVerilog'
        download = os.path.join(cfg_dir, 'java/apps/Smallest/HelloWorld.jop')
        checked += 1
        if not preset:
            if jops or ojops:
                fails.append(f'fpga/{b} [{state}]: a standalone top\'s RTL depends on a .jop: {jops + ojops}')
            continue
        if state == 'serial':
            if jops:
                fails.append(f'fpga/{b} [serial boot]: the RTL depends on {os.path.relpath(jops[0], root)}, '
                             f'which the bitstream does not contain -- rebuilding the app refits it')
            elif download not in ojops:
                fails.append(f'fpga/{b} [serial boot]: the download image is not built before the RTL '
                             f'(want it order-only on the stamp, so `make all && make download` works cold)')
        elif state == 'embedded':
            if small not in jops:
                fails.append(f'fpga/{b} [embedded]: the RTL does not depend on the image it contains, '
                             f'build/ep4cgx150BramGc/java/apps/Small/HelloWorld.jop '
                             f'(it depends on {[os.path.relpath(j, root) for j in jops] or "no .jop"})')
            elif not any(norm(b, t) == small and 'FORCE' in rules[t][0] for t in rules):
                fails.append(f'fpga/{b} [embedded]: nothing builds the image the RTL depends on')
            # `java all` relinks every app on every call, so the image's
            # TIMESTAMP moves each build: the RTL must reach it only through a
            # copy replaced when the bytes differ, or every build refits.
            elif not all(any('cmp -s' in r for r in rules[t][2])
                         for t in [stamp[0], *reach]
                         if t in rules and small in (norm(b, p) for p in rules[t][0])):
                fails.append(f'fpga/{b} [embedded]: the RTL is dated by the image\'s timestamp, which every '
                             f'relink moves -- every build would refit; depend on a copy keyed on its content')
        else:
            if download not in jops:
                fails.append(f'fpga/{b} [no fragment]: with no record of what the design contains, the RTL '
                             f'must keep depending on the app (it depends on {jops or "no .jop"})')

print(f'  {len(boards)} boards on quartus.mk/vivado.mk, {checked} stamp rules read '
      f'(serial boot, embedded, no record)')

# ---------------------------------------------------------------------------
# 2. `all` is an order only if its last step depends on the others.
# ---------------------------------------------------------------------------
# DECLARED, not silent. `microcode` runs asm, whose targets are phony and
# rewrite the microcode on every call, and the tables' rule ($(UCODE_SCALA) in
# fpga/scala.mk) has no prerequisites, so no edge can order `microcode` before
# generation without dating the RTL on every build -- which `make all` already
# does through it, serially. Under -j a cold build runs asm twice at once.
# Open (reported with items 102/107); remove this entry when the microcode has
# real prerequisites.
declared = {'microcode'}
used = set()
nall = 0
for b in sorted(os.listdir('fpga')):
    if not os.path.isfile(f'fpga/{b}/Makefile'):
        continue
    db = database(b)
    if db is None:
        continue
    rules, phony = parse(db)
    if 'all' not in rules:
        continue
    steps = rules['all'][0]
    if len(steps) < 2:
        continue
    nall += 1
    last, earlier = steps[-1], steps[:-1]
    closure, todo = set(), [last]
    while todo:
        t = todo.pop()
        if t in closure:
            continue
        closure.add(t)
        if t in rules:
            todo.extend(rules[t][0] + rules[t][1])
    def covered(x, seen=()):
        if x in closure:
            return True
        if x not in phony or x not in rules or x in seen:
            return False
        normal, order, recipe = rules[x]
        prereqs = normal + order
        echo_only = all(re.match(r'^\s*@?echo\b', r) or not r.strip() for r in recipe)
        return bool(prereqs) and echo_only and all(covered(p, seen + (x,)) for p in prereqs)
    for x in earlier:
        if covered(x):
            continue
        if x in declared:
            used.add(x)
            continue
        fails.append(f'fpga/{b}: `all` lists {x} before {last}, but {last} does not depend on it -- '
                     f'under make -j they run at once')
stale = declared - used
if stale:
    fails.append(f'declared exception(s) no board needs any more: {sorted(stale)} -- remove the declaration')
if nall < 5:
    fails.append(f'only {nall} boards have a multi-step `all`: the board databases were not read')
print(f'  {nall} boards with a multi-step `all`; declared: {sorted(declared)}')

for f in fails:
    print('FAIL ' + f)
sys.exit(1 if fails else 0)
PY
rc=$?

if [ "$rc" -ne 0 ]; then
  cat <<'EOF'

A bitstream's prerequisites are not what it is built from.

  - An RTL stamp that depends on a .jop the design does not contain refits
    the bitstream whenever that app is rebuilt; one that misses the image it
    does contain ships a stale program. The generator records which
    (rtl/embedded-image.mk); fpga/app.mk turns that into the edge.
  - A step listed in `all` that the last step does not depend on runs
    alongside it under make -j. Give the later step the earlier one's product
    as a prerequisite.
EOF
  exit 1
fi
echo "  every RTL stamp depends on the program image its bitstream contains, and on no other"
echo "  every board's \`all\` builds in dependency order, not list order"
