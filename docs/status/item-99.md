# Item 99 — ~~`JopDebugProtocolSim` NPEs during elaboration~~ — FIXED 2026-08-30

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 99](../current-status.md#item-99).


Fails in about 2 s, before any simulation starts:

```
java.lang.NullPointerException: Cannot invoke "spinal.core.Vec.apply(int)"
because the return value of "jop.system.JopCluster.gcRootRamAddr()" is null
    at jop.system.JopCluster.$anonfun$debugCtrl$2(JopCluster.scala:319)
```

An elaboration-time fault, so it is a configuration/wiring problem rather than
a functional one: the debug controller reaches for a GC root RAM address that
this configuration never built.

## Gotcha — a cold agent is only cold if the PATH is cold too

The same walkthrough concluded "no Quartus, no Vivado on this machine" and
chose the Colorlight i5 on that basis. Both vendor tools ARE installed
(`/opt/altera`, `/opt/xilinx`); they are simply not on the default `PATH`,
and the board Makefiles supply absolute paths. The conclusion happened to be
defensible — the i5 is the only board needing no vendor tools — but it was
reached from a false premise, and a newcomer would draw the same wrong
conclusion about what this machine can build.

Separately: a subagent gets none of `.claude/settings.local.json`, which is
gitignored and therefore absent from a fresh clone. So the cold agent had a
narrower permission set than the session that spawned it, and hardware
programming was refused for that reason rather than for anything in the docs.
