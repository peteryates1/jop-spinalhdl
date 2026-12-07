#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# Copy Intel's SDRAM tri-state controller out of a Quartus install and apply
# the one-line change JOP's SDR builds need.
#
#   fpga/scripts/fetch-altera-sdram-ip.sh <quartus dir> <out dir>
#
# WHY IT IS NOT IN THE REPO. altera_sdram_tri_controller.v and efifo_module.v
# are Intel's, under the Intel FPGA IP License, not GPL; this project carries
# no vendor files (THIRD-PARTY.md). Quartus 25.1 no longer ships them -- only an
# "outdated IP" marker -- so they come from an install that does: 18.1, which
# setup/host.toml lists.
#
# THE PATCH. With TRISTATE_EN = 0 the controller's DQ input must still come
# from sdram_dq_in, because JopTop drives the pad tri-state itself (separate
# in/out/oe). Intel's `assign dq = TRISTATE_EN ? sdram_dq_in : sdram_dq;`
# reads the output bus instead. The repo's copy carried this change from
# 2026-02-19 (d9462c2b); it is applied here instead, and the script refuses if
# the original line is not there exactly once.
set -euo pipefail

qdir="$1"; out="$2"
src="$qdir/../ip/altera/altera_sdram_tri_controller"
for f in altera_sdram_tri_controller.v efifo_module.v; do
  [ -f "$src/$f" ] || {
    echo "fetch-altera-sdram-ip: no $src/$f -- Intel's SDRAM tri-state controller is" >&2
    echo "  needed for Altera SDR builds and only older Quartus releases ship it" >&2
    echo "  (18.1 does; 25.1 does not). Add an 18.1 install to setup/host.toml." >&2
    exit 1
  }
done

mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp "$src/altera_sdram_tri_controller.v" "$src/efifo_module.v" "$tmp/"
chmod u+w "$tmp"/*.v

orig='   assign dq = TRISTATE_EN ? sdram_dq_in : sdram_dq;'
n=$(tr -d '\r' < "$tmp/altera_sdram_tri_controller.v" | grep -cxF "$orig" || true)
[ "$n" = 1 ] || {
  echo "fetch-altera-sdram-ip: expected the line" >&2
  echo "  $orig" >&2
  echo "exactly once in $src/altera_sdram_tri_controller.v, found $n -- a different" >&2
  echo "IP version; check the DQ input path before changing this script." >&2
  exit 1
}
tr -d '\r' < "$tmp/altera_sdram_tri_controller.v" | awk -v o="$orig" '
  $0 == o {
    print "   // PATCHED by fpga/scripts/fetch-altera-sdram-ip.sh: always use sdram_dq_in, so"
    print "   // separate DQ in/out/oe works with TRISTATE_EN=0. Original:"
    print "   // assign dq = TRISTATE_EN ? sdram_dq_in : sdram_dq;"
    print "   assign dq = sdram_dq_in;"
    next
  }
  { print }' > "$out/altera_sdram_tri_controller.v"
tr -d '\r' < "$tmp/efifo_module.v" > "$out/efifo_module.v"
echo "fetched and patched Intel's SDRAM controller from $src into $out"
