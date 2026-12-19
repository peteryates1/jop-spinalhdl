# Item 41 — Neither 8-core DRAM build closes timing, MSHRs or not

Journal split out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)).
Summary and current state: [item 41](../current-status.md#item-41).

---

> **2026-12-13: THE DDR2 4-CORE BUILD MEETS TIMING** (4e99e324..f9910fcb, six
> commits, agent-led). `ae115fbDdr2SmpMshr 4 4`, worst Slow 100C setup, fitter
> seeds 1-5:
>
> | build | s1 | s2 | s3 | s4 | s5 | LE |
> |---|---|---|---|---|---|---|
> | HEAD before (c5b39d4e) | -2.082 | -2.688 | -1.687 | -2.432 | -2.510 | 72,083 |
> | + no adder on the bus address | +0.055 | -1.169 | -0.479 | -0.402 | -0.591 | 72,360 |
> | + skid buffers, registered fill decisions | -0.995 | +0.172 | +0.223 | -0.604 | -0.647 | 72,685 |
> | + per-source O$ tag compare, registered card snoop | **+0.333** | **+0.338** | **+0.012** | **+0.347** | **+0.410** | 74,312 (65 %) |
>
> No slack of any kind is negative at any seed (worst +0.012, s3); Unconstrained
> Clocks 0 at every seed. **On the board** (seed 1, timing MET): **SmpGcTest
> `SMPGC OK`** -- the first DDR2 4-core GC run on a timing-clean bitstream -- and
> **DoAll 68/68 x2**.
>
> **Why it was worse than August:** at every seed, Quartus had folded the
> arbiter's 4:1 output address mux into core 3's `acFillAddr + acFillCount`
> 30-bit carry chain, so every core's address and the arbiter's choice ran
> through 30 carry stages (7.7 of 16.1 ns) into `CardTable.mAddr`, the L2
> request register and, at October's build, `cmdFifo`'s LUT-RAM (item 200's
> register took that endpoint away on Dec 9). Whether August had the same merge
> is not established; the seed spread alone is ~1 ns.
>
> The six changes, each cycle-identical (DoAll 44,480,703, JopSmpBramSim
> 4,753,684, DDR3 4-core 480,320 cycles, before and after) or guarded by a test
> proved red first:
> 1. no adder between a register and the BMB command address -- the fill
>    address is stepped, `handle + MTAB_ALEN` latched a state earlier
>    (`BmbCommandNoAdderTest`);
> 2. an `s2mPipe` skid buffer per core in front of the arbiter, so a core's
>    command ready is a register (`JopMemoryConfig.registerCmdReady`, set for
>    DDR2 with more than one core; `CoreCmdReadyRegisterTest`);
> 3. the zero-fill and method-fill loops decide their next command from
>    registers (`zeroAtEnd`, `bcFillMore`; `BmbCommandValidTest`);
> 4. a second CardTable input register -- did not help, reverted by 6;
> 5. the object cache compares getfield's and putfield's handles separately
>    (`ObjectCache.handleAlt/useAlt`; ObjectCacheFormal's 8 properties pass;
>    `ObjectCacheHandleTest`), ~1,450 LE at 4 cores -- most of the cost;
> 6. behind an arbiter, the card table snoops registered copies of each input's
>    fired writes, muxed after -- the output snoop one cycle later; the
>    clear-all counts a mark in flight (`CardSnoopRegisterTest`, a new
>    `CardTableTest` case: red 34 vs 34 cycles without the term).
>
> Suites: hw 12, the CI unit filter 1,064 (on main), formal 163, DoAll x3
> configurations, the SMP / card-table / cache-coherence sims. **Not covered by
> CI:** no CI sim sets `registerCmdReady`; the skid was exercised only by forced-on
> A/B runs (identical cycles). Remaining worst paths (all positive): a core's
> valid -> skid -> arbiter -> payload mux -> bridge -> item 200's `rData`
> register; next lever if margin is wanted is moving that register to the
> arbiter inputs (cycle-identical only without bridge back-pressure).
>
> **Still open here:** the 8-core builds -- DDR2 does not fit ([item
> 53](../current-status.md#item-53)), DDR3 misses by ~0.5 ns.
>
> **2026-12-14: THE WUKONG SMP BUILDS MEET TOO** (874b1c7c, b2a369e8,
> 77b6f8ed; agent-led, board runs mine). XC7A100T-2, closure directives, WNS
> from the final routed report over two placements:
>
> | build | before | after |
> |---|---|---|
> | `wukongSdrSmp 4 75` | -0.283 / -0.691 ns | **+0.064 / +0.125 ns** |
> | `wukongDdr3SmpMshr 8 4 Ddr3_366` (91.68 MHz) | -0.197 / -0.148 ns | **+0.008 / +0.001 ns** |
> | `wukongDdr3Smp 8` at Ddr3_400 (100 MHz) | -- | -0.491 ns (still misses) |
>
> The per-core skid (`registerCmdReady`) now also covers the Wukong's SDR and
> DDR3 SMP builds, and the stack-cache DMA command goes through the same skid.
> Cycle-identical on the bus in every SMP sim (a debug counter, traced, is the
> only difference). **Only where measured and board-verified** (owner's
> decision): on the EP4CGX150 `ep4cgx150Smp 4` with the skid missed at one
> fitter seed of four (-0.306 against +0.079 without; seeds 2-4 alike within
> ~0.05 ns) and that board is away; the CYC5000 2-core was neutral (meets,
> DoAll 68/68 x2 and SmpGcTest on the board, with it). Both stay as they were;
> `CoreCmdReadyRegisterTest` pins the rule (red on the broader one).
>
> **On the board:** `wukongSdrSmp 4 75` SmpGcTest `SMPGC OK` x2, `lost 0`;
> `wukongDdr3SmpMshr 8 4 Ddr3_366`, rebuilt from the merged RTL (+0.008 ns),
> SmpGcTest 5 runs, every one finishing `errors 0`, `lost 0` in all 8 rounds,
> `JVM exit!` -- `hw_verify` scored one FAIL because the console garbled the
> verdict (`SMPKC O`): [item 210](../current-status.md#item-210), not the design.
>
> **Still open here:** 8 cores at 100 MHz (-0.491 ns: the snoop bus -- a core's
> write response reaching every other core's A$/O$ invalidation in the cycle --
> and `a_reg` -> L2 request register). Registering the snoop broadcast is the
> next lever, not cycle-neutral (invalidation a cycle later), so it needs the
> coherence sims and ObjectCacheFormal. And 8-core DDR2 does not fit.
>
> **And the SDR SMP build (2026-12-13, item 53's sweep):** `wukongSdrSmp 4 75`
> places at 52.8 % LUT but misses, -0.094 / -0.597 ns over two placements, on
> the arbiter/ready family (`cores_3 stackStg` -> `cores_0 memCtrl` FSM) -- the
> kind this item's DDR2 changes cut; its skid buffer (`registerCmdReady`) is set
> for DDR2 only.

**8-core builds do not close timing on either DRAM board**, and did not
before the MSHR work either: DDR2 -3.056 ns (was -3.059), DDR3 -0.501 ns
blocking and -0.465 ns with MSHRs. `jbe.Scale`'s `CHECK` is bit-identical
across every build, which is what makes measuring on them defensible — but
they are **measurement vehicles, not shippable bitstreams**.

The DDR2 case cannot be fixed by lowering the clock: `mem_if_clk_mhz` 150.0
at half rate floors the system clock at 62.5 MHz against the ~61 MHz needed.
The shared root cause is the `BmbMemoryController -> cmdFifo` path — item 5.

**2026-10-12, the A-E115FB back: both DDR2 builds are WORSE than August's, and
`SmpGcTest` passes on both anyway.**

| build | logic | WNS, Slow 100C (August) |
|---|---|---|
| `ae115fbDdr2SmpMshr 4 4` | 73,335 LE (64 %) | **-3.231 ns** (-1.524) |
| `ae115fbDdr2SmpMshr 8 4` | does not fit: 7,259 LABs of 7,155 ([item 53](../current-status.md#item-53)) | -- |
| `ae115fbDdr2SmpMshr 8 4 mcache=12/5` | 104,687 LE (91 %) | **-5.189 ns** (-3.056) |

The worst paths are the item-5 family, about 2 ns deeper: a core's `StackStage`
A register through the memory controller and arbiter into `LruCacheCore`'s
`cmdFifo` and `CardTable.mAddr` (four cores) or `BmbCacheBridge.burstAddr`
(eight). Not isolated; the logic grew ~3,000 LE at four cores since August.

`SmpGcTest` at room temperature: **`SMPGC OK`** at 4 and at 8 cores, eight
rounds each, `lost 0`, `haltLeak 0`, and the other cores' stacks scanned -- the
first multi-core GC run on DDR2. On violating bitstreams, so measurements, not
verifications; the 8-core one with the 4 KB method cache August had.
