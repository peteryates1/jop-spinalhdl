# Item 143 — ~~`setsid` + process-group kill leaks the child holding the serial port~~ — CLOSED 2026-12-09: a session runner that stops the whole session

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 143](../current-status.md#item-143).


**Raised 2026-09-04.** Board tests run the downloader as

```
setsid make download ... &        # then: kill -TERM -$!
```

`setsid` puts the child in its OWN session and process group, so `kill -$!`
signals the group the *make* is in, not the group `download.py` ended up in.
The python survives.

**What that costs.** Three `download.py` processes were found still running
**7h54m** after their board test finished, each holding a serial port open. The
next download on the Wukong failed with

```
serial.serialutil.SerialException: device reports readiness to read but
returned no data (device disconnected or multiple access on port?)
```

which reads exactly like a dead board or the stalled CH340 of item 108 — the
same symptom, an entirely different cause. Nothing in the flow notices, because
the leaked process is not a child of anything the shell still knows about.

**How to kill it properly:** match the actual process, not the group —

```
p=$(ps -eo pid,args | awk '/[d]ownload\.py/ {print $1}'); [ -n "$p" ] && kill -9 $p
```

The bracket in `[d]ownload` keeps the `awk` from matching itself, which is the
same self-match trap as `pgrep -f`.

**Worth doing:** the board Makefiles' `download` target could take a timeout, or
the console flow could refuse to start when the port is already held and say by
what. A leaked holder that presents as broken hardware is expensive to diagnose
twice.

**Closed 2026-12-09** (agent, then merged).

- **Why it leaked, and why it sometimes did not.** No script contains
  `setsid`; the line was typed by hand. Under job control (`set -m`) `$!`
  leads its own process group, so setsid(1) forks, the parent exits at once,
  and `kill -TERM -$!` fails with ESRCH while the downloader runs on. Without
  job control the same line works -- which is why it looked fine.
- **The fix.** `fpga/scripts/run_session.py` starts a command with
  `start_new_session=True` -- its PID is its session and group -- and stops
  every process in that session (TERM, then KILL): `for N -- cmd` (bounded
  foreground), `start --pidfile F -- cmd` and `stop --pidfile F`.
  `hw_verify.run_app` uses it (`subprocess.run`'s timeout killed only its
  direct child) and refuses a run that leaves processes behind. `console.mk`
  documents it.
- **Proved red** with a dummy downloader that holds a file and starts a
  helper, through a real `make`: the item's line under `set -m` leaves it
  running (the control); on HEAD there was no tool; a scratch `stop` that
  signalled only the PID left the helper alive; the old `run_app` let the
  helper outlive the run; a hand-written `setsid make download &` in
  `console.mk` was caught.
- **Not done:** the item's other idea, `download.py` naming a port's holder --
  it already opens with `exclusive=True`.

- **On the board:** `hw_verify` ran the CYC5000's DoAll through the new runner
  at fde3424c -- 68/68, timing MET, nothing left holding the port.

Guard: `.github/scripts/check-console-session.sh` (in `make check-build`) and
`test_a_timed_out_download_leaves_nothing_running` in
`fpga/scripts/test_hw_verify.py`.
