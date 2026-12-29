#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert the invariant, not the tally".
# PROVED RED 2026-12-09 on ce37f84b (item 203): it named alchitry-au:bitstream,
# which passed none of the closure directives. Red again with the Au recipe
# passing them and fpga/scripts/vivado_build_project.tcl unchanged: it named
# all six variables as passed to a script that never reads them -- the build
# would have run Vivado's defaults while its Makefile said otherwise. Also
# red on a closure flow passing a directive set that differs from
# CLOSURE_DIRECTIVES (one value edited in a recipe).
# PROVED RED 2026-12-10 (items 8, 168), the XC7A100T + DB_FPGA V5's ddr3-build
# declared: named as "does not pass" all six when its recipe passed no
# directives, and as "passes a different JOP_PLACE_DIRECTIVE" with
# `$(CLOSURE_DIRECTIVES) JOP_PLACE_DIRECTIVE=Explore`. Before the declaration
# the no-directive recipe passed green -- the flow was outside the guard.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: every JOP Vivado flow that must close at its preset's clock
# runs the closure directives, and every directive a flow passes reaches Vivado.
#
# Item 203: the Alchitry Au (auSerial) missed setup inside the core, -0.145 ns
# over 16 endpoints, and its flow ran project mode on Vivado's defaults while
# the Wukong's flows -- the same core, the same part family -- passed
# TIMING_DIRECTIVES. Two facts had to hold for the Au to get them, and either
# could fail silently:
#
#  1. the recipe passes them, and
#  2. the script it runs READS them. The shared scripts take their inputs from
#     the environment (jop_env), so a variable a script does not read is simply
#     ignored: vivado_build_project.tcl read none of the directives until
#     item 203, and passing them to it would have built on the defaults with
#     the Makefile saying otherwise.
#
# Both are taken from the boards' own rule databases (`make -p`), with each
# recipe expanded through the database's variables, so a directive passed
# through a variable is seen, and a flow is judged by what it will run, not
# by its text. The shared directive set is one definition, CLOSURE_DIRECTIVES
# in fpga/vivado.mk; every flow declared below must pass exactly that set.
#
# Usage: .github/scripts/check-vivado-directives.sh
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

