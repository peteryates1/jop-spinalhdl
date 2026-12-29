# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# QMTECH XC7K325T development board. Clock and LEDs: the vendor's
# Test01_led_key; J11: schematic V01 (2023-11-20), sheet 3.
set_property CFGBVS VCCO [current_design]
set_property CONFIG_VOLTAGE 3.3 [current_design]

set_property PACKAGE_PIN F22 [get_ports clk_in]
create_clock -period 20.000 -name clk_in [get_ports clk_in]

set_property PACKAGE_PIN R26 [get_ports {led[0]}]
set_property PACKAGE_PIN P26 [get_ports {led[1]}]
set_property PACKAGE_PIN N26 [get_ports {led[2]}]

set_property PACKAGE_PIN C16 [get_ports {j11[0]}]
set_property PACKAGE_PIN A17 [get_ports {j11[1]}]
set_property PACKAGE_PIN A18 [get_ports {j11[2]}]
set_property PACKAGE_PIN A20 [get_ports {j11[3]}]
set_property PACKAGE_PIN B16 [get_ports {j11[4]}]
set_property PACKAGE_PIN B17 [get_ports {j11[5]}]
set_property PACKAGE_PIN A19 [get_ports {j11[6]}]
set_property PACKAGE_PIN B20 [get_ports {j11[7]}]

set_property IOSTANDARD LVCMOS33 [get_ports]
set_property PULLTYPE PULLDOWN [get_ports {j11[*]}]
set_property DRIVE 4 [get_ports {j11[*]}]

# Asynchronous serial at 115200 baud, and LEDs.
set_false_path -to   [get_ports {j11[*] led[*]}]
set_false_path -from [get_ports {j11[*]}]
