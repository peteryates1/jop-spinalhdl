# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# Vivado project creation script for JOP DDR3 flash boot on Alchitry AU V2.
# Run with: vivado -mode batch -source vivado/tcl/create_project_flash.tcl

set script_dir [file dirname [file normalize [info script]]]
set repo_root  [file normalize [file join $script_dir ../..]]
set build_dir  [file normalize [file join $repo_root vivado/build]]
set proj_name  "jop_ddr3_flash"

file mkdir $build_dir
create_project -force $proj_name [file join $build_dir $proj_name] -part xc7a35tftg256-2

# Add generated RTL (JopDdr3Top.v — same entity name, built with hasConfigFlash)
# UNREACHABLE UNTIL STATUS ITEM 82. `make generate-flash` fails deliberately --
# no JopConfig preset sets bootMode = BootMode.Flash since 7258661 deleted
# JopDdr3FlashTopVerilog -- and project-flash depends on it, so nothing runs
# this script today. The path is corrected anyway: leaving it pointed at the
# old source-tree directory would mean that whoever restores flash boot gets a
# script that silently reads whatever stale netlist is lying around, which is
# precisely the failure the build-tree move exists to prevent.
set cfg_name [expr {[info exists ::env(JOP_FLASH_CFG)] ? $::env(JOP_FLASH_CFG) : "auFlash"}]
set rtl_dir [file normalize [file join $repo_root ../.. build $cfg_name rtl]]
set rtl_file [file join $rtl_dir JopDdr3Top.v]
if {[file exists $rtl_file]} {
  add_files -norecurse $rtl_file
}

# Add generated .bin files (BRAM init)
set bin_files [glob -nocomplain [file join $rtl_dir JopDdr3Top*.bin]]
if {[llength $bin_files] > 0} {
  add_files -norecurse $bin_files
}

# Add constraints: base + flash
set xdc_base [file join $repo_root vivado/constraints/alchitry_au_v2.xdc]
if {[file exists $xdc_base]} {
  add_files -fileset constrs_1 -norecurse $xdc_base
}
set xdc_flash [file join $repo_root vivado/constraints/flash.xdc]
if {[file exists $xdc_flash]} {
  add_files -fileset constrs_1 -norecurse $xdc_flash
}

# Add Clock Wizard IP
set clk_wiz_xci [file join $repo_root vivado/ip/clk_wiz_0/clk_wiz_0.xci]
if {[file exists $clk_wiz_xci]} {
  add_files -norecurse $clk_wiz_xci
  generate_target all [get_files $clk_wiz_xci]
}

# Add MIG IP
set mig_xci [file join $repo_root vivado/ip/mig_7series_0/mig_7series_0.xci]
if {[file exists $mig_xci]} {
  add_files -norecurse $mig_xci
  generate_target all [get_files $mig_xci]
}

# Set top module
if {[llength [get_files -quiet [file join $rtl_dir JopDdr3Top.v]]] > 0} {
  set_property top JopDdr3Top [current_fileset]
}

update_compile_order -fileset sources_1
close_project
puts "INFO: Created project [file join $build_dir $proj_name $proj_name.xpr]"
