#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""loop_check.py [--baud N] [--kb N] <port> [<port>]: with UartLoopback.bit loaded, what goes out
on a port has to come back on it, and only on it.

First each port by itself, with the others listening: they must stay silent. Then all at once,
each with random bytes of its own. A port is a serial device's path,
which fpga/scripts/usb_serial_map gives. Exit 0 if every byte came back."""
import argparse, random, sys, threading, time
import serial

WINDOW = 512          # at most this many bytes on their way: the bridge has no flow control
PIECE = 128           # not byte by byte: the USB carries about one small packet a millisecond


def loop(port, data, result):
    """Send `data`, never more than WINDOW ahead of what has come back."""
    got, sent, last = bytearray(), 0, time.monotonic()
    while len(got) < len(data) and time.monotonic() - last < 1.0:
        room = min(len(data) - sent, WINDOW - (sent - len(got)))
        if room >= min(PIECE, len(data) - sent) > 0:
            sent += port.write(data[sent:sent + room])
        part = port.read(max(1, port.in_waiting))
        if part:
            got += part
            last = time.monotonic()
    result.append(bytes(got))


def verdict(name, data, got):
    if got == data:
        print(f"ok    {name}: {len(data)} bytes back, all right")
        return True
    at = next((i for i, (a, b) in enumerate(zip(data, got)) if a != b), min(len(data), len(got)))
    print(f"FAIL  {name}: {len(got)} of {len(data)} bytes back, the first wrong or missing one is byte {at}")
    return False


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--baud", type=int, default=2_000_000)
    ap.add_argument("--kb", type=int, default=1024)
    ap.add_argument("ports", nargs="+")
    a = ap.parse_args()
    ports = [serial.Serial(p, a.baud, timeout=0.01, exclusive=True) for p in a.ports]
    time.sleep(0.3)
    for p in ports:
        p.reset_input_buffer()
    good = True
    for k, p in enumerate(ports):
        data, res = random.randbytes(4096), []
        loop(p, data, res)
        good &= verdict(f"{a.ports[k][-4:]} alone, {a.baud} baud", data, res[0])
        for j, other in enumerate(ports):
            if j != k and (stray := other.read(4096)):
                print(f"FAIL  {a.ports[j][-4:]} heard {len(stray)} bytes that were sent on {a.ports[k][-4:]}")
                good = False
    if len(ports) > 1:
        datas = [random.randbytes(a.kb * 1024) for _ in ports]
        results = [[] for _ in ports]
        threads = [threading.Thread(target=loop, args=x) for x in zip(ports, datas, results)]
        start = time.monotonic()
        for t in threads: t.start()
        for t in threads: t.join()
        secs = time.monotonic() - start
        for k in range(len(ports)):
            good &= verdict(f"{a.ports[k][-4:]} with the others", datas[k], results[k][0])
        print(f"      {secs:.1f} s, {len(datas[0]) / secs / 1000:.0f} kB/s each way on each port")
    sys.exit(0 if good else 1)


if __name__ == "__main__":
    main()
