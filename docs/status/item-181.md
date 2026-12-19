# Item 181 — ~~The major, classic and incremental GC never wait for the halt acknowledgement~~ — CLOSED 2026-12-05: fixed in simulation, and an A-E115FB A/B of 0/10 against 11/11

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 181](../current-status.md#item-181).


**Found 2026-12-03** by boundary review B10, and again independently by B16
([item 110](../current-status.md#item-110)). **The absence is verified; the effect is inferred.**

`startCycle` (`GC.java:1443`), `finishCycleNow` (`:1465`) and `gcLocked`
(`:1600`) write `IO_GC_HALT=1` and go straight to `getStackRoots()` →
`scanOtherCoreRoots` and on to mark and compaction. The ONLY spin on
`IO_GC_HALTED` is in `minorGc` (`GC.java:2258`) — item 158's fix covered the
minor path and nothing else. Yet `scanOtherCoreRoots` says at
`GC.java:1937-1940` that it is sound "only because … the collector's spin on
IO_GC_HALTED already waited for every dirty bank". On this path no such spin
exists.

On the RTL side `halted` only means "will stop" (`CmpSync.scala:156-166`,
`Ihlu.scala:410-412`); only `othersHalted` (`IO_GC_HALTED`, read at
`Sys.scala:458`) means stopped, flushed, and every lock owner drained. So,
inferred:

- **With a stack cache** the collector reads a spill region (`GC.java:1945`)
  before that core's flush finishes — 2-4k cycles by item 165's record.
- **Without one** `rootRead` takes the stack-RAM port of a core still running
  toward `sys_gcstop` — item 165's own mechanism, on the path its fix did not
  reach.
- **On Ihlu** (the SMP default) a core that owns a lock is exempt from the
  halt and keeps running through mark and compaction, and a reference it stores
  after mark is lost when the cards are cleared at `GC.java:1657` — item 158's
  shape.

**Who is hit.** Every SMP preset with `hasCardTable` false (the default,
`JopMemoryConfig.scala:42`) runs ONLY these paths. Generational builds reach
them on every fallback from minor to major GC and on `GC.gc()` (JOP's
`System` has no `gc()`; B10 and B16 both wrote `System.gc()`).
`SmpGcTest` avoids major GCs on purpose (`SmpGcTest.java:45-49`), so nothing
has exercised it.

**FIXED IN SIMULATION 2026-12-04; CLOSED 2026-12-05 after a board A/B** (below).

**The test, written first.** `SmpMajorStop` (`java/apps/Small`) keeps core 1
inside `synchronized (lock)` nearly all the time, incrementing a heap field and
counting the increments in a local; core 0 runs six `GC.gc()`.
`JopSmpMajorStopSim` (two cores, BRAM, Ihlu, card table) judges two things:

- **The protocol, in the RTL:** between core 0's halt request rising and the
  acknowledgement (`othersHalted`), core 0 issues no memory WRITE. Waiting is a
  spin on an I/O register; every collector writes its statics or the heap as
  soon as it starts, so a write before the acknowledgement means the collector
  did not wait.
- **The consequence, in the app:** no increment is lost.

**RED on the runtime as it stood:**

| | unfixed | fixed |
|---|---|---|
| collections acknowledged | **0 of 6** -- core 1 owned its lock for the whole of every collection (31k-86k cycles) | 6 of 6 |
| collector writes before the acknowledgement | **1,937** (176-434 per collection) | 0 |
| app | core 0 **crashed** in its report: `ni 010466 ... 255`, then StackOverflowError | `box 14000` = 14,000 increments, `SMPMAJORSTOP OK` |
| longest wait for the world | -- | 2,404 spins |

A first red run gave no verdict at all: after the sixth collection the app
printed nothing for 39M cycles, inside a 1M-iteration wait for the worker.
That wait is now bounded short so a wedged worker reports STALLED. The fixed
collections take ~103k cycles against 31-86k, which is the drain the old code
skipped.

**The fix.** `GC.haltWorld()` writes `IO_GC_HALT=1` and spins on
`IO_GC_HALTED`; `startCycle`, `finishCycleNow`, `gcLocked` and `minorGc` all
halt through it, and nothing else in the runtime writes the halt request. The
wait terminates because the lock manager admits no NEW owner during a halt, so
the exempt set only shrinks (item 158's argument, now in one place). On one
core `IO_GC_HALTED` reads 1 at once (the lock manager's tie-off).

**Regressions, all rebuilt against the fixed runtime:** `JopJvmTestsBramSim`
(single core) 68 of 68; `JopSmpBramSim` PASS; `JopCardMarkSim` PASS;
`JopSmpStackLoopSim` 8 stop-the-worlds, core 1 never executed after the
acknowledgement; and on the stack-cache build (`wukongSdrSmpSim 2`)
`JopSmpStackLoopCacheSim` with `SmpGcTest` -- 16 stop-the-worlds, core 1 never
executed after the acknowledgement, `SMPGC OK`. **The same sim with
`SmpStackLoop` FAILED** -- one pass of five a wrong sum -- and that was
[item 193](../current-status.md#item-193), not this fix: a variant whose eight minor collections
execute exactly HEAD's code failed too; only where the code sits differed.
Item 193's RTL fix (2026-12-04) turns both images green.

**HARDWARE A/B, 2026-12-05: A-E115FB, `ae115fbDdr2Smp 2`** (the EP4CGX150
was unavailable). One bitstream for both arms, which differ only in the
runtime's `GC.java`: the control image is HEAD with `GC.java` from `4f8ca130`
(before the fix), built in a separate clone; the fix image is HEAD.

- **Timing.** The first build missed by 0.210 ns (Slow 100C, from the cores'
  `memCtrl.addrReg` to `LruCacheCore`'s command FIFO; -40C and fast met). Fitter
  seeds 2-5: -0.076, +0.306, +0.037, **+0.410**. Seed 5 was used: every corner
  met, worst hold +0.080 ns. The flow has no seed option; it was run as
  `quartus_fit --seed=5` on the synthesized project. 44,485 LE (39 %).
- **Runs**, interleaved control then fix, 10 rounds, plus one fix run first as a
  sanity check:

| | runs passing | what the app reported |
|---|---|---|
| control (`GC.java` at `4f8ca130`) | **0 of 10** | every run `SMPMAJORSTOP STALLED`: `increments 0 box 968` (969 once), `haltWaitMax 0` |
| fix (HEAD) | **11 of 11** | every run `increments 14000 box 14000 haltWaitMax 3977`, `SMPMAJORSTOP OK` |

Fisher exact p = 1/C(21,10) = 2.8e-6.

The control fails differently from the simulation's lost increments. Core 1
never completes its first 2,000-increment hold: `counted` stays 0 and `box`
stops at 968. So the first major collection, running while core 1 owned the
lock, wedged core 1 mid-hold. The fix's `haltWaitMax` of 3,977 spins is that
same hold being drained before the collector starts. The report is truncated
mid-line in some control runs ("not eve..."); the CH340 drops bytes at 2 Mbaud
on this board (see the A-E115FB notes), and the STALLED verdict appears in all
10.

Evidence (gitignored): `build/item181-hw/runs/{ctl,fix}-N.txt`, and the
seed-1 project in `build/item181-hw/quartus-seed1`.

**Not covered.** 8 cores, and the incremental collector's paths: they share
`haltWorld()`, but no preset that runs them was simulated or run on a board.

Guard: `JopSmpMajorStopSim`, in CI's `card-table-tests` job (it needs a
`java/apps/Small` image, which that job already builds), checking the PASS line
and no `FAIL:`.
