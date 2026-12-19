# ~~Item 157~~ — the stop-the-world leak detector is incremented by nothing, and every SMP GC round prints its zero as evidence — **FIXED 2026-09-14, in hardware**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 157](../current-status.md#item-157).


**Found 2026-09-11** while acting on [item 132](../current-status.md#item-132), which names this
instrumentation as *"the place to look first"* for the second consequence it
describes. There is nothing there to look at.

`GC.java` reads the counter at both ends of the halt window:

```java
Native.wr(1, Const.IO_GC_HALT);
int mtAtHalt = mutatorTick;           // 2185 -- snapshot INSIDE the halt window
...
int mtDelta = mutatorTick - mtAtHalt; // 2237 -- "Did anything run while the
if (mtDelta > haltDeltaMax)           //         world was supposed to be stopped?"
    haltDeltaMax = mtDelta;
```

**`mutatorTick` is assigned by nothing, anywhere in the tree.** Those three
lines — the declaration, and the two reads above — are its only occurrences in
`java/`. `mtDelta` is therefore always 0, `haltDeltaMax` is always 0, and the
field's own comment, *"Largest mutator advance seen across a stop-the-world.
Must stay 0"*, is satisfied by construction rather than by observation.

**And the zero is published as a result.** `SmpGcTest.java:650` prints it every
round:

```java
JVMHelp.wr(" haltLeak "); wrInt(GC.haltDeltaMax);
```

So every SMP GC soak this project has run — including the core-count validation
runs at 1/4/8/12 on the EP4CGX150 and 4/6/8 on Wukong DDR3 — has emitted
`haltLeak 0` on every line. That reads as "no mutator advanced during
stop-the-world", and it is a statement the code cannot make.

This is [item 111](../current-status.md#item-111)'s class exactly — a check that cannot fail — with
the aggravating detail that this one is *printed*, so it does not merely fail
silently, it actively reassures. It is also why item 132's second consequence
has never been looked at: the instrument for it appeared to be reporting clean.

**CORRECTION — it was left inert DELIBERATELY, and this item first said
otherwise.** [Item 1's journal](item-1.md) records the decision and the
reason:

> Every attempt to instrument core 1's hot loop made the failure arrive
> *sooner* — adding a `GC.mutatorTick` bump to the publisher took it from
> "fails in round 1" to "dies before round 0 finishes". […] The runtime-side
> half is committed and inert […] Nothing bumps `mutatorTick` by default, so it
> costs one static read per minor GC and shifts nothing. Wire it up from a
> mutator only if hardware measurement becomes worthwhile again.

So the software counter was tried, measurably perturbed the thing it was
measuring, and was parked on purpose. That is a sound call, and this item was
wrong to imply an oversight. **What was actually wrong is narrower and still
real: `SmpGcTest` prints the resulting constant every round as `haltLeak`.** An
inert field is a parked tool; an inert field published each round as a number is
an all-clear nobody earned.

Item 1 also names the right answer, which is the one taken here — *"measure the
halt in SIMULATION, not on hardware […] the check is simply: while any core
asserts `gcHaltReg`, does another core's `pc` advance?"* Doing it in **hardware**
is the same measurement with the same zero perturbation, and it works on the
boards as well as in a sim.

---

**FIXED 2026-09-14.** `mutatorTick` is deleted. `haltDeltaMax` now comes from
`IO_GC_MUTATOR`, a hardware counter of cycles on which a gcHalt was in force and
some core was neither the requester nor halted.

Guard: `CmpSyncFormal` (2 properties) + `SysFormal` (3 properties).

The chain is proven in three places, because the failure being fixed is
precisely a value nothing could move:

| what | where | red-proved by |
|---|---|---|
| the signal asserts in the scenario that matters | `CmpSyncFormal` | tying `haltViolated` to `False` — the property failed, its control passed |
| the counter counts, and only then | `SysFormal` ×2 | disabling the counter enable — "advances" failed, "does not advance" passed |
| the count is readable on `IO_GC_MUTATOR` | `SysFormal` | — (asserts the read mux, independent of counting) |

`CmpSync`/`Ihlu` compute the condition, since they already derive every core's
`halted`; `Sys` counts it and exposes it on the free READ direction of `IO_WD`,
the same trick `IO_ROOT_DATA` uses on `IO_GC_HALT`. Free-running and saturating,
read as a difference either side of the halt window — the same shape the dead
field had, so the collector's two read sites did not move, only what they read.

**Timing: the signal had to be registered.** Combinationally it fans out from
`nextState` through every core's `halted`, OR-reduces, and lands on `cpuCnt`
counter enables — a cluster-wide path that cost the 8-core EP4CGX150 its
timing. Measured, Slow 1200mV 100C:

| | slack | verdict |
|---|---:|---|
| before this item (mirrored card table) | +0.346 | MET |
| `haltViolated` combinational | **−0.790** | **VIOLATED** |
| `haltViolated` registered | **+0.167** | MET |

A cycle of latency is free here: the value is read as a difference across a
window thousands of cycles long, so a uniform shift is invisible and only the
first and last cycle of a window can differ, by one. The formal property was
tightened to assert on the *past* condition — written on the present one it
passes anyway, because LOCKED persists and the register catches up inside the
BMC depth, which is passing for the wrong reason.

Margin is thinner than before (+0.167 vs +0.346). If it needs recovering, the
obvious lever is one counter in `JopCluster` broadcast to every `Sys` instead of
`cpuCnt` separate 32-bit adders counting the same global signal.

**ON HARDWARE IT STILL READS ZERO — and that is now a measurement.** 8-core
EP4CGX150, `SmpGcTest`: `SMPGC OK`, `haltLeak 0` on every round. The difference
from before is that 0 is now capable of being something else.

It is also the expected answer for *this* workload, which is worth stating so
the zero is not read as a proof of the STW invariant. `SmpGcTest` contains no
`synchronized` of its own; the only lock in play is the allocator's global
`mutex`, and `minorGc` is reached only from `allocGen` — **with that mutex
held, by the collector**. So every other core is either blocked on it
(`lockWait` → halted) or owns nothing (→ halted), and there is no exempt owner
to run. Provoking a non-zero needs a core holding a *different* lock across a
GC, which is exactly the test vehicle [item 158](../current-status.md#item-158) needs anyway.
