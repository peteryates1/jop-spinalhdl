#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""The RTL in the place of JopSim, for `jop debug`: JOP_SIMULATOR names this script.

    rtl-simulator.py <image> <port of jop debug>

It asks the jop.system.JopDebugSim that listens on $JOP_RTL_PORT to run the image, on the
design that $JOP_RTL_DESIGN describes ("cores=2 stackcache=8192"), and prints what the
program does.
"""
import os
import socket
import sys

with socket.create_connection(("127.0.0.1", int(os.environ["JOP_RTL_PORT"]))) as s:
    s.sendall(" ".join(sys.argv[1:3] + os.environ.get("JOP_RTL_DESIGN", "").split()).encode() + b"\n")
    while True:
        b = s.recv(4096)
        if not b:
            break
        sys.stdout.buffer.write(b)
        sys.stdout.flush()
