# Item 14 — ~~Stack cache SDRAM integration — 3-bank rotation verified in BRAM, needs per-core regions~~ — CLOSED 2026-10-13: done, as item 133

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 14](../current-status.md#item-14).


> **CLOSED 2026-10-13, by the docs review that found this line stale.** The
> work it asked for landed under [item 133](../current-status.md#item-133): per-core spill regions
> (`spillBaseAddr`, `stackRegionWordsPerCore`), the region bounded and its
> overflow wired to `EXC_SPOV` (2026-09-15), the cache flushed on a GC halt so
> SMP and deep stacks coexist (2026-09-16), and hardware passes on external
> memory: `DoAll` 68/68, `DeepAll` and `ThreadAll` on the Wukong's DDR3
> (2026-10-02) and SDR (2026-10-03, [item 162](../current-status.md#item-162)). Nothing open
> remains under this number. Turning it on for `ep4cgx150DbFull` is
> [item 67](../current-status.md#item-67), and timing margin is [item 163](../current-status.md#item-163).

**Stack cache SDRAM integration** — pre-existing; 3-bank rotation verified
in BRAM simulation, needs per-core stack regions on SDRAM.
