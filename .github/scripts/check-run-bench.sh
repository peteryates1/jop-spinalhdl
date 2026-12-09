#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-08 on the unfixed run_bench (status item 125): 13 of 13 checks
# failed. Run with its own arguments in this scratch tree it programmed the Wukong
# with a wukongFull (1 Mbaud) bitstream, then downloaded to ttyUSB0 -- the
# A-E115FB's CH340, listed first -- at 2000000. Also red by mutation: the
# descriptor's BAUD in place of the summary's (dual sdr: 2000000), the IDCODE check
# skipped, and summary_baud reading a fixed $3.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: run_bench drives the board a BUILD was made for, at the rate
# that build states, through the port the unit's console alias resolves to.
#
# Until 2026-12-08 fpga/scripts/run_bench took a board name and a bitstream
# path, and said:
#
#   ae115fb)   UART=/dev/ttyUSB0; BAUD=2000000
#   ep4cgx150) UART=/dev/ttyUSB1; BAUD=2000000
#   wukong)    UART=$(usb_serial_map | awk '/1a86:7523/{print $1; exit}') BAUD=2000000
#
# Three defects in four lines (status item 125): the baud is per PRESET, not
# per board (wukongFull is 1 Mbaud, wukongDdr3 2 Mbaud, one board); ttyUSB0/1
# are port paths, which move on every replug; and 1a86:7523 is the CH340 of
# BOTH the Wukong and the A-E115FB, so `exit` drove whichever enumerated first.
#
# HOW THIS RUNS WITHOUT HARDWARE. run_bench is copied into a scratch tree whose
# fpga/scripts holds STUBS for usb_serial_map, jtag_probe_map and download.py,
# and whose PATH holds stubs for sbt (it prints a descriptor this project's
# HwVerifyDescriptorMain wrote), sudo, openFPGALoader and quartus_pgm. Each stub
# logs its arguments; the checks read the logs. PATH excludes /usr/local/bin
# (the patched openFPGALoader) and every tool run_bench reaches is under the
# scratch root, so no FPGA is programmed and no port is opened -- also when
# this is run against an unfixed run_bench, which is how it was proved red.
#
# The summaries and descriptors are real generator output, 2026-12-08
# (.github/scripts/fixtures). dualSplitRates is wukongDualIndependent's summary
# with the [sdr] rate changed to 1000000, while its descriptor still says
# BAUD_sdr=2000000: the one case that tells "the summary's rate" from "the
# config's", and "this system's" from "the first system's".
#
# Usage: .github/scripts/check-run-bench.sh
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
REPO=$PWD
FIX=$REPO/.github/scripts/fixtures
fail=0
pass() { echo "  ok    $1"; }
flunk() { echo "  FAIL  $1"; [ $# -gt 1 ] && sed 's/^/          /' <<<"$2" | tail -6; fail=1; }

T=$(mktemp -d "${TMPDIR:-/tmp}/run-bench-guard.XXXXXX")
trap 'rm -rf "$T"' EXIT

# --- the scratch tree ----------------------------------------------------------
mkdir -p "$T/fpga/scripts" "$T/bin" "$T/quartus/bin" "$T/log" "$T/desc" "$T/build" "$T/setup"
# The scripts run_bench is made of, copied (never linked: Python resolves a
# symlinked script's directory, and would then import the REAL tools).
for f in run_bench hw_verify.py jop_setup.py run_session.py summary_baud; do
  [ -e "fpga/scripts/$f" ] && cp "fpga/scripts/$f" "$T/fpga/scripts/"
done
cp setup/*.toml "$T/setup/"
cp "$FIX"/descriptors/*.desc "$T/desc/"

stub() {  # stub <path> <body>: a logging stub
  printf '#!/usr/bin/env bash\necho "$(basename "$0") $*" >> "%s/log/calls"\n%s\n' "$T" "$2" > "$1"
  chmod +x "$1"
}

# usb_serial_map: an alias resolves to its own by-id path; a listing (what the
# unfixed run_bench parsed) shows BOTH CH340s, the A-E115FB's first.
stub "$T/fpga/scripts/usb_serial_map" '
case "${1:-}" in
  --by-id|--tty)
    case " ${STUB_CONSOLES:-} " in
      *" $2 "*) echo "/dev/serial/by-id/stub-$2" ;;
      *) echo "unknown board alias: $2" >&2; exit 3 ;;
    esac ;;
  *) echo "/dev/ttyUSB0  1a86:7523  USB2.0-Serial  ae115fb"
     echo "/dev/ttyUSB1  1a86:7523  USB Serial     wukong" ;;
esac'
stub "$T/fpga/scripts/jtag_probe_map" '
case "${1:-}" in
  --assert-device) exit 0 ;;
  --cable)  echo "USB-Blaster [stub-$2]" ;;
  --busdev) echo "stub-busdev-$2" ;;
esac'
# download.py is run as `python3 download.py`, so its stub is Python.
cat > "$T/fpga/scripts/download.py" <<EOF
import sys
with open("$T/log/calls", "a") as f:
    f.write("download.py " + " ".join(sys.argv[1:]) + "\n")
print("STUB DOWNLOAD", *sys.argv[1:])
EOF
# sbt: answer HwVerifyDescriptorMain with the descriptor of the preset named.
stub "$T/bin/sbt" '
p=$(sed -n "s/.*HwVerifyDescriptorMain \([^ \"]*\).*/\1/p" <<<"$*")
[ -f "'"$T"'/desc/$p.desc" ] || { echo "[error] Unknown preset: $p"; exit 1; }
sed "s/^/[info] /" "'"$T"'/desc/$p.desc"'
stub "$T/bin/sudo" 'exec "$@"'
stub "$T/bin/openFPGALoader" 'true'
stub "$T/quartus/bin/quartus_pgm" 'true'
export PATH="$T/bin:/usr/bin:/bin" QUARTUS_BIN="$T/quartus/bin" QUARTUS_PGM="$T/quartus/bin/quartus_pgm"
export JOP_SETUP="$T/setup" STUB_CONSOLES="wukong ae115fb wukong-pico-0 wukong-pico-1"
echo "// stub image" > "$T/app.jop"

# A build: its summary (real) and a bitstream file for the tool to find.
build() {  # build <preset> <summary fixture> <bitstream relpath>
  mkdir -p "$T/build/$1/rtl" "$(dirname "$T/build/$1/$3")"
  cp "$FIX/summaries/$2"/rtl/*.summary.txt "$T/build/$1/rtl/"
  touch "$T/build/$1/$3"
}
build wukongFull            wukongFull     vivado/build/JopDdr3WukongTop.bit
build wukongDdr3            wukongDdr3     vivado/build/JopDdr3WukongTop.bit
build ae115fbDdr2           ae115fbDdr2    quartus/output_files/jop_ddr2.sof
build wukongDualIndependent dualSplitRates vivado/build/JopDualWukongTop.bit

run() {  # run <args...>: run_bench in the scratch tree; output in $out, log in $calls
  : > "$T/log/calls"
  out=$(cd "$T" && timeout 120 "$T/fpga/scripts/run_bench" "$@" 2>&1); rc=$?
  calls=$(cat "$T/log/calls")
}
called() { grep -qxF -- "$1" <<<"$calls"; }

# --- 1. what the script says ---------------------------------------------------
# Code lines only: a # comment may tell the story of the constants it removed.
# (run_bench's docstring is code here, so it tells that story without them.)
code=$(grep -vE '^\s*#' fpga/scripts/run_bench)
if grep -qE '/dev/tty(USB|ACM)' <<<"$code"; then
  flunk "names a port PATH:" "$(grep -nE '/dev/tty(USB|ACM)' fpga/scripts/run_bench)"
else pass "names no port path"; fi
if grep -qiE '\b[0-9a-f]{4}:[0-9a-f]{4}\b' <<<"$code"; then
  flunk "matches a USB VID:PID itself:" "$(grep -niE '\b[0-9a-f]{4}:[0-9a-f]{4}\b' fpga/scripts/run_bench | grep -vE '^[0-9]+:\s*#')"
else pass "matches no VID:PID"; fi
if grep -qE '\b(9600|19200|38400|57600|115200|[1-9][0-9]{5,6})\b' <<<"$code"; then
  flunk "states a baud rate:" "$(grep -nE '\b(115200|[1-9][0-9]{5,6})\b' fpga/scripts/run_bench | grep -vE '^[0-9]+:\s*#')"
else pass "states no baud rate"; fi

# --- 2. the plan, without touching anything ------------------------------------
plan_check() {  # plan_check <label> <want baud> <want console alias> <args...>
  local label=$1 baud=$2 alias=$3; shift 3
  run --dry-run "$@"
  if [ $rc -ne 0 ]; then flunk "$label: dry run refused" "$out"; return; fi
  grep -qE "^ *baud +$baud\b" <<<"$out" || { flunk "$label: baud is not $baud" "$out"; return; }
  grep -qF "/dev/serial/by-id/stub-$alias" <<<"$out" || { flunk "$label: console is not $alias" "$out"; return; }
  if grep -qE '^(openFPGALoader|quartus_pgm|download.py|jtag_probe_map) ' <<<"$calls"; then
    flunk "$label: a dry run reached a tool that touches hardware" "$calls"; return; fi
  called "usb_serial_map --by-id $alias" || { flunk "$label: the port was not resolved by its alias" "$calls"; return; }
  pass "$label: $baud baud on $alias, nothing touched"
}
plan_check "wukongFull (1 Mbaud)"  1000000 wukong  wukongFull "$T/app.jop" 5
plan_check "wukongDdr3 (2 Mbaud)"  2000000 wukong  wukongDdr3 "$T/app.jop" 5
plan_check "ae115fbDdr2"           2000000 ae115fb ae115fbDdr2 "$T/app.jop" 5
plan_check "dual, first system"    2000000 wukong-pico-1 wukongDualIndependent "$T/app.jop" 5
plan_check "dual, SYSTEM sdr"      1000000 wukong-pico-0 --system sdr wukongDualIndependent "$T/app.jop" 5

# --- 3. a run: what reaches the loader and download.py -------------------------
bench_check() {  # bench_check <label> <probe alias> <want download line> <want program line> <args...>
  local label=$1 probe=$2 dl=$3 pg=$4; shift 4
  run "$@"
  # The IDCODE check comes FIRST: quartus_pgm exits 0 on a broken chain.
  first=$(grep -nE '^(jtag_probe_map --assert-device|openFPGALoader|quartus_pgm) ' <<<"$calls" | head -1)
  [[ "$first" == *"jtag_probe_map --assert-device $probe" ]] ||
    { flunk "$label: did not assert $probe's device before programming" "$calls"; return; }
  called "$pg"  || { flunk "$label: not programmed as '$pg'" "$calls"; return; }
  called "$dl"  || { flunk "$label: download.py was not called as '$dl'" "$calls"; return; }
  pass "$label"
}
bench_check "wukongFull: programs its bitstream, downloads at 1000000 on wukong" wukong \
  "download.py -e $T/app.jop /dev/serial/by-id/stub-wukong 1000000" \
  "openFPGALoader -c dirtyJtag --busdev-num stub-busdev-wukong $T/build/wukongFull/vivado/build/JopDdr3WukongTop.bit" \
  wukongFull "$T/app.jop" 5
bench_check "ae115fbDdr2: programs through its own cable, downloads on ae115fb" ae115fb \
  "download.py -e $T/app.jop /dev/serial/by-id/stub-ae115fb 2000000" \
  "quartus_pgm -c USB-Blaster [stub-ae115fb] -m JTAG -o p;$T/build/ae115fbDdr2/quartus/output_files/jop_ddr2.sof" \
  ae115fbDdr2 "$T/app.jop" 5

# --- 4. refusals: nothing is programmed ----------------------------------------
refuse_check() {  # refuse_check <label> <phrase> <args...>
  local label=$1 phrase=$2; shift 2
  run "$@"
  if [ $rc -eq 0 ]; then flunk "$label: accepted" "$out"; return; fi
  grep -qF "$phrase" <<<"$out" || { flunk "$label: refused, but not saying '$phrase'" "$out"; return; }
  if grep -qE '^(openFPGALoader|quartus_pgm|download.py) ' <<<"$calls"; then
    flunk "$label: refused only after touching the board" "$calls"; return; fi
  pass "$label: refused"
}
rm "$T/build/wukongDdr3/rtl/"*.summary.txt
refuse_check "a build with no summary" "no build summary" wukongDdr3 "$T/app.jop" 5
STUB_CONSOLES="ae115fb" refuse_check "an unresolved console" "did not resolve" wukongFull "$T/app.jop" 5
refuse_check "an unknown system" "no system 'nosuch'" --system nosuch wukongDualIndependent "$T/app.jop" 5

if [ $fail -ne 0 ]; then
  cat <<'EOF'

run_bench must take a BUILD (a preset), read the rate from that build's
summary (fpga/scripts/summary_baud, as console.mk does), resolve the unit's
console and probe by alias (usb_serial_map --by-id, jtag_probe_map), and
refuse before touching a board when any of those is missing.
EOF
  exit 1
fi
echo "  run_bench drives the build's own board, rate and console"
