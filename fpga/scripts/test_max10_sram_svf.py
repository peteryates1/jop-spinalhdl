#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2027 Peter Yates
"""Tests for max10_sram_svf.py: what it writes cannot change a MAX 10's flash.

Run: python3 fpga/scripts/test_max10_sram_svf.py
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import max10_sram_svf as m

# quartus_cpf 25.1's file for the MAX1000, 2027-01-02, with its data cut short.
QUARTUS = """!Quartus Prime SVF converter 25.1
FREQUENCY 1.00E+07 HZ;
TRST ABSENT;
ENDDR IDLE;
ENDIR IRPAUSE;
STATE IDLE;
!Max 10 Enable ISP
SIR 10 TDI (2CC);
RUNTEST IDLE 3500003 TCK ENDSTATE IDLE;
!Max 10 DSM Clear
SIR 10 TDI (203);
SDR 23 TDI (000000);
SIR 10 TDI (3F2);
RUNTEST 3500003 TCK;
!Max 10 Program ICB
SIR 10 TDI (3F4);
SDR 32 TDI (6C48A50F);
!Max 10 Disable ISP
SIR 10 TDI (201);
RUNTEST 3500003 TCK;
SIR 10 TDI (002);
RUNTEST 1000000 TCK;
SDR 64 TDI (00000000
\tFFFFFFFF);
SIR 10 TDI (004);
RUNTEST 50 TCK;
SDR 8 TDI (00) TDO (20) MASK (20);
SIR 10 TDI (003);
RUNTEST 40960 TCK;
SIR 10 TDI (3FF);
RUNTEST 10000 TCK;
STATE IDLE;
"""


class SramOnly(unittest.TestCase):
    def test_flash_part_is_gone_and_the_rest_is_whole(self):
        out = m.sram_only(QUARTUS)
        self.assertEqual(m.instructions(out), ["002", "004", "003", "3FF"])
        self.assertIn("SDR 64 TDI (00000000\n\tFFFFFFFF);", out)
        self.assertIn("TDO (20) MASK (20)", out)
        self.assertIn("FREQUENCY 1.00E+07 HZ;", out)
        self.assertNotIn("6C48A50F", out)

    def test_an_instruction_of_the_flash_after_it_is_refused(self):
        for bad in ("2CC", "3F2", "3F4", "2F2", "2F4", "203"):
            with self.assertRaisesRegex(ValueError, bad):
                m.sram_only(QUARTUS + f"SIR 10 TDI ({bad});\n")

    def test_an_instruction_it_cannot_read_is_refused(self):
        with self.assertRaises(ValueError):
            m.sram_only(QUARTUS + "SIR 12 TDI (0CCC);\n")

    def test_no_sram_part_or_no_check_of_the_end_is_refused(self):
        with self.assertRaises(ValueError):
            m.sram_only(QUARTUS.split("SIR 10 TDI (002)")[0])
        with self.assertRaises(ValueError):
            m.sram_only(QUARTUS.replace(" TDO (20) MASK (20)", ""))

    def test_twice_is_refused(self):
        # Two devices, or two designs: which one the flash part is of is not known.
        with self.assertRaises(ValueError):
            m.sram_only(QUARTUS + QUARTUS)


if __name__ == "__main__":
    unittest.main()
