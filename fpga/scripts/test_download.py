#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-29:
#   against download.py as it was, writes of 4096 bytes timed from the start:
#   test_a_pause_is_not_caught_up_with, test_a_small_buffer_is_enough and
#   test_a_steady_computer_loses_nothing (at 115200 baud).
#   test_it_takes_little_longer_than_the_line_does -- with 20 % over the line's
#   time in place of 2.
"""The program sender's pacing, against a serial bridge that drops what it has no room for.

A Pico 2 W's bridge takes bytes at USB speed and refuses nothing: what its buffer cannot hold is
gone, and the loader in the FPGA then waits for ever for the rest. On the XC7K325T board a fifth of
the loads stuck that way, short of exactly 4096 bytes, which was one write (2026-12-29).

    python3 fpga/scripts/test_download.py
"""

import contextlib
import io
import os
import sys
import unittest
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import download


class Clock:
    """Time that passes only when someone sleeps, and once by itself: a computer that is busy."""

    def __init__(self, pause_at, pause):
        self.now, self.pause_at, self.pause = 0.0, pause_at, pause

    def time(self):
        return self.now

    def sleep(self, seconds):
        self.now += max(0.0, seconds)
        if self.pause and self.now >= self.pause_at:
            self.now, self.pause = self.now + self.pause, 0.0


class Bridge:
    """`room` bytes of buffer, emptied at the line's rate. A write that does not fit is lost."""

    def __init__(self, clock, baudrate, room):
        self.clock, self.baudrate, self.room = clock, baudrate, room
        self.held, self.since, self.sent = 0.0, 0.0, bytearray()

    def write(self, part):
        self.held = max(0.0, self.held - (self.clock.now - self.since) * self.baudrate / 10)
        self.since = self.clock.now
        if self.held + len(part) <= self.room:
            self.held += len(part)
            self.sent += part

    def flush(self):
        pass


class Pacing(unittest.TestCase):
    DATA = bytes(i * 7 & 0xFF for i in range(200000))

    def load(self, baudrate=2000000, room=4096, pause=0.0):
        clock = Clock(pause_at=0.3, pause=pause)
        bridge = Bridge(clock, baudrate, room)
        with mock.patch.object(download.time, "time", clock.time), \
                mock.patch.object(download.time, "monotonic", clock.time), \
                mock.patch.object(download.time, "sleep", clock.sleep), \
                contextlib.redirect_stderr(io.StringIO()):
            download.stream_download(bridge, self.DATA, len(self.DATA) // 4)
        return bridge, clock

    def test_a_steady_computer_loses_nothing(self):
        for baudrate in (115200, 1000000, 2000000):
            bridge, _ = self.load(baudrate)
            self.assertEqual(bytes(bridge.sent), self.DATA, f"at {baudrate}")

    def test_a_pause_is_not_caught_up_with(self):
        bridge, _ = self.load(pause=0.05)
        self.assertEqual(len(self.DATA) - len(bridge.sent), 0, "bytes lost")

    def test_a_small_buffer_is_enough(self):
        bridge, _ = self.load(room=1024, pause=0.05)
        self.assertEqual(len(self.DATA) - len(bridge.sent), 0, "bytes lost")

    def test_it_takes_little_longer_than_the_line_does(self):
        _, clock = self.load()
        line = len(self.DATA) * 10 / 2000000
        self.assertLess(clock.now, 1.05 * line)


if __name__ == "__main__":
    unittest.main()
