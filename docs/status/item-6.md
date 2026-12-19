# Item 6 — ~~Major GC constant unexplained — LARGELY FIXED 2026-08-06, 2.6-3.2x~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 6](../current-status.md#item-6).


~~**Major GC constant unexplained**~~ — **LARGELY FIXED 2026-08-06, 2.6-3.2x.**
At 36k live objects, from three changes: an `imul` in `push()` (bug 29),
hoisting `push()`'s loop-invariant statics, and replacing sliding compaction
with **evacuation**, which removes the O(n log n) address sort entirely.

| board | before | after |
|---|---:|---:|
| EP4CGX150 SDR 100 MHz | 2214.9 ms | **859.1 ms** |
| CYC5000 SDR 80 MHz | — | **846.4 ms** |
| XC7A100T DDR3 100 MHz | 2214.9 ms | **689.8 ms** * |

\* the only figure still measured with `GC_SORT_TRACE`/`GC_MARK_TRACE` on,
so it is ~6 ms pessimistic; not re-run since item 25 turned them off.
The CYC5000 beating the EP4CGX150 on a slower clock is the latency-bound
behaviour showing through. `GcPauseTest`'s explicit `GC.gc()` went
161 -> 12.4 ms. Minor GC unchanged (1344 / 1315 ns/handle).
Detail: [gc/major-gc-evacuation.md](../gc/major-gc-evacuation.md).

**Mark is now ~64% of what remains.** The one lever left is inlining `push`
into `mark`'s two loops to save its ~142-cycle call — worth ~102 ms of a
542 ms mark, against duplicating GC logic in the most safety-critical loop
in the collector. Not obviously worth it.
