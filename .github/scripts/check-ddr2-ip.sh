#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md -- "assert on content, never an exit status".
#
# The A-E115FB's DDR2 controller is made without a screen of the user's, or it is said what is
# missing (status item 247). Altera's wizard is a stand-in that does as the real one of 18.1 did on
# 2027-01-02: without $DISPLAY it leaves the PHY out, and ends with 0.
#
# PROVED RED 2027-01-02, each alone: the wizard started as it was until then, without a screen and with
# nothing looked at; the user's screen taken though there is xvfb; an earlier run's files not removed;
# `make ip` with the wizard itself; and no screen said on standard output with success.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
fail() { echo "  FAIL $*"; sed 's/^/       /' "$out/said" 2>/dev/null; exit 1; }
mkdir "$out/quartus" "$out/path"
cat > "$out/quartus/qmegawiz" <<'WIZARD'
#!/bin/sh
echo run >> "$RUNS"
: > ddr2_64bit_controller_phy.v
if [ -z "$DISPLAY" ]; then echo "java.awt.HeadlessException:"; exit 0; fi
for f in ddr2_64bit.qip ddr2_64bit_phy.v ddr2_64bit_phy_ddr_timing.sdc; do echo "on $DISPLAY" > $f; done
WIZARD
cat > "$out/xvfb-run" <<'SCREEN'
#!/bin/sh
[ "$1" = -a ] && shift
DISPLAY=:its-own exec "$@"
SCREEN
chmod +x "$out/quartus/qmegawiz" "$out/xvfb-run"
# A path with what the script needs, and no screen of this computer's.
for t in bash sh dirname mkdir rm python3 env cat; do ln -s "$(command -v $t)" "$out/path/$t"; done
export RUNS="$out/runs"
makes() {  # <display> <folder>: what it says is in $out/said
  env PATH="$out/path" DISPLAY="$1" fpga/a-e115fb-ddr2/ip-src/make_ip.sh "$out/quartus" "$2" > "$out/said" 2>&1
}

makes "" "$out/a" && fail "without any screen, it says that it has succeeded"
[ "$(wc -l < "$out/said")" = 1 ] && grep -q 'needs a screen.*install xvfb' "$out/said" || fail "without any screen, it does not say in one line what is needed"
[ ! -e "$RUNS" ] && [ ! -e "$out/a/ddr2_64bit.qip" ] || fail "without any screen, it makes half of a controller"
makes :7 "$out/b" && grep -qx "on :7" "$out/b/ddr2_64bit.qip" || fail "without xvfb, it does not use the user's screen"
ln -s "$out/xvfb-run" "$out/path/xvfb-run"
makes "" "$out/c" && grep -qx "on :its-own" "$out/c/ddr2_64bit.qip" || fail "with xvfb, and no screen, it does not make the controller"
makes :7 "$out/d" && grep -qx "on :its-own" "$out/d/ddr2_64bit.qip" || fail "with xvfb, it opens a window on the user's screen"
# A wizard that fails half way, whatever it is that it lacks.
sed -i 's/ ddr2_64bit_phy.v / /' "$out/quartus/qmegawiz"
makes "" "$out/c" && fail "half of a controller is taken for a whole one"
grep -q 'has not made the whole DDR2 controller' "$out/said" && [ ! -e "$out/c/ddr2_64bit.qip" ] || fail "half of a controller is not said to be that, or is used the next time"
# And without the one version of Quartus that has the wizard, which one it is.
python3 -B -c '
import sys
sys.path.insert(0, "fpga/scripts")
import find_tool
find_tool.TOOLS["quartus"] = ("QUARTUS_BIN_OF_NOBODY", "no_such_quartus", [], "free")
print(find_tool.find("quartus", exactly="18.1")[1])' > "$out/said"
grep -q '18\.1 is not installed' "$out/said" || fail "without any Quartus, it does not say that 18.1 is needed"
make -n -B -C fpga/a-e115fb-ddr2 ip 2> /dev/null > "$out/said" || true
grep -q 'ip-src/make_ip.sh' "$out/said" || fail "make ip does not make it so"
echo "  the A-E115FB's DDR2 controller is made on a screen of its own, or it is said that there is none"
