# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# Print the package pins of each Xilinx part that can take a SINGLE-ENDED
# clock onto the dedicated clock network: the P side of every MRCC/SRCC pair.
# This is where hardware/src/main/scala/hw/ClockCapablePins.scala's table
# comes from (status item 208); rerun it when a board brings a new die or
# package, and paste the printed set in.
#
#   vivado -mode batch -nojournal -nolog -source fpga/scripts/clock_capable_pins.tcl \
#          -tclargs xc7a100tfgg676-1 xc7a50tfgg484-1 xc7a35tftg256-1
#
# An empty linked design is enough: the pins are the package's, not a design's.
# ---------------------------------------------------------------------------

if {[llength $argv] == 0} {
  puts "usage: -tclargs <part> \[<part> ...\]   e.g. xc7a100tfgg676-1"
  exit 1
}
foreach part $argv {
  create_project -in_memory -part $part
  link_design -part $part
  set all [get_package_pins -filter {IS_CLK_CAPABLE == 1}]
  set p {}
  foreach pin $all {
    if {[regexp {^IO_L\d+P_.*_(MRCC|SRCC)_} [get_property PIN_FUNC $pin]]} { lappend p $pin }
  }
  puts "PART $part: [llength $all] clock-capable, [llength $p] P side"
  puts "  [join [lsort -dictionary $p] {, }]"
  close_project
}
