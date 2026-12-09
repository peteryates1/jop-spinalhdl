#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""
Run a console command (a download, a monitor) in a session of its own, and
stop ALL of it: the command, and everything it started.

  run_session.py for <seconds> [--log FILE] -- <cmd...>
      Run <cmd> in the foreground for at most <seconds>. Then stop its whole
      session. Exit status: <cmd>'s own if it ended first. 0 if the time limit
      stopped it, because `download.py -e` monitors until killed, so that is
      how a console run normally ends. 1 if anything survived the stop.

  run_session.py start --pidfile FILE [--log FILE] -- <cmd...>
      Start <cmd> in a new session and return at once. FILE gets the session
      id, which is also the command's PID and process group.

  run_session.py stop --pidfile FILE [--grace SECONDS]
      Stop every process in that session: SIGTERM, then SIGKILL after the
      grace period. Exit 1, naming them, if any survive.

WHY (status item 143). Board tests ran the downloader as

    setsid make download ... &      # then, later: kill -TERM -$!

and `download.py` outlived the kill. Three were found 7h54m later, each
holding a serial port. The next download on that port failed in a way that
reads exactly like a dead board.

`$!` is the PID of the `setsid` the shell started. Under job control (an
interactive shell, or `set -m`) that process leads its own process group, so
setsid(2) refuses it and setsid(1) FORKS: the child takes the new session,
and the parent, `$!`, exits at once. `kill -TERM -$!` then names a group that
no longer exists (ESRCH). Nothing receives the signal, and make and the
downloader keep running. Without job control the same line happens to work,
which is why it looked fine whenever it was tried.

Here the session is made by Popen(start_new_session=True). The child calls
setsid() itself before exec, so its PID is the session and group id, with no
fork to lose it. `stop` finds the members by session id in /proc, so it also
reaches a process that changed its process group inside the session.

`.github/scripts/check-console-session.sh` proves both halves on a dummy
downloader, with no hardware. The item's line leaves the dummy running. This
tool leaves nothing.
"""

import argparse
import os
import signal
import subprocess
import sys
import time


def session_members(sid):
    """PIDs whose session or process group is `sid`, zombies excluded."""
    out = []
    for name in os.listdir("/proc"):
        if not name.isdigit():
            continue
        try:
            with open(f"/proc/{name}/stat") as f:
                stat = f.read()
        except OSError:
            continue
        # comm, in parentheses, may itself contain spaces or ')'
        fields = stat[stat.rindex(")") + 2:].split()
        state, pgrp, session = fields[0], int(fields[2]), int(fields[3])
        if state != "Z" and (session == sid or pgrp == sid):
            out.append(int(name))
    return out


def _signal_all(sid, sig):
    try:
        os.killpg(sid, sig)
    except (ProcessLookupError, PermissionError):
        pass
    for pid in session_members(sid):
        try:
            os.kill(pid, sig)
        except (ProcessLookupError, PermissionError):
            pass


def _wait_gone(sid, seconds, reap=None):
    deadline = time.time() + seconds
    while True:
        if reap is not None:
            reap.poll()          # our own child: reap it, or it lingers as a zombie
        left = session_members(sid)
        if not left or time.time() >= deadline:
            return left
        time.sleep(0.05)


def stop_session(sid, grace=3.0, reap=None):
    """SIGTERM the session, SIGKILL what is left after `grace` seconds.
    Returns the PIDs still alive afterwards: empty means all of it stopped."""
    if not session_members(sid):
        return []
    _signal_all(sid, signal.SIGTERM)
    if not _wait_gone(sid, grace, reap):
        return []
    _signal_all(sid, signal.SIGKILL)
    return _wait_gone(sid, 2.0, reap)


def _describe(pids):
    out = []
    for pid in pids:
        try:
            with open(f"/proc/{pid}/cmdline", "rb") as f:
                cmd = f.read().replace(b"\0", b" ").decode(errors="replace").strip()
        except OSError:
            cmd = "?"
        out.append(f"{pid} {cmd}")
    return out


def run_bounded(cmd, timeout, cwd=None, grace=3.0):
    """Run `cmd` in its own session for at most `timeout` seconds and return
    (returncode or None if the limit stopped it, stdout+stderr text, survivors).
    The library form of `for`, used by hw_verify.py."""
    proc = subprocess.Popen(cmd, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            start_new_session=True)
    try:
        out, _ = proc.communicate(timeout=timeout)
        rc = proc.returncode
    except subprocess.TimeoutExpired:
        rc = None
        out = b""
    # Stop the WHOLE session even when the command itself ended: what it
    # started may not have.
    survivors = stop_session(proc.pid, grace, reap=proc)
    if rc is None:
        try:
            out, _ = proc.communicate(timeout=5)
        except subprocess.TimeoutExpired:   # a survivor holds the pipe open
            out = b""
    return rc, (out or b"").decode(errors="replace"), survivors


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0],
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="mode", required=True)
    p_for = sub.add_parser("for", help="run in the foreground for at most N seconds")
    p_for.add_argument("seconds", type=float)
    p_for.add_argument("--log")
    p_for.add_argument("--grace", type=float, default=3.0)
    p_for.add_argument("cmd", nargs=argparse.REMAINDER)
    p_start = sub.add_parser("start", help="start in the background")
    p_start.add_argument("--pidfile", required=True)
    p_start.add_argument("--log")
    p_start.add_argument("cmd", nargs=argparse.REMAINDER)
    p_stop = sub.add_parser("stop", help="stop a session started with `start`")
    p_stop.add_argument("--pidfile", required=True)
    p_stop.add_argument("--grace", type=float, default=3.0)
    a = ap.parse_args(argv)

    if a.mode in ("for", "start"):
        cmd = a.cmd[1:] if a.cmd[:1] == ["--"] else a.cmd
        if not cmd:
            ap.error("no command given (put it after --)")
        out = open(a.log, "ab") if a.log else None
        proc = subprocess.Popen(cmd, stdout=out, stderr=subprocess.STDOUT if out else None,
                                stdin=subprocess.DEVNULL, start_new_session=True)
        if a.mode == "start":
            with open(a.pidfile, "w") as f:
                f.write(f"{proc.pid}\n")
            print(f"run_session: started session {proc.pid}: {' '.join(cmd)}", file=sys.stderr)
            return 0
        try:
            rc = proc.wait(timeout=a.seconds)
        except subprocess.TimeoutExpired:
            rc = None
        except KeyboardInterrupt:
            rc = 130
        left = stop_session(proc.pid, a.grace, reap=proc)
        if left:
            print("run_session: still running after SIGKILL:\n  " + "\n  ".join(_describe(left)),
                  file=sys.stderr)
            return 1
        if rc is None:
            print(f"run_session: stopped after {a.seconds:g} s", file=sys.stderr)
            return 0
        return rc

    with open(a.pidfile) as f:
        sid = int(f.read().split()[0])
    left = stop_session(sid, a.grace)
    if left:
        print(f"run_session: session {sid} still running after SIGKILL:\n  " +
              "\n  ".join(_describe(left)), file=sys.stderr)
        return 1
    print(f"run_session: session {sid} stopped", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
