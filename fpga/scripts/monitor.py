#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""UART monitor for JOP FPGA boards.

Usage: ./monitor.py <PORT> <BAUDRATE>
  Press Ctrl+C to exit.

THE PORT AND THE RATE ARE REQUIRED; there are no defaults (status item 126).
This defaulted to /dev/ttyUSB0 at 1000000 while download.py defaulted to
2000000 -- two answers to one question, neither of them the build's, and a
port path that moves on every replug. `make monitor` derives both from the
build: the rate from its summary (fpga/scripts/summary_baud), the port from
its unit's console alias (usb_serial_map --by-id).
"""

import sys

# Required only once the arguments are known to be complete: a missing rate
# is refused even where pyserial is not installed (CI's guard).
try:
    import serial
except ImportError:  # pragma: no cover - reported in main()
    serial = None

USAGE = "Usage: monitor.py <port> <baud_rate>   (`make monitor` derives both from the build)"


def main():
    if len(sys.argv) < 2 or not sys.argv[1]:
        sys.exit("monitor.py: no serial port given.\n" + USAGE)
    port = sys.argv[1]
    if len(sys.argv) < 3 or not sys.argv[2]:
        sys.exit(f"monitor.py: no baud rate given for {port}.\n" + USAGE)
    try:
        baud = int(sys.argv[2])
    except ValueError:
        sys.exit(f"monitor.py: the baud rate '{sys.argv[2]}' is not a number.\n" + USAGE)
    if serial is None:
        sys.exit("monitor.py: pyserial is not installed (python3 -m pip install pyserial)")

    # exclusive=True -- item 143: a non-exclusive open lets a leaked reader
    # share the stream, and the resulting partial reads look like dead
    # hardware rather than a busy port.
    ser = serial.Serial(port, baud, timeout=0.1, exclusive=True)
    ser.dtr = True   # required for RP2040 DirtyJTAG CDC bridge
    print(f"Listening on {ser.port} at {ser.baudrate} baud (Ctrl+C to exit)...")

    try:
        while True:
            data = ser.read(256)
            if data:
                sys.stdout.buffer.write(data)
                sys.stdout.flush()
    except KeyboardInterrupt:
        print("\nDone.")
    finally:
        ser.close()

if __name__ == "__main__":
    main()