out=$(python3 - <<'PY'
import os, re, subprocess

root = os.getcwd()

# The JOP flows that close only on the closure directives: board:target.
# A flow on the defaults has margin to spare (the stand-alone exercisers, the
# single-core SDR builds) or opts in (the i9+'s CLOSURE=1, its 50 MHz build
# needing none).
CLOSURE_FLOWS = """
alchitry-au:bitstream
qmtech-xc7a100t-dbfpga-v5:ddr3-build
qmtech-xc7a100t-wukong:ddr3-build
qmtech-xc7k325t:build
qmtech-xc7a100t-wukong:ddr3-smp-bitstream
qmtech-xc7a100t-wukong:dual-build
qmtech-xc7a100t-wukong:jop-sdram-build
qmtech-xc7a100t-wukong:jop-sdram-smp-bitstream
""".split()

# The shared scripts a recipe can run, and the variables each one reads.
SCRIPTS = ['vivado_create_project.tcl', 'vivado_build_project.tcl',
           'vivado_build_nonproject.tcl']
reads = {}
for s in SCRIPTS:
    names = set()
    for line in open(os.path.join(root, 'fpga', 'scripts', s)):
        if line.lstrip().startswith('#'):
            continue
        names.update(re.findall(r'\b(JOP_[A-Z0-9_]+)\b', line))
    reads[s] = names

var_re = re.compile(r'^([A-Za-z_][A-Za-z0-9_.-]*) (?::{1,3}=|\?=|=) ?(.*)$')
rule_re = re.compile(r'^([^\s#:][^:=]*?):(?:\s|$)')
ref_re = re.compile(r'\$[({]([A-Za-z0-9_]+)[)}]')
assign_re = re.compile(r'(?:^|[\s;&])(JOP_[A-Z0-9_]+)=("[^"]*"|\'[^\']*\'|\S*)')

def expand(s, vs, depth=0):
    if depth > 20:
        return s
    return ref_re.sub(lambda m: expand(vs[m.group(1)], vs, depth + 1) if m.group(1) in vs else m.group(0), s)

def database(bdir):
    return subprocess.run(['make', '-C', bdir, '-p', '-n', '--eval', '.jop-no-goal: ;', '.jop-no-goal'],
                          capture_output=True, text=True).stdout

def parse(db):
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
                recipes.setdefault(target, []).append(cmd)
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
    return vs, recipes

fails = []

# The one directive set, from fpga/vivado.mk's own database entry.
closure = None
directive_names = {'JOP_SYNTH_DIRECTIVE', 'JOP_SYNTH_RETIMING', 'JOP_OPT_DIRECTIVE',
                   'JOP_PLACE_DIRECTIVE', 'JOP_PHYS_OPT_DIRECTIVE', 'JOP_ROUTE_DIRECTIVE'}

flows_seen, runs, checks = set(), 0, []
for b in sorted(os.listdir('fpga')):
    bdir = os.path.join(root, 'fpga', b)
    if not os.path.isfile(os.path.join(bdir, 'Makefile')):
        continue
    vs, recipes = parse(database(bdir))
    if 'CLOSURE_DIRECTIVES' in vs and closure is None:
        closure = dict(assign_re.findall(' ' + expand(vs['CLOSURE_DIRECTIVES'], vs)))
    for target, cmds in sorted(recipes.items()):
        for raw in cmds:
            c = expand(raw, vs)
            ran = [s for s in SCRIPTS if s in c]
            if not ran:
                continue
            runs += 1
            passed = dict(assign_re.findall(' ' + c))
            for s in ran:
                for name in sorted(passed):
                    if name not in reads[s]:
                        fails.append(f'{b}:{target} passes {name} to {s}, which never reads it')
            if f'{b}:{target}' in CLOSURE_FLOWS:
                flows_seen.add(f'{b}:{target}')
                got = {k: v for k, v in passed.items() if k in directive_names}
                checks.append((f'{b}:{target}', ' '.join(ran), got))

# Judged after the scan: CLOSURE_DIRECTIVES is read from whichever board
# database defines it first, so every flow is compared with the same set.
for flow, ran, got in checks:
    missing = sorted(directive_names - set(got))
    differ = sorted(k for k in got if closure and k in closure and got[k] != closure[k])
    what = []
    if missing: what.append('does not pass ' + ' '.join(missing))
    if differ: what.append('passes a different ' + ' '.join(differ))
    if what:
        fails.append(f'{flow} runs {ran} but {"; ".join(what)} (CLOSURE_DIRECTIVES, fpga/vivado.mk)')

if closure is None:
    fails.append('no board database defines CLOSURE_DIRECTIVES (fpga/vivado.mk): the closure set has no single definition')
elif set(closure) != directive_names:
    fails.append(f'CLOSURE_DIRECTIVES sets {sorted(closure)}, expected {sorted(directive_names)}')
for f in sorted(set(CLOSURE_FLOWS) - flows_seen):
    fails.append(f'{f} is declared a closure flow, but no recipe of that target runs a shared Vivado build script')

for f in fails:
    print('FAIL ' + f)
print(f'COUNTS {runs} {len(flows_seen)}')
PY
)

if command grep -q '^FAIL' <<<"$out" || ! command grep -q '^COUNTS' <<<"$out"; then
  command grep '^FAIL' <<<"$out" | sed 's/^FAIL /  FAIL /'
  command grep -q '^COUNTS' <<<"$out" || echo "  FAIL the scan printed no counts: it did not run"
  cat <<'EOF'

A JOP Vivado flow that must close timing does not run the closure directives,
or a flow passes a variable that the script it runs never reads -- which Vivado
then never sees (item 203).

Pass $(CLOSURE_DIRECTIVES) (fpga/vivado.mk) in the recipe, and teach the
shared script to apply any variable it is given.
EOF
  exit 1
fi
read -r _ n_runs n_flows <<<"$(command grep '^COUNTS' <<<"$out")"
echo "  $n_runs Vivado script runs read every variable they are passed; $n_flows closure flows run CLOSURE_DIRECTIVES -- item 203"
