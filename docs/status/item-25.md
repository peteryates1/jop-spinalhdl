# Item 25 — ~~Two loose ends from the GC work — DONE 2026-08-06~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 25](../current-status.md#item-25).


~~**Two loose ends from the GC work**~~ — **DONE 2026-08-06.**
`GC_SORT_TRACE` and `GC_MARK_TRACE` now default `false`; having them on cost
6.4 ms of the 865.6 ms pause, which matches the estimate made when they were
added. `prepareCompact` is now documented as **deliberately frozen** rather
than merely untouched — it is the last caller of `sortListByAddress`, still
slides to `heapStart`, and was not converted because the incremental
collector is unexercised (item 2) and evacuation needs its destination
reserved before the walk starts, which does not obviously survive being cut
into `COMPACT_STEP` pieces. Its comment warns that the pause figures in
`major-gc-evacuation.md` do not apply to that path.
