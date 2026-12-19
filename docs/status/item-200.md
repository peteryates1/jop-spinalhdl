# Item 200 — ~~the A-E115FB 2-core misses timing on the default seed, and the seed that passes changes with every edit~~ — CLOSED 2026-12-09: the cache registers its requests; every seed meets

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 200](../current-status.md#item-200).


**Filed 2026-12-08** from the hardware run that verified items 192 to 107
([item 192](../current-status.md#item-192)). Item 197 left it as "a seed is still needed for this
preset; a fix for that path is its own question". This is that question.

**One path, every time.** The worst setup path at every failing seed is core
1's `BmbMemoryController.addrReg` (or, at a near seed, `StackStage.a`) into
`LruCacheCore.cmdFifo`. That is a `StreamFifo` the fitter builds in LUT RAM, on
the DDR2 PHY's `clk[0]`, the JOP clock (Slow 1200 mV 100 C).

| date | design | default seed | seed 3 | seed 4 | seed 5 |
|---|---|---|---|---|---|
| item 181 | 256-word stack | -0.210 | -- | -- | passed |
| 2026-12-06 (item 197) | 512 words | -0.105 | +0.550 | -- | +0.140 |
| 2026-12-08 (bd3ea8c2) | 512 words, items 192-107 | -0.159 | -0.291 | **+0.158** | -0.611 |

Seed 5 passed with margin on 12-06 and failed by 0.6 ns two days later. The
changes in between touched nothing on this path. A seed is a sample of the
placement, not a fix: each build of this preset currently needs a sweep, and
the one that passes is luck.

**What the path is.** The address is computed in core 1's memory controller.
It goes through the core-to-cache arbiter combinationally and lands on the LUT
RAM's write port in the same cycle, with core 1's controller placed away from
the cache.

**Candidate fixes:**

- register the cache's command input (one cycle on a miss, which already costs
  many);
- or make the FIFO register its write side;
- or build `cmdFifo` in M9K, which the fitter can place by the cache rather
  than spreading it across LUTs.

Whichever it is, measure what it costs the minor-GC copy phase
([item 167](../current-status.md#item-167) is already a regression there).

**Done when** the default seed meets timing, and seeds 1-5 all do, judged
like the ECP5 boards (item 175: over a seed range, not one). A control build
of the same HEAD without the fix shows the misses. Then DoAll and
`SmpGcTest` on the board.

**Evidence:** `build/item200-hw/seed{3,4,5}.sta.rpt` hold the 12-08 timing
reports with the paths above. The default-seed fit's paths are in this item's
table. Item 197's are under `build/item197-hw/`.

**Closed 2026-12-09 — a register slice in front of the L2 command FIFO.**

- **The fix.** `CacheConfig.registerRequest`, on by default, puts a `stage()`
  between the frontend request and `cmdFifo`. A core's request no longer
  runs through the BMB arbiter and the bridge into the FIFO's write port in
  the same cycle.
- **The read side stays synchronous.** The FIFO's head feeds the tag RAM's
  address, which `LruCacheCore` already names as a critical path, so a
  lower-latency asynchronous read was ruled out.
- **A block fill now also waits for the register to be empty**, so it
  cannot overtake a request already accepted.
- **Timing, `ae115fbDdr2Smp 2`, worst setup slack over all corners (ns):**

  | seed | 1 (default) | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | control (HEAD) | -0.159 | -0.046 | -0.291 | +0.158 | -0.611 |
  | with the register | **+0.815** | **+0.149** | **+0.309** | **+0.323** | **+0.332** |

  At the default seed, hold is +0.116 ns, recovery +1.585 and removal
  +0.469.
- **On the A-E115FB, default seed:** DoAll 68/68; `SmpGcTest` `SMPGC OK`,
  192 verified, 0 errors.
- **Wukong `wukongSmp 4` with the register:** WNS +0.016, WHS +0.051 ns, from
  +0.000 the day before; on the board, DoAll 68/68 and `SMPGC OK` on all four cores, 192 verified.
- **Cost: one cycle per L2 request.** DoAll through `JopDcuCacheSim` (a
  zero-latency backend, so the hit path's share is the largest it can be)
  went from 7,625,394 to 7,855,777 cycles, +3.0 %. Real DRAM latency dilutes
  it.
- **Simulation:** the cache unit, MSHR and formal suites pass.

Guard: `CacheRequestRegisterTest` (`jop.ddr3`). It elaborates the cache for
the DDR2 and DDR3 geometries and requires `cmdFifo`'s write data to come from
a register. Its control, `registerRequest = false`, is the old wiring and
shows the check fails on it. The timing itself is held by this item's seed
table, not by CI.
