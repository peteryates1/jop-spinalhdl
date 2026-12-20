# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# Print the package pins of each Altera part that are DEDICATED CLOCK INPUTS:
# every bonded pad the Quartus device database marks BOOL_IS_CLOCK_PAD that is
# also a global clock input by function -- CLKn, CLKnp/CLKnn, CLKIOn. Both
# sides of each pair take a single-ended clock. On the Cyclone IV GX the
# database also flags the transceiver REFCLKs; those without a CLKIO function
# feed only the transceivers, so they are left out. This is where the Altera
# rows of hardware/src/main/scala/hw/ClockCapablePins.scala come from (status
# item 209); rerun it when a board brings a new die or package, and paste the
# printed set in.
#
#   quartus_cdb -t fpga/scripts/clock_capable_pins_quartus.tcl \
#       EP4CGX150DF27I7 EP4CE115F23I7 5CEBA2U15C8 10M08SAU169C8G 10M08SAE144C8G EP4CE6E22C8
#
# quartus_cdb, not quartus_sh: the pad queries (advanced_device) exist only
# there. Pins are walked by PIN, not by pad index -- INT_PAD_COUNT counts I/O
# pads only and misses the dedicated clock pads. The grade does not matter.
# ---------------------------------------------------------------------------

load_package advanced_device
if {[llength $argv] == 0} {
  puts "usage: quartus_cdb -t clock_capable_pins_quartus.tcl <part> \[<part> ...\]   e.g. EP4CGX150DF27I7"
  exit 1
}
foreach part $argv {
  load_device -part $part
  set pins {}
  for {set i 0} {$i < [get_pkg_data INT_PIN_COUNT]} {incr i} {
    set name [get_pkg_data STRING_USER_PIN_NAME -pin $i]
    foreach pad [get_pkg_data LIST_PAD_IDS -pin $i] {
      if {[get_pad_data BOOL_IS_BONDED -pad $pad] && [get_pad_data BOOL_IS_CLOCK_PAD -pad $pad]
          && [regexp {\mCLK(IO)?\d+[pn]?\M} [get_pad_data STRING_AUXILIARY_FUNCTION_NAME -pad $pad]]} {
        lappend pins $name
      }
    }
  }
  set pins [lsort -dictionary -unique $pins]
  puts "PART $part: [llength $pins] dedicated clock inputs"
  puts "  \"[join $pins {", "}]\""
  unload_device
}
