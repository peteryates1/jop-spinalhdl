#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""What does a serial console do to a known stream? (status item 210)

Runs against java/apps/Small/src/test/UartStream.java, already downloaded and
waiting ("US ready"): sends 'G', captures until "US DONE", and regenerates
every line from its sequence number, so each error is named -- a byte DROPPED,
one INSERTED, one CHANGED -- and a line that never arrived is counted LOST.

Usage: uart_stream_check.py PORT BAUD [--timeout S] [--save FILE]
       uart_stream_check.py --from CAPTURE   (analyse a saved capture)
"""
import argparse
import difflib
import re
import sys
import time

import serial

PATTERN = 64


def expected(seq):
    body = "U%06d " % seq + "".join(chr(32 + (seq % 95 + k) % 95) for k in range(PATTERN)) + " "
    return body + "%04x" % (sum(map(ord, body)) & 0xFFFF)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("port", nargs="?")
    ap.add_argument("baud", type=int, nargs="?")
    ap.add_argument("--from", dest="src")
    ap.add_argument("--timeout", type=float, default=60)
    ap.add_argument("--save")
    a = ap.parse_args()

    if a.src:
        buf, secs, a.port, a.baud = open(a.src, "rb").read(), 0.0, a.src, 0
    else:
        ser = serial.Serial(a.port, a.baud, timeout=0.2)
        ser.reset_input_buffer()
        ser.write(b"G")
        buf = bytearray()
        t0 = time.time()
        while time.time() - t0 < a.timeout:
            buf += ser.read(65536)
            i = buf.find(b"US DONE")
            if i >= 0 and b"\n" in buf[i:]:
                break
        secs = time.time() - t0
        ser.close()
    if a.save:
        open(a.save, "wb").write(buf)

    text = buf.decode("latin-1")
    m = re.search(r"US DONE n=(\d+)", text)
    if not m:
        print(f"FAIL: no 'US DONE' after {secs:.1f} s ({len(buf)} bytes)")
        sys.exit(1)
    n = int(m.group(1))
    # The stream starts after the banner, when the capture holds it (a saved
    # JopSim run does; a live capture starts at 'G').
    start = text.find("US ready\n")
    lines = text[start + 9 if 0 <= start < m.start() else 0:m.start()].split("\n")

    seen = set()
    ok = bad = 0
    dropped = inserted = changed = 0
    samples = []
    prev = -1
    for ln in lines:
        if not ln:
            continue
        s = re.match(r"U(\d{6}) ", ln)
        seq = int(s.group(1)) if s else prev + 1
        if seq >= n or seq < 0:
            seq = prev + 1
        want = expected(seq)
        if ln == want:
            ok += 1
            seen.add(seq)
            prev = seq
            continue
        bad += 1
        seen.add(seq)
        prev = seq
        for op, i1, i2, j1, j2 in difflib.SequenceMatcher(None, want, ln, autojunk=False).get_opcodes():
            if op == "delete":
                dropped += i2 - i1
            elif op == "insert":
                inserted += j2 - j1
            elif op == "replace":
                changed += min(i2 - i1, j2 - j1)
                dropped += max(0, (i2 - i1) - (j2 - j1))
                inserted += max(0, (j2 - j1) - (i2 - i1))
        if len(samples) < 8:
            samples.append((seq, want, ln))
    lost = n - len(seen)
    sent = n * (len(expected(0)) + 1)
    errs = dropped + inserted + changed
    rate = f" ({len(buf) / secs / 1000:.0f} kB/s)" if secs > 0 else ""
    print(f"{a.port} @ {a.baud}: {len(buf)} bytes in {secs:.1f} s{rate}")
    print(f"lines: {n} sent, {ok} exact, {bad} damaged, {lost} lost")
    print(f"bytes: {sent} sent; {dropped} dropped, {inserted} inserted, {changed} changed"
          f" -- {errs / sent * 1e6:.1f} per million")
    for seq, want, got in samples:
        print(f"  #{seq}\n    want {want!r}\n    got  {got!r}")
    sys.exit(0 if errs == 0 and lost == 0 else 2)


if __name__ == "__main__":
    main()
