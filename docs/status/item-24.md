# Item 24 — ~~The evacuation trade is untested at larger object sizes~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 24](../current-status.md#item-24).


~~**The evacuation trade is untested at larger object sizes**~~ —
**MEASURED 2026-08-06, and the obvious fix was wrong.** `GcObjSizeTest`
holds handles fixed at 12024 and varies payload size: mark stays flat at
99.4 ms and copy is linear in live words at **0.673 µs/word**, so the
predicted ~38-word crossover measured at ~43 (XC7A100T) / ~40 (EP4CGX150) —
the one prediction all day that held.

**The size threshold that followed from it made every large-object row
325 ms worse and was reverted.** Sliding copies exactly as much as
evacuating under churn (1624.4 ms vs 1624.1 at 200 words), so it is strictly
worse by the whole sort. The crossover only exists in the *steady state*,
where a stable live set leaves objects already in position
(`GcMajorPauseTest`: slide copy 10 ms vs evacuation's 86). Deciding needs to
know how far objects are from their slide destination, which is not
derivable from live size and handle count. Left always-evacuate, both
regimes recorded in `chooseEvacDest`'s contract.

**So evacuation is not a strict improvement**: much better under churn,
worse for large objects in the steady state. An application benchmark
(item 11) is what would say which regime real code sits in.

**Validated on a third memory system (CYC5000, Cyclone V SDR, 80 MHz,
2026-08-07)**, which is the one board whose *clock* differs and whose 8 MB
heap forces the sort-and-slide fallback deliberately rather than by
accident. Major pause **846.4 ms** at 36k live (against 859.1 on the
100 MHz EP4CGX150 — slower clock, faster collection, consistent with the
pause being latency-bound). `GcObjSizeTest`: evacuation at 2/10/40 words,
**fallback engaging at 100 words** (`sort_ms` 299.4), and the 200-word case
cleanly refused as too large for the heap. `corrupt 0`, `OBJSIZE OK`.
`GcPauseTest`: minor worst **9.292 ms**, sweep 1315 ns/handle, MAJOR OK,
retained 64/64, born-bad 0.

Note `GcObjSizeTest`'s `passes` column reads 0 regardless now — it is under
`GC_SORT_TRACE`, which item 25 switched off. Read `sort_ms` to tell which
strategy ran.

**Since 2026-12-09 ([item 150](../current-status.md#item-150)):** the timings above are hardware measurements from 2026-08-06/07 and are not re-executed. CI runs `GcObjSizeTest`'s integrity check in JopSim at 32 MB and needs `OBJSIZE OK 5 rows`; its millisecond columns there are JopSim's model, not a board's. At JopSim's 1 MB the out-of-memory rows leave a bad handle (`OBJSIZE FAIL`), not yet seen on the RTL: [item 202](../current-status.md#item-202).
