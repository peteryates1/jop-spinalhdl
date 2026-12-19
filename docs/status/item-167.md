# Item 167 — ~~REGRESSION: the A-E115FB's minor-GC copy phase is 13.5 % slower than in August~~ — CLOSED 2026-12-13: two-thirds was the list-walk cycle guard, now cheaper; the rest attributed, not bisected

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 167](../current-status.md#item-167).


> **CLOSED 2026-12-13 -- settled by a control build, as this item asked.**
> `GcPauseTest` on the A-E115FB (`ae115fbDdr2`, 75 MHz, 1 GB), 63 minor
> collections each:
>
> | build | worst pause | copy | sweep ns/handle |
> |---|---|---|---|
> | **August's commit 4a0b4464, rebuilt and run today** | **14.143 ms** | **11.300 ms** | 1,765 |
> | HEAD (d85913e0 + item 3) | 15.268 ms | 13.066 ms | 2,041 |
> | HEAD, young-sweep guard removed (experiment) | 14.112 ms | 11.910 ms | -- |
> | **HEAD, down-counter guards** (b4dd2eb5) | **14.747 ms** | **12.545 ms** | 1,960 |
>
> The control reproduced August's figures to the microsecond (31,170 LE,
> +0.543 ns -- the recorded build), so the rise is real and in what changed,
> not the board or the host. `copyAndSweepYoung` differs from August's in one
> line: the handle-list cycle guard (`++walkN > walkLimit`, `gcListOverrun`)
> added after August, which turns a corrupt list into a diagnosis instead of
> a cluster-wide hang. It cost ~13 cycles a handle, 6,400 handles a
> collection: **1.156 of the 1.766 ms**. Every guard (young sweep, splice,
> compaction, both gray drains) is now ONE down-counter (`--left < 0`, same
> iteration), and the young sweep's counter is also its swept-handle
> statistic: 0.521 ms back. A per-handle check costs ~7 cycles at least;
> unrolling the sweep two handles a pass would buy ~0.3 ms more, not taken.
>
> **The other 0.61 ms (+5.4 %, ~7 cycles a handle) is attributed, not
> bisected**, to the August `LruCacheCore` restructure for MSHRs (measured
> ~6.5 % slower single-core at one MSHR, this board's default) -- the trade
> that took 8-core DRAM from ~1.8x to ~4.3x. The owner chose not to bisect
> for now; a bisect is ~10 Quartus builds, and August's flow builds with
> three fixes to its step order (`make -C java/tools dist/jopa.jar`, `make
> -C asm flash-altera all`, then Const, Verilog, runtime, app, `make
> PROJECT=jop_ddr2 ip build`).
>
> Regression for the guard change: DoAll 68/68 x3 configs, stack-cache
> DeepAll, all six JopSim/RTL differentials, GcTenureDrift, and the card
> table / major-stop / SMP / lock / interrupt / ThreadAll / IhluGc / SpOv
> sims, all PASS.
>
> Guard: the walks are covered by CI's JopSim/RTL differentials and
> `GcTenureDrift`; **no guard on the pause time itself** -- CI has no board,
> and a pause budget in simulation would not model DDR2.

**Found 2026-10-12**, re-measuring `GcPauseTest` on the A-E115FB at HEAD after
the board's month off (the figures are under [item 141](../current-status.md#item-141)'s pause
table): worst pause **14.963 ms** against August's 14.143, the copy phase
**12.825 ms** against 11.300 (+13.5 %), the sweep 2003 ns/handle against 1766.
The other phases got faster: card scan 1.293 ms from 1.931, stack and statics
0.339 from 0.647. The pause repeats to 0.2 % over 63 collections, so the rise
is real, and the total is still inside the 20 ms target.

**Not isolated.** One candidate is the August `LruCacheCore` restructure for
MSHRs, measured ~6.5 % slower single-core at one MSHR, which is this board's
default. Settle it with a control build at the August commit on the same
board, not by reasoning; re-measuring a DDR3 board against its own August
figure would show whether the change follows the L2.
