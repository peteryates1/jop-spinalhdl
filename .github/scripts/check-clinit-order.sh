#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-09 against HEAD 86463914 (status item 142): DoAll linked
#   under -XX:hashCode=2 and =3 each differed from the default link by 22
#   lines, all in the <clinit> table -- the same 18 classes in another order;
#   and the reverse tie-break link equalled the default, because HEAD's JOPizer
#   ignored the property (this guard's anti-vacuity check).
#   And against two scratch edits of the fixed OldClinitOrder: with the
#   superclass dependency removed, fx-rev put ClinitSub (#1) before ClinitBase
#   (#2); with the analysis emptied, seven of the eight DoAll edge checks and
#   the fixture failed -- Clinit2 before Clinit2_X only in the reverse image,
#   which is why that image exists.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: a linked image does not depend on hashing, and its <clinit>
# table runs every initialiser after the ones it depends on (status item 142).
#
# OldClinitOrder.findOrder() appended ready classes in the iteration order of
# a HashMap keyed by OldClassInfo, which hashes by IDENTITY. So the order was
# fixed for one JVM and one classpath, and moved when either did: a pure
# build-layout change (d31ee3b) rewrote every image's <clinit> table.
#
# THE CHECK, on an already-built DoAll (pp/classes and jopizer.jar):
#   1. DoAll linked with the JVM's default identity hash and with two other
#      hash modes (-XX:hashCode=2, every identity hash 1; =3, a counter) is
#      byte-identical. These change exactly what a classpath change changed.
#   2. With JOPizer's reverse tie-break (-Djop.clinit.tiebreak=reverse) the
#      image DIFFERS -- otherwise check 3 tests the tie-break, not the
#      dependency analysis -- and is itself reproducible.
#   3. In both images, the dependencies DoAll's sources state (below) hold.
#      The name order alone satisfies the Clinit2 ones by accident (Clinit2 <
#      Clinit2_X), so only the reverse image proves the analysis found them.
#   4. A superclass's <clinit> runs before its subclass's even when the
#      subclass's never names it (JLS 12.4.2): fixtures/clinit-order, built
#      through java/apps/Small and linked under both tie-breaks.
#
# Needs the DoAll build first:
#   make -C java JOP_PRESET=ep4cgx150Serial tools runtime
#   make -C java/apps/JvmTests APP_NAME=DoAll JOP_PRESET=ep4cgx150Serial
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2

PRESET=${PRESET:-ep4cgx150Serial}
OUT=build/$PRESET/java
PP=$OUT/apps/JvmTests/pp/classes
JAR=build/java/tools/jopizer.jar
PROPS=$OUT/gen/jop-linker.properties
# The linker's jars, as java/lib/jars.mk lists them (status item 213).
LIBS=$(make -s --no-print-directory -C java/tools \
       --eval 'linker-libs: ; @echo $(abspath $(subst :, ,$(LIB_CP)))' linker-libs | tr ' ' ':')

[ -n "$LIBS" ] || { echo "check-clinit-order: cannot read the linker's jars from java/tools/Makefile"; exit 2; }
for f in "$PP/jvm/DoAll.class" "$JAR" "$PROPS"; do
  [ -e "$f" ] || { echo "check-clinit-order: $f is missing -- build DoAll for $PRESET first"; exit 2; }
done

scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
fail=0
bad() { echo "  FAIL $*"; fail=1; }

link() {  # link <out.jop> [jvm options...] -- DoAll, or $MAIN from $PPDIR if set
  local o=$1; shift
  java "$@" -Dmgci=false -Djop.linker.config="$PWD/$PROPS" -classpath "$JAR:$LIBS" \
    com.jopdesign.build.JOPizer -cp "${PPDIR:-$PP}" -o "$o" "${MAIN:-jvm.DoAll}" >"$o.log" 2>&1 ||
    { tail -n 20 "$o.log"; echo "check-clinit-order: JOPizer failed for $o"; exit 1; }
}
before() {  # before <image> <A> <B>: A's <clinit> is in the table, ahead of B's
  local o ia ib
  o=$(order "$1")
  ia=$(command grep -nxF "$2" <<<"$o" | cut -d: -f1)
  ib=$(command grep -nxF "$3" <<<"$o" | cut -d: -f1)
  if [ -z "$ia" ] || [ -z "$ib" ]; then bad "$(basename "$1"): $2 or $3 is not in the <clinit> table"
  elif [ "$ia" -ge "$ib" ]; then bad "$(basename "$1"): $3's <clinit> (#$ib) runs before $2's (#$ia), which it depends on"
  fi
}
order() {  # the <clinit> table's class names, one per line
  awk '/number of methods/{p=1; next} p&&!/^\t\t[0-9]+,\t\/\/\t/{exit} p{print $NF}' "$1"
}
X="-XX:+UnlockExperimentalVMOptions"

