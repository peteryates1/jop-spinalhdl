# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# ---------------------------------------------------------------------------
# Make a DDR3 controller, once (status item 247). The boards' own create_mig.tcl
# are four copies of this, which differ in the FPGA's name.
#
#   JOP_MIG_PRJ   its project file, jop.generate.DesignFlowMain's  (required)
#   JOP_IP_DIR    where it goes: <dir>/mig_7series_0/...           (required)
#   JOP_PART      the FPGA                                          (required)
#
# ONE FOLDER FOR EACH SETTING of the controller. With one for a board, a design
# got whatever setting had been made last, and its clock with it.
# ---------------------------------------------------------------------------

foreach name {JOP_MIG_PRJ JOP_IP_DIR JOP_PART} {
  if {![info exists ::env($name)] || $::env($name) eq ""} {
    puts "ERROR: $name must be set (vivado_create_mig.tcl)"
    exit 1
  }
}
set mig_prj [file normalize $::env(JOP_MIG_PRJ)]
set ip_root [file normalize $::env(JOP_IP_DIR)]
set mig     mig_7series_0
if {![file exists $mig_prj]} {
  puts "ERROR: there is no $mig_prj"
  exit 1
}

foreach stale [glob -nocomplain [file join $ip_root $mig*]] { file delete -force $stale }
create_project -force managed_ip_project [file join $ip_root managed_ip_project] -part $::env(JOP_PART)
create_ip -name mig_7series -vendor xilinx.com -library ip -module_name $mig -dir $ip_root
set ip [lindex [get_ips $mig] 0]
set_property -dict [list \
  CONFIG.XML_INPUT_FILE $mig_prj \
  CONFIG.RESET_BOARD_INTERFACE {Custom} \
  CONFIG.MIG_DONT_TOUCH_PARAM {Custom} \
  CONFIG.BOARD_MIG_PARAM {Custom} \
] $ip

generate_target all $ip
set xci [get_property IP_FILE $ip]
create_ip_run [get_files $xci]
launch_runs -jobs 8 ${mig}_synth_1
wait_on_run ${mig}_synth_1
if {[get_property PROGRESS [get_runs ${mig}_synth_1]] ne "100%"} {
  puts "ERROR: the DDR3 controller was not synthesised"
  exit 1
}
close_project
puts "INFO: the DDR3 controller is in [file join $ip_root $mig]"
