#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
"""`jop run` against a stand-in for a board (status item 223), on a pseudo-terminal.

    check-platform-run.py <platform folder> <image.jop>

The stand-in is JOP's boot loader as the microcode has it: 0xAA twice a second until
0x55, then the image's words, top byte first, their XOR sent back, and on a 0x00 the
program runs. It checks every byte it is sent, and misbehaves on purpose:

  a program     arrives whole, after a reset, and its output comes through
  damaged once  the first copy's sum is wrong: it must be sent again
  always        three times, then an error that says so
  silent        no ready byte: an error that names the port and the speed
  held          the port is open elsewhere: refused, for each would get half
  stalled       it stops reading in the middle: an error, and not a wait for ever
  paused        the computer stops for a moment in the middle. What comes after is no
                faster than the line: some USB bridges drop what they cannot hold

What it cannot show is a real port: the speed, the break, the USB bridge. Those were
measured on boards, and are in docs/status/item-223.md.

PROVED RED 2026-12-26 with Board.java sending each word's low byte first ("word 0 is
..."), and with its resend left out ("damaged once"). The first of them hung, for the
stand-in had stopped reading: `stalled` is that case, and Board's writes have a limit.
PROVED RED 2026-12-29 with Board.java as it was, counting its time from the start: 29,889
bytes ahead of the line after the pause.
"""
import os
import pty
import select
import signal
import subprocess
import sys
import threading
import time
import tty

SAID = b"JOP start\r\nHello from the stand-in\r\n\nJVM exit!"


def words(path):
    out = []
    for line in open(path):
        for token in line.split("//")[0].replace(",", " ").split():
            out.append(int(token) & 0xFFFFFFFF)
    assert out[0] == len(out), f"{path} is not an image"
    return out


class StandIn(threading.Thread):
    BYTES_PER_SECOND = 2000000 / 10

    def __init__(self, fd, image, damage=0, silent=False, stall=None, pause=None):
        super().__init__(daemon=True)
        self.fd, self.image, self.damage, self.silent, self.stall = fd, image, damage, silent, stall
        self.notes = []
        self.got = bytearray()
        self.over = False
        self.pause = pause
        self.sender = None
        # A bridge's buffer, emptied at the line's speed: the most it had to hold.
        self.held, self.since, self.most = 0.0, time.monotonic(), 0.0

    def stop_sender(self):
        """As a busy computer does; it goes on 0.2 s later."""
        self.pause = None
        os.kill(self.sender, signal.SIGSTOP)
        threading.Timer(0.2, os.kill, (self.sender, signal.SIGCONT)).start()

    def wait(self, seconds):
        """What has come within this time, or nothing."""
        if self.over:
            raise EOFError
        if select.select([self.fd], [], [], seconds)[0]:
            try:
                came = os.read(self.fd, 4096)
                now = time.monotonic()
                self.held = max(0.0, self.held - (now - self.since) * self.BYTES_PER_SECOND) + len(came)
                self.since, self.most = now, max(self.most, self.held)
                self.got += came
            except OSError:
                time.sleep(0.01)        # nobody has the other end open

    def run(self):
        try:
            self.boot()
        except EOFError:
            return

    def boot(self):
        while self.silent:
            self.wait(1)
        # The reset: a zero, and an R. (A pseudo-terminal has no speed to break.)
        while b"\x00R" not in self.got:
            self.wait(0.2)
        self.notes.append("reset")
        self.got.clear()
        while True:
            while b"\x55" not in self.got:
                os.write(self.fd, b"\xaa")
                self.wait(0.5)
            del self.got[:self.got.index(b"\x55") + 1]
            total = 0
            for i, want in enumerate(self.image):
                if i == self.pause:
                    self.stop_sender()
                if i == self.stall:
                    self.notes.append("stalled")
                    return
                while len(self.got) < 4:
                    self.wait(5)
                word = int.from_bytes(self.got[:4], "big")
                del self.got[:4]
                if word != want:
                    self.notes.append(f"word {i} is {word:08x}, not {want:08x}")
                    return
                total ^= word
            if self.damage:
                self.damage -= 1
                total ^= 1
            os.write(self.fd, total.to_bytes(4, "big"))
            while not self.got:
                self.wait(5)
            answer = self.got.pop(0)
            if answer == 0:
                break
            self.notes.append("sent again")
        self.notes.append("started")
        os.write(self.fd, SAID)


def run(platform, image_path, *extra, held=False, **how):
    ours, theirs = pty.openpty()
    tty.setraw(theirs)
    port = os.ttyname(theirs)
    if not held:
        os.close(theirs)
    board = StandIn(ours, words(image_path), **how)
    p = subprocess.Popen([os.path.join(platform, "jop"), "run", image_path, "--port", port, *extra],
                         stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    board.sender = p.pid
    board.start()
    try:
        out, err = p.communicate(timeout=90)
    finally:
        p.kill()
    board.over = True
    board.join(10)
    if how.get("pause"):
        board.notes.append(round(board.most))
    return p.returncode, out, err.decode(errors="replace"), board.notes


def main():
    platform, image = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
    failed = []

    def check(what, ok, seen):
        print(f"  {'ok  ' if ok else 'FAIL'} {what}" + ("" if ok else f": {seen}"))
        if not ok:
            failed.append(what)

    rc, out, err, notes = run(platform, image, "--timeout", "20")
    check("a program arrives whole, after a reset, and is started", rc == 0 and notes == ["reset", "started"], (rc, err, notes))
    check("its output comes through, to its end", SAID in out, out)
    rc, out, err, notes = run(platform, image, "--timeout", "20", damage=1)
    check("damaged once: it is sent again", rc == 0 and notes == ["reset", "sent again", "started"] and SAID in out, (rc, err, notes))
    rc, out, err, notes = run(platform, image, damage=9)
    check("always damaged: an error after three", rc == 1 and "damaged 3 times" in err and notes.count("sent again") == 3, (rc, err, notes))
    rc, out, err, notes = run(platform, image, silent=True)
    check("no JOP there: an error, with the port and its speed", rc == 1 and "no JOP answers on /dev/pts/" in err and "baud" in err, (rc, err))
    rc, out, err, notes = run(platform, image, held=True)
    check("a port another process has open: refused, naming it", rc == 1 and f"in use by process {os.getpid()}" in err and not notes, (rc, err))
    rc, out, err, notes = run(platform, image, stall=100)
    check("a port that stalls: an error, not a wait for ever", rc == 1 and "takes no more data" in err and notes == ["reset", "stalled"], (rc, err, notes))
    rc, out, err, notes = run(platform, image, "--timeout", "20", pause=2000)
    check("a pause of the computer's is not caught up with", rc == 0 and notes[:-1] == ["reset", "started"] and notes[-1] <= 2048,
          f"{notes[-1]} bytes ahead of the line, {(rc, err, notes)}")
    if failed:
        sys.exit(f"FAIL: jop run, {len(failed)} of 8")
    print("PASS: jop run speaks the boot loader's protocol")


main()
