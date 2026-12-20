# Item 41 — ~~Neither 8-core DRAM build closes timing, MSHRs or not~~ — CLOSED 2026-12-20: 8-core DDR3 meets at 100 MHz and is board-verified; 8-core DDR2 does not fit (item 53)

Journal split out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)).
Summary and current state: [item 41](../current-status.md#item-41).

> **CLOSED 2026-12-20** (owner). Both timing halves are done: DDR2 at 4 cores
> since 2026-12-13 (5/5 seeds, SmpGcTest and DoAll on the A-E115FB) and DDR3 at
> 8 cores and 100 MHz since 2026-12-20 (two placements, SmpGcTest x2 and DoAll
> x2 on the Wukong) -- the entry below. 8-core DDR2 does not FIT the EP4CE115
> (7,259 LABs of 7,155): a capacity limit, recorded under [item
> 53](../current-status.md#item-53), not a timing one.
>
> Guard: `SnoopRegisterTest`, `AoutDecodeRegisterTest` and
> `CardSnoopRegisterTest` hold the three registered cuts structurally;
> `CoreCmdReadyRegisterTest` the skid rule.

---

> **2026-12-20: `wukongDdr3Smp 8` MEETS AT 100 MHz** (12a57965, 16e1e5f1,
> 1940bbae, 33007c83). XC7A100T-2, closure directives, `Ddr3_400`, WNS from the
> final routed report over two placements (the build's ExtraTimingOpt, and
> Explore from the same synthesised checkpoint):
>
> | build | ExtraTimingOpt | Explore | failing endpoints |
> |---|---|---|---|
> | HEAD before (62ebc9d7) | -0.501 ns | -- | 196 |
> | + snoop registered, A decodes registered | +0.022 ns | -0.103 ns | 0 / 30 |
> | + `addrReg === 0` registered | **+0.011 ns** | **+0.220 ns** | 0 / 0 |
>
> WHS +0.043 / +0.037 ns; no unclocked or unconstrained endpoints; 53,798 LUTs
> (84.9 %). **On the board** (the ExtraTimingOpt bitstream, timing MET):
> **SmpGcTest `SMPGC OK` x2** -- all 8 cores, every round `lost 0 haltLeak 0`,
> `verified 192 errors 0`, `JVM exit!` -- and **DoAll 68/68 x2**. (A first pair
> of SmpGcTest runs on the +0.022 ns bitstream passed the same way.)
>
> The baseline's 196 failing endpoints were two families, and a third surfaced
> once they were cut. Each fix is cycle-identical or provably safe, and each
> has a structural test proved red first:
> 1. **The snoop bus** (41 endpoints): a store's snoop was combinational on its
>    write response -- `rsp.fire` -> 7-way OR over the other cores -> every
>    listener's O$/A$ valid-bit enable. The event now leaves the controller from
>    a register, so other cores invalidate a cycle after the write completes.
>    Safe: a hit in the response's cycle already read the old value (the valid
>    bits are registers), all snoops are delayed alike, and a fill that read the
>    old data has finished by the write's response. Cache stress (uniform and
>    big/little) passes, cycle-identical (393,475 / 394,684). `SnoopRegisterTest`.
> 2. **The decodes of TOS** (155 endpoints, all from `stackStg/a_reg[24]`): in
>    IDLE a read's `cmd.valid` waited for `aout` is-I/O and `aout == 1` (null
>    `arraylength`, item 129) -- 2.7 ns of compare in front of the 16-input
>    arbiter's round-robin (8 cores + 8 stack DMA) and the L2's request
>    register. `JopCore` now registers both beside A, from A's next value under
>    A's own load enable (`AoutDecode.registered`). `AoutDecodeRegisterTest`.
> 3. **HANDLE_READ's null check** (all 44 near-failing paths of the Explore
>    placement after 1-2): `addrReg === 0`, full width, decided whether the
>    handle read issues. Now `RegNext(addrReg.getAheadValue() === 0)`.
>    `AoutDecodeRegisterTest` holds `cmd.valid`'s fan-in free of it.
>
> The structural tests share one fan-in walk (`jop.FanIn`) that follows when/
> switch conditions as well as values: `SnoopRegisterTest`'s first version walked
> values only and passed with the snoop unregistered. `CardSnoopRegisterTest`
> now uses it too, and still passes.
>
> Checks at each step: all six JopSim/RTL differentials; DoAll 68/68 at
> 44,483,611 cycles and JopSmpBramSim at 5,082,456, unchanged across 2-3;
> MajorStop, ArrayCopy; ObjectCache/ArrayCache/controller formal 28/28; the CI
> unit filter 1,099 + hw 12; a cold compile.
>
> **Left of the item:** 8-core DDR2 -- `ae115fbDdr2SmpMshr 8 4` does not FIT
> the EP4CE115 (7,259 LABs of 7,155, [item 53](../current-status.md#item-53)), a
> capacity limit rather than timing. The worst paths at 100 MHz are now the
> arbiter's round-robin carry chain and its 162-load selection into the L2's
> request register (~5.4 ns of the 10).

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
