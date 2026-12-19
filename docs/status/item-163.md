# Item 163 — ~~OPTIONAL: restructure the stack cache's same-cycle rotation decisions for timing margin~~ — CLOSED 2026-12-12: all three steps, +0.19..+0.78 ns on every Artix-7 run, and no worst path left in the stack cache

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 163](../current-status.md#item-163).


> **CLOSED 2026-12-12 -- the three steps, measured together and on the board.**
> eb790c5a and 60a66279.
>
> - **The ROM freeze by its enable** (eb790c5a). `romAddrReg` loads from
>   `pcNext`, which has no stall arm; the freeze only HOLDS it, so it becomes
>   the BRAM's enable instead of logic in front of its address. `bsy` carries
>   `stackRotBusy`, so the wait arm left `pcNext` too. The bytecode RAM
>   (`jbcRamWord`) was NOT treated the same way: it re-reads at `jpc` during a
>   stall, which differs from holding its output on a `jpc_wr`, an
>   exception/GC-stop acknowledge, and a write during a stall.
> - **Steps 2 and 3, per source.** The SP-mux decision compares `sp`, `spm`,
>   `spp` and `A` each against the active bank and every bank, and the read
>   side's residency and region-edge checks compare `vp0..3`, `vpadd` and `ar`;
>   `selSmux`/`selRda` pick among one-bit answers last. The same function
>   exactly; the instruction decode no longer sits in front of any compare.
> - **Step 1, family B.** A rotation start in IDLE records only the target base
>   and fill-or-zero-fill; the victim -- registered in that IDLE cycle -- and
>   every write to its descriptor move to a new `ROT_START` state. And the
>   values each decision compares against are registers now: `bankEndVAddr(i)`,
>   `activeBase`, `activeEnd`, written on the same edge as what they shadow, so
>   the 3:1 mux of bank bases and the `+ bankSize` adders are gone from every
>   path to `rotBusy`.
>
> | preset | 0aa690c5 worst..median | ROM enable | + steps 2/3 | + step 1 (all) |
> |---|---|---|---|---|
> | `xc7a100tDbSerial` | +0.002..+0.014 | +0.019..+0.020 | +0.021..+0.081 | **+0.427..+0.531** |
> | `xc7a100tDbEth` | +0.008..+0.020 | +0.000..+0.052 | +0.019..+0.099 | **+0.516..+0.557** |
> | `wukongDdr3` | **−0.147**..+0.023 | +0.066..+0.151 | +0.004..+0.095 | **+0.189..+0.396** |
>
> Five runs per preset: the make flow and four placer directives (Explore,
> ExtraNetDelay_high, ExtraPostPlacementOpt, AltSpreadLogic_high) from the same
> `post_synth.dcp`; Explore and ExtraPostPlacementOpt converge to the same
> placement here (both directives confirmed in the logs). **"Fixing one moves
> the limit to the next" held to the end:** steps 2 and 3 alone took the
> instruction register off every worst path and moved the floor by ~0.02 ns,
> because family B (bank state -> victim choice -> bank-base enables, and bank
> state -> `rotBusy`) was 0.04-0.08 ns behind. With step 1 too, no worst path is
> in the stack cache in any of the 15 runs -- they are in the memory
> controller, the object cache and the DDR3 cache adapter -- and the
> stack-cache families have +0.6..+1.75 ns. Family C has no path at all: the
> instruction register no longer reaches the bank-base registers (the
> measurement's selectors still find both ends, so this is not a renamed cell).
>
> **Cost.** +477 / +493 / +483 LUTs per core (Serial / Eth / Wukong DDR3)
> against the ROM-enable build -- more than the ~300 estimated for step 3, and
> paid per core by `wukongSdrSmp(n)` (2 cores at 23.7 % LUT before) and the
> single-core i9+ SDR builds; DDR3 has the stack cache single-core only. **One
> stall cycle more per DMA rotation** (`ROT_START`), against a 192-word
> transfer. And one behaviour change: `ROT_START` reads the victim's dirty bit a
> cycle later, so a pipeline write to the victim in the IDLE cycle is spilled
> rather than lost to the clean path's `bankDirty := False`.
>
> **On the board** (XC7A100T + DB_FPGA V5, `hw_verify`, timing MET):
> `xc7a100tDbSerial` DoAll 68/68 x3 and DeepAll 4/4 x2 (DeepRecursion,
> DeepIntMem, DeepGc, DeepThrow -- the rotation, spill-region and stack-walk
> suite); `xc7a100tDbEth` DoAll 68/68 x3. Items [8](../current-status.md#item-8) and
> [168](../current-status.md#item-168) close with this one.
>
> **In simulation**, at 063ecc96 (= 60a66279): CI's sims (DoAll x3 presets,
> stack-cache DeepAll, the six JopSim/RTL differentials, card/lock/interrupt/
> ThreadAll/SpOv/cache-coherence/SmpBram/IhluGcBram), units 1,031 + 12,
> formal 163, `ParkLoopStallReadTest`, and on the stack cache:
> `JopJvmTestsStackCacheBramSim` DeepAll 4/4, DoAll 68/68 and ThreadAll OK on
> wukongDdr3's images, `JopSmpStackCacheSdramSim` (SMPGC OK, cross-core roots),
> and `JopSmpStackLoopCacheSim` with SmpGcTest, SmpDeepFlush and SmpStackLoop
> (16 / 6 / 8 stop-the-worlds, core 1 never ran after acknowledging).
> ThreadAll's stack-cache diagnostics ("VP resident: NO", "contiguous: NO")
> are not new: at 0aa690c5 the same run reports 6,178 / 1,362 / 4,238 cycles
> against 6,184 / 1,366 / 4,242 here, with identical spills (8), fills (6) and
> spill-region accesses (384 + 384) -- the few cycles more are `ROT_START`'s.
>
> Guard: `JopJvmTestsStackCacheBramSim` -- CI's stack-cache DeepAll -- fails on
> the first cycle `scDebugShadowsOk` is false, i.e. a shadow register
> disagrees with the bank base or active index it stands for. Proved red by a
> mutant that skips the shadow update on an instant switch: `FAIL ... (rot=0
> active=1 bases=64,256,448)` at the first switch. The timing margin itself
> has no CI guard -- CI has no Vivado -- and `hw_verify` refuses a violating
> bitstream on the board.

**Filed 2026-10-03, optional by decision** ([item 162](../current-status.md#item-162) took the cheap
route). Every stack-cache build sits within ~0.1 ns of failing at 100 MHz —
Wukong DDR3 +0.006, DB_FPGA DDR3 +0.068, Wukong SDR +0.026 on the closure
directives (-0.295 on the default flow) — and it is not one path but a FAMILY:
the stack cache decides, combinationally and in the cycle it is needed, whether
to rotate, which bank to evict and whether an access must go to the spill
region, and each decision is 12-14 logic levels.

| family | worst slack (Wukong DDR3) | path |
|---|---|---|
| A | +0.006 | IR -> selRda -> `rdaddr` -> bank compare -> rotBusy -> fetch ROM address (item 133's spill-region check) |
| B | +0.121 | `activeBankIdx` -> active base -> victim distance subtract/compare -> victim choice -> bank-base register CE |
| C | +0.238 | IR -> SP mux -> rotation decision -> bank-base register D |
| D | +0.270 | IR -> `rdaddr` -> bank RAM read address, selected by rotBusy |

**Measured: fixing one moves the limit to the next.** Step 3 alone (the
spill-region check by per-source residency) took family A from 14 levels to 12
and WNS from +0.006 to +0.035, for +297 LUTs — because a pre-existing chain of
nearly the same depth (the SP-mux decision) took over. (That branch was deleted 2026-12-12:
step 3 is in 60a66279, done with the other two.) The three steps only pay together:

1. **Family B and C — the bank descriptors.** Do the victim-dependent updates
   (base, resident, dirty) in the state AFTER IDLE, from the registered
   `rotVictimIdx`/`rotTargetBase`, and register the victim choice itself (one
   settle cycle after any change to `activeBankIdx` or a base, so it is never
   used stale). Both failing families end at the bank-base registers.
2. **The SP-mux decision.** Per-source predicates for `sp`, `spm`, `spp` and
   `A` (in active bank, covered, VP bound), selected by `selSmux` last.
3. **Family A and D.** The branch above.

Cost: a few hours on a subtle controller, and LUTs per core (~300 for step 3
alone); every SMP SDR build pays them per core. The safety net is good now:
`StackCacheArAccessTest`, `StackCacheFlushTest`, `DecodeStrobeStallTest`,
`jvm.DeepAll`, `jvm.ThreadAll`, `JopSmpStackCacheSdramSim`. Worth doing if a
cached build has to run faster, gets fuller, or a margin of ~0.1 ns starts
costing failed builds.

**2026-12-10: no longer optional in effect.** `xc7a100tDbEth`'s make flow now
MISSES on family A (−0.313 ns, closure directives on), and 13 placer runs on
the DB_FPGA presets spread −0.442..+0.207 ns -- see [item 168](../current-status.md#item-168).
Items 8 and 168 wait on this one.
