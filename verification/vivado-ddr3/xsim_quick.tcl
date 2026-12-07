# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

run 5ms
puts "--- Signals at 5ms ---"
puts "clkwiz_locked = [get_value dut/clkWiz_locked]"
puts "mig_sys_rst = [get_value dut/mig_sys_rst]"
puts "init_calib_complete = [get_value dut/mig_init_calib_complete]"
exit
