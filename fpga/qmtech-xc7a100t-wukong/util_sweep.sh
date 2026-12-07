#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# Utilization sweep: generate Verilog for each config variant, run Vivado synth, extract LUT counts.
# Usage: ./util_sweep.sh
# Results written to vivado/build/util_sweep/results.csv

set -e

REPO_ROOT="$(cd ../.. && pwd)"
VIVADO="${VIVADO_HOME:-$(python3 "$REPO_ROOT/fpga/scripts/jop_setup.py" host vivado 2025.2)}/bin/vivado"
BUILD_DIR="$REPO_ROOT/fpga/qmtech-xc7a100t-wukong/vivado/build/util_sweep"
# Generated RTL lands under build/<config>/rtl, one directory per sweep
# label (see jop.system.UtilSweep). Resolved per label inside the loop.
RTL_ROOT="$REPO_ROOT/build"
IP_ROOT="$REPO_ROOT/fpga/qmtech-xc7a100t-wukong/vivado/ip"
XDC="$REPO_ROOT/fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_ddr3_base.xdc"
export LC_ALL=en_US.UTF-8 LANG=en_US.UTF-8

LABELS="baseline no_icu no_acache icu_full icu_dsp fcu lcu dcu all_cu eth sd sd_spi eth_sd full ocache_32 ocache_64 ocache_16f acache_32 acache_8e mcache_32b"

mkdir -p "$BUILD_DIR"

# Step 1: Generate all Verilog variants (fast, sequential via sbt)
# Each variant gets its own subdirectory for .v and .bin files to avoid collisions.
echo "=== Generating all Verilog variants ==="
for label in $LABELS; do
    echo "--- $label ---"
    cd "$REPO_ROOT"
    sbt -error "runMain jop.system.UtilSweep $label" 2>&1 | tail -3
    RTL_DIR="$RTL_ROOT/utilsweep-$label/rtl"
    mkdir -p "$BUILD_DIR/$label"
    cp "$RTL_DIR/JopDdr3WukongTop.v" "$BUILD_DIR/$label/JopDdr3WukongTop.v"
    cp "$RTL_DIR"/JopDdr3WukongTop.v_*.bin "$BUILD_DIR/$label/" 2>/dev/null || true
done

# Step 2: Create per-variant TCL scripts and run synth (2 at a time)
synth_one() {
    local label=$1
    local logdir="$BUILD_DIR/$label"
    mkdir -p "$logdir"

    cat > "$logdir/synth.tcl" << TCLEOF
read_ip [glob $IP_ROOT/clk_wiz_0/clk_wiz_0.xci]
read_ip [glob $IP_ROOT/mig_7series_0/mig_7series_0.xci]
read_verilog $logdir/JopDdr3WukongTop.v
read_xdc $XDC
synth_design -top JopDdr3WukongTop -part xc7a100tfgg676-2
report_utilization -file $logdir/util.rpt
report_utilization -hierarchical -hierarchical_depth 3 -file $logdir/util_hier.rpt
TCLEOF

    echo "--- Synthesizing $label ---"
    $VIVADO -mode batch -notrace \
        -source "$logdir/synth.tcl" \
        -log "$logdir/vivado.log" \
        -journal "$logdir/vivado.jou" > /dev/null 2>&1

    if [ -f "$logdir/util.rpt" ]; then
        LUTS=$(grep "| Slice LUTs" "$logdir/util.rpt" | head -1 | awk '{print $4}')
        REGS=$(grep "| Slice Registers" "$logdir/util.rpt" | head -1 | awk '{print $4}')
        BRAM=$(grep "| Block RAM Tile" "$logdir/util.rpt" | head -1 | awk '{print $4}')
        DSP=$(grep "| DSPs" "$logdir/util.rpt" | head -1 | awk '{print $3}')
        echo "$label,$LUTS,$REGS,$BRAM,$DSP"
    else
        echo "$label,FAIL,FAIL,FAIL,FAIL"
    fi
}

echo ""
echo "=== Running Vivado synthesis (2 parallel) ==="
echo "label,luts,regs,bram,dsp" > "$BUILD_DIR/results.csv"

# Run 2 at a time to stay within memory
PIDS=()
TMPFILES=()
for label in $LABELS; do
    tmpf=$(mktemp)
    TMPFILES+=("$tmpf")
    synth_one "$label" > "$tmpf" &
    PIDS+=($!)

    # Wait if we have 2 running
    if [ ${#PIDS[@]} -ge 2 ]; then
        for pid in "${PIDS[@]}"; do
            wait $pid
        done
        for tf in "${TMPFILES[@]}"; do
            cat "$tf" >> "$BUILD_DIR/results.csv"
            cat "$tf"
            rm "$tf"
        done
        PIDS=()
        TMPFILES=()
    fi
done

# Wait for remaining
for pid in "${PIDS[@]}"; do
    wait $pid
done
for tf in "${TMPFILES[@]}"; do
    cat "$tf" >> "$BUILD_DIR/results.csv"
    cat "$tf"
    rm "$tf"
done

echo ""
echo "=== RESULTS ==="
column -t -s, "$BUILD_DIR/results.csv"

echo ""
echo "=== HIERARCHICAL BREAKDOWN (sd variant — SdNative investigation) ==="
if [ -f "$BUILD_DIR/sd/util_hier.rpt" ]; then
    # Show top-level modules and any SD-related hierarchy
    grep -E '^\|.*\|.*\|' "$BUILD_DIR/sd/util_hier.rpt" | head -40
    echo ""
    echo "--- SdNative module (if visible) ---"
    grep -i 'sdnative\|sd_native' "$BUILD_DIR/sd/util_hier.rpt" || echo "(not found — may be flattened)"
fi
