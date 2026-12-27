#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
#
# What JOP's class library has less than Java 8's, and what more (status item 224): its
# public and protected members against the JDK's own record of Java 8, lib/ct.sym, which
# is what `javac --release 8` compiles with. The difference must be the one written down in
# java/runtime/java8-gaps.txt, so that no method goes missing unnoticed, and so that a
# programmer can look up what is not there. `--write` writes that file anew.
#
# PROVED RED 2026-12-27 with a method of String made less than public, one that Java does
# not have added to it, and java.util.EventObject taken away.
#
# Usage: check-java-api.sh [--write]
#   JOP_PRESET  whose build of the runtime (default ep4cgx150Serial)
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
preset=${JOP_PRESET:-ep4cgx150Serial}
gaps=java/runtime/java8-gaps.txt
work=build/java-api; mkdir -p "$work"
ct=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")/lib/ct.sym
[ -s "$ct" ] || { echo "FAIL: this JDK has no lib/ct.sym"; exit 1; }
make -C java JOP_PRESET="$preset" tools runtime > "$work/make.log" 2>&1 ||
  { tail -20 "$work/make.log"; echo "FAIL: the runtime does not build"; exit 1; }
# Every class of it, where `make runtime` compiles only what Startup leads to.
classes=$(mktemp -d "$work/classes.XXXXXX")
find java/runtime/src/jop java/runtime/src/jvm java/runtime/src/jdk "build/$preset/java/gen" -name '*.java' \
  ! -path '*/src/jop/com/jopdesign/sys/Const.java' > "$work/sources.txt"
javac -source 8 -target 8 -bootclasspath '' -encoding UTF-8 -Xlint:-options -nowarn -d "$classes" "@$work/sources.txt" \
  > "$work/javac.log" 2>&1 || { grep -A3 "error" "$work/javac.log" | head -20; echo "FAIL: the library does not compile"; exit 1; }
python3 -I - "$ct" "$classes" > "$work/gaps.txt" <<'PY' || { echo "FAIL: cannot compare"; exit 1; }
import collections, os, re, struct, sys, zipfile

def parse(b):
    """name, superclass, interfaces, flags, and the public and protected members of a class file"""
    p = 8; n = struct.unpack_from('>H', b, p)[0]; p += 2; cp = [None] * n; i = 1
    while i < n:
        t = b[p]
        if t == 1:
            l = struct.unpack_from('>H', b, p + 1)[0]; cp[i] = b[p + 3:p + 3 + l].decode('utf-8', 'replace'); p += 3 + l
        elif t in (3, 4, 9, 10, 11, 12, 17, 18): p += 5
        elif t in (5, 6): p += 9; i += 1
        elif t in (7, 8, 16, 19, 20): cp[i] = struct.unpack_from('>H', b, p + 1)[0]; p += 3
        elif t == 15: p += 4
        else: raise Exception('constant %d' % t)
        i += 1
    flags, me, sup, count = struct.unpack_from('>HHHH', b, p); p += 8
    up = [cp[cp[x]] for x in struct.unpack_from('>%dH' % count, b, p)]; p += 2 * count
    if sup: up.append(cp[cp[sup]])
    members = {}
    for method in (False, True):
        k = struct.unpack_from('>H', b, p)[0]; p += 2
        for _ in range(k):
            f, a, d, attributes = struct.unpack_from('>HHHH', b, p); p += 8
            for _ in range(attributes): p += 6 + struct.unpack_from('>I', b, p + 2)[0]
            if f & 5 and not f & 0x1000: members[cp[a], cp[d]] = method
    return cp[cp[me]], up, flags, members

def shown(name, d, of):
    types = {'V': 'void', 'Z': 'boolean', 'B': 'byte', 'C': 'char', 'S': 'short', 'I': 'int', 'J': 'long', 'F': 'float', 'D': 'double'}
    if not d.startswith('('): return name
    args = []
    for dims, l, prim in re.findall(r'(\[*)(?:L([^;]*);|([A-Z]))', d[1:d.index(')')]):
        args.append((types[prim] if prim else re.split(r'[/$]', l)[-1]) + '[]' * len(dims))
    return (re.split(r'[/$]', of)[-1] if name == '<init>' else name) + '(' + ', '.join(args) + ')'

def has(all, cls, member):
    todo, seen = [cls], set()
    while todo:
        c = todo.pop()
        if c in seen or c not in all: continue
        seen.add(c)
        if member in all[c][3]: return True
        if member[0] != '<init>': todo += all[c][1]
    return False

java, jop = {}, {}
z = zipfile.ZipFile(sys.argv[1])
for x in z.namelist():
    q = x.split('/')
    if x.endswith('.sig') and q[0].startswith('8') and q[1] == 'java.base' and q[2] == 'java' and q[3] != 'awt':
        c = parse(z.read(x)); java[c[0]] = c
for where, _, files in os.walk(sys.argv[2]):
    for f in files:
        if f.endswith('.class'):
            c = parse(open(os.path.join(where, f), 'rb').read()); jop[c[0]] = c
if len(java) < 500 or len(jop) < 200: sys.exit('too few classes: %d and %d' % (len(java), len(jop)))
packages = collections.defaultdict(list)
for n in java:
    if java[n][2] & 1: packages[n.rsplit('/', 1)[0]].append(n)
for p in sorted(packages):
    have = [n for n in packages[p] if n in jop]
    if not have:
        print('- %s: none of its %d classes' % (p.replace('/', '.'), len(packages[p]))); continue
    print('\n%s' % p.replace('/', '.'))
    missing = sorted(re.sub('.*/', '', n).replace('$', '.') for n in packages[p] if n not in jop)
    if missing: print('- classes: ' + ', '.join(missing))
    for n in sorted(have):
        name = re.sub('.*/', '', n).replace('$', '.')
        for all, other, sign in ((java, jop, '-'), (jop, java, '+')):
            m = sorted({shown(a, d, n) for a, d in all[n][3] if not has(other, n, (a, d))})
            if m: print('%s %s: %s' % (sign, name, ', '.join(m)))
PY
if [ "${1:-}" = --write ]; then
  { sed -n '/^#/p' "$gaps" 2>/dev/null; cat "$work/gaps.txt"; } > "$work/new.txt" && cp "$work/new.txt" "$gaps"
  echo "wrote $gaps: $(wc -l < "$gaps") lines"; exit 0
fi
if d=$(diff <(sed '/^#/d' "$gaps") "$work/gaps.txt"); then
  echo "PASS: the library differs from Java 8's as $gaps says"
else
  echo "$d" | head -20
  echo "FAIL: the library differs from Java 8's in another way: < is what $gaps says, > what is so."
  echo "      If that is meant, .github/scripts/check-java-api.sh --write records it."; exit 1
fi
