# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# Self-contained, like every jig here: see ../README.md. Needs a Vivado with
# the Kintex-7 device files (2026.2 here).
set here      [file normalize [file dirname [info script]]]
set build_dir [file join $here build]
file mkdir $build_dir
read_verilog [file join $here UartLoopback.v]
read_xdc     [file join $here uart_loopback.xdc]
synth_design -top UartLoopback -part xc7k325tffg676-1
opt_design
place_design
route_design
write_bitstream -force [file join $build_dir UartLoopback.bit]
puts "LOOPBACK BITSTREAM DONE"
