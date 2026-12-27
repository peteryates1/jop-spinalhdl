#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-27, each by itself: a device it may not ask taken for well, or for the
# right one by an empty serial or any product; one that answers reset, or a dead one without
# being told; and after a reset the old number asked, or one gone or still dead forgiven.
# ---------------------------------------------------------------------------
# usb_health finds probes and consoles that are on the bus and do not answer (status item
# 226). It must not call a healthy device dead, reset one that works, or pass over one it
# was not allowed to ask: so each of those here, with a bus made of dictionaries.
#
# Run: python3 fpga/scripts/test_usb_health.py
# ---------------------------------------------------------------------------
import importlib.machinery
import importlib.util
import os
import sys
import unittest

HERE = os.path.dirname(os.path.realpath(__file__))
_loader = importlib.machinery.SourceFileLoader("usb_health", os.path.join(HERE, "usb_health"))
sys.dont_write_bytecode = True
usb_health = importlib.util.module_from_spec(importlib.util.spec_from_loader("usb_health", _loader))
_loader.exec_module(usb_health)


def device(port, serial, vidpid="1209:c0ca", product="", node=None):
    return dict(port=port, vidpid=vidpid, serial=serial, product=product, node=node or f"node-{port}")


BUS = [device("1-9", "AAAA111122223333"), device("1-12", "BBBB444455556666"),
       device("1-6", "", "1a86:7523", "USB Serial"), device("1-15", "", "1a86:7523", "USB2.0-Serial")]
ENTRIES = [("board", dict(serial="AAAA111122223333")), ("other", dict(serial="BBBB444455556666")),
           ("board-0", dict(vidpid="1209:c0ca", serial="AAAA111122223333", product="")),
           ("ch340", dict(vidpid="1a86:7523", serial="", product="USB2.0-Serial")), ("away", dict(serial="FFFF0000"))]


class Health(unittest.TestCase):

    def run_check(self, answers, reset=None, bus=BUS, quiet=False, after=None):
        """answers: node -> what ask() gives; after: the bus once something was reset."""
        self.said, self.asked, self.was_reset = [], [], []

        def ask(node):
            self.asked.append(node)
            a = answers.get(node)
            a = a.pop(0) if isinstance(a, list) else a
            if a is usb_health.NotAllowed:
                raise a
            return a

        def do_reset(node):
            self.was_reset.append(node)
            if reset != "works":
                raise reset

        lists = [bus] + [after if after is not None else bus] * 9
        return usb_health.check(ENTRIES, lambda: lists.pop(0), ask=ask, reset=do_reset if reset else None,
                                wait=lambda s: None, say=self.said.append, quiet=quiet)

    def text(self):
        return "\n".join(self.said)

    def test_all_well(self):
        self.assertEqual(self.run_check({}), 0)
        self.assertIn("ok       1-9 1209:c0ca board, board-0", self.text())
        self.assertIn("ch340", self.text())
        self.assertIn("absent   away", self.text())
        self.assertNotIn("1-6", self.text())            # attached, and nobody's
        self.assertEqual(sorted(self.asked), ["node-1-12", "node-1-15", "node-1-9"])      # each once

    def test_all_well_and_quiet_says_nothing(self):
        self.assertEqual(self.run_check({}, quiet=True), 0)
        self.assertEqual(self.said, [])

    def test_one_dead_is_told_and_left_alone(self):
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, quiet=True), 1)
        self.assertEqual(self.said, ["DEAD     1-9 1209:c0ca board, board-0: Broken pipe"])
        self.assertEqual(self.was_reset, [])

    def test_a_reset_that_works_on_that_one_alone(self):
        moved = [device("1-9", "AAAA111122223333", node="new")] + BUS[1:]
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, reset="works", after=moved), 0)
        self.assertEqual(self.was_reset, ["node-1-9"])
        self.assertIn("RESET    1-9 1209:c0ca board, board-0: answers again", self.text())
        self.assertIn("new", self.asked)                # by its number after the reset

    def test_a_reset_that_does_not_help(self):
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, reset="works"), 1)
        self.assertIn("still dead after a reset (Broken pipe)", self.text())

    def test_gone_after_a_reset(self):
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, reset="works", after=BUS[1:]), 1)
        self.assertIn("gone from the bus", self.text())

    def test_cannot_be_reset(self):
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, reset=OSError(5, "Input/output error")), 1)
        self.assertIn("cannot be reset: Input/output error", self.text())
        self.assertEqual(self.run_check({"node-1-9": "Broken pipe"}, reset=usb_health.NotAllowed()), 1)
        self.assertIn("cannot be reset: not allowed", self.text())

    def test_not_allowed_to_ask_is_not_dead_and_not_well(self):
        self.assertEqual(self.run_check({"node-1-15": usb_health.NotAllowed}, reset="works", quiet=True), 1)
        self.assertEqual(self.said, ["UNKNOWN  1-15 1a86:7523 ch340: not allowed to ask it"])
        self.assertEqual(self.was_reset, [])

    def test_a_short_serial_is_the_same_probe(self):
        self.assertTrue(usb_health.same_serial("cccc7777", "CCCC7777FF00FF00"))
        self.assertFalse(usb_health.same_serial("", "CCCC7777"))
        self.assertFalse(usb_health.same_serial("CCCC7778", "CCCC7777FF00FF00"))

    def test_no_such_node(self):
        self.assertIn("cannot open", usb_health.ask("/dev/bus/usb/999/999"))

    def test_the_labs_own_tables_can_be_read(self):
        self.assertGreater(len(usb_health.registered()), 10)


if __name__ == "__main__":
    unittest.main()
