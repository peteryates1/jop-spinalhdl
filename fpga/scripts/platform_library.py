#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Puts aside what a platform's library is not to have (status item 245).

    platform_library.py <absent.tsv> <aside> <folder>...

absent.tsv is jop.generate.PlatformLibrary's: a class, or a package with a point at its
end, and the device it is for. Each folder has classes, or sources; what is absent is
moved into <aside>, and nothing is deleted. A line that no folder has anything of is an
error: a driver has another name now, and would be handed out for want of a device.
"""
import os
import sys

table, aside, *folders = sys.argv[1:]
# The repository's own tests, which are beside the libraries' sources.
for n, folder in enumerate(folders):
    if os.path.isdir(os.path.join(folder, "test")):
        os.makedirs(os.path.join(aside, str(n)), exist_ok=True)
        os.rename(os.path.join(folder, "test"), os.path.join(aside, str(n), "test"))
for line in open(table):
    name = line.split("\t")[0]
    path = name.replace(".", "/")
    moved = 0
    for n, folder in enumerate(folders):
        at = os.path.join(folder, os.path.dirname(path))
        if not os.path.isdir(at):
            continue
        for f in sorted(os.listdir(at)):
            stem = f.split(".")[0].split("$")[0]
            if name.endswith(".") and os.path.isfile(os.path.join(at, f)) or stem == os.path.basename(path) and "." in f:
                to = os.path.join(aside, str(n), os.path.dirname(path))
                os.makedirs(to, exist_ok=True)
                os.rename(os.path.join(at, f), os.path.join(to, f))
                moved += 1
    # One of a package that has gone already is no mistake.
    if not moved and not any(os.path.exists(os.path.join(aside, str(n), os.path.dirname(path))) for n in range(len(folders))):
        sys.exit(f"platform_library: the library has no {name}, which {table} leaves out")