link "$scratch/default.jop"
link "$scratch/hash2.jop" $X -XX:hashCode=2
link "$scratch/hash3.jop" $X -XX:hashCode=3
link "$scratch/rev.jop" -Djop.clinit.tiebreak=reverse
link "$scratch/rev2.jop" -Djop.clinit.tiebreak=reverse $X -XX:hashCode=2

n=$(order "$scratch/default.jop" | wc -l)
[ "$n" -ge 10 ] || bad "found $n <clinit> entries in DoAll; the table parse is broken"

# 1. hashing does not reach the image
for m in hash2 hash3; do
  if ! cmp -s "$scratch/default.jop" "$scratch/$m.jop"; then
    bad "DoAll linked under $m differs from the default link ($(diff "$scratch/default.jop" "$scratch/$m.jop" | command grep -c '^[<>]') lines):"
    diff <(order "$scratch/default.jop") <(order "$scratch/$m.jop") | sed 's/^/         /' | head -n 12
  fi
done
cmp -s "$scratch/rev.jop" "$scratch/rev2.jop" || bad "the reverse tie-break link depends on hashing"

# 2. the reverse tie-break is really a different order (anti-vacuity)
cmp -s "$scratch/default.jop" "$scratch/rev.jop" &&
  bad "-Djop.clinit.tiebreak=reverse produced the default image: check 3 cannot see the analysis"

# 3. dependencies stated by the sources. "A B" = A's <clinit> must run before B's.
#   jvm/obj/Clinit2.java: Clinit2_X writes Clinit2.abc and reads Clinit2_Y.y and
#   Clinit2_Z.z; Clinit2 calls Clinit2_invstat.getS(). IOFactory's <clinit>
#   allocates (GC); RtThreadImpl and Scheduler read IOFactory.
edges="jvm.obj.Clinit2 jvm.obj.Clinit2_X
jvm.obj.Clinit2_Y jvm.obj.Clinit2_X
jvm.obj.Clinit2_Z jvm.obj.Clinit2_X
jvm.obj.Clinit2_invstat jvm.obj.Clinit2
com.jopdesign.sys.GC com.jopdesign.io.IOFactory
com.jopdesign.io.IOFactory com.jopdesign.sys.RtThreadImpl
com.jopdesign.io.IOFactory com.jopdesign.sys.Scheduler"
for img in default rev; do
  while read -r a b; do before "$scratch/$img.jop" "$a" "$b"; done <<<"$edges"
done

# 4. the superclass, built through the app flow (whose clean takes only this app)
fx=ClinitOrderFixture
small=(make -s -C java/apps/Small JOP_CFG_DIR="build/$PRESET"
       APP_SRC="$PWD/.github/scripts/fixtures/clinit-order" APP_PKG=test APP_NAME=$fx)
"${small[@]}" >"$scratch/fixture.log" 2>&1 ||
  { tail -n 20 "$scratch/fixture.log"; echo "check-clinit-order: cannot build $fx"; exit 1; }
fxpp=java/apps/Small/$("${small[@]}" -p -n clean 2>/dev/null | sed -n 's/^PP_CLASSES_DIR := //p' | head -n 1)
PPDIR=$fxpp MAIN=test.$fx link "$scratch/fx.jop"
PPDIR=$fxpp MAIN=test.$fx link "$scratch/fx-rev.jop" -Djop.clinit.tiebreak=reverse
"${small[@]}" clean >/dev/null 2>&1
for img in fx fx-rev; do before "$scratch/$img.jop" test.ClinitBase test.ClinitSub; done

if [ "$fail" -ne 0 ]; then
  echo "check-clinit-order: FAIL -- the <clinit> order must be a function of the"
  echo "       classes and their dependencies alone (OldClinitOrder, status item 142)."
  exit 1
fi
echo "check-clinit-order: OK -- DoAll's $n <clinit> entries are identical under 3 hash modes; dependencies, a superclass included, first under both tie-breaks"
