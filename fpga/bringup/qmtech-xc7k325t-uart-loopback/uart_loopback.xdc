# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# QMTECH XC7K325T development board: J11 by schematic V01 (2023-11-20), sheet 3.
set_property CFGBVS VCCO [current_design]
set_property CONFIG_VOLTAGE 3.3 [current_design]
set_property PACKAGE_PIN C16 [get_ports j11_1]
set_property PACKAGE_PIN A17 [get_ports j11_2]
set_property PACKAGE_PIN A18 [get_ports j11_3]
set_property PACKAGE_PIN A20 [get_ports j11_4]
set_property PACKAGE_PIN R26 [get_ports {led[0]}]
set_property PACKAGE_PIN P26 [get_ports {led[1]}]
set_property PACKAGE_PIN N26 [get_ports {led[2]}]
set_property IOSTANDARD LVCMOS33 [get_ports]
# An input whose wire is off reads low, and its port then returns nothing.
set_property PULLTYPE PULLDOWN [get_ports {j11_1 j11_3}]
set_property DRIVE 4 [get_ports {j11_2 j11_4}]
