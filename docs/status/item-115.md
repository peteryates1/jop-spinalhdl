# Item 115 — ~~every simulation reports `Elaboration failed (2 errors)` and then succeeds~~ — CLOSED 2026-12-09: the unassigned registers are tagged, and the first pass is guarded

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 115](../current-status.md#item-115).


> **2026-10-13 — a second data point, and the counts match.** `JopCardMarkSim`'s
> first pass reports 6 errors and prints no messages; its restart lists exactly
> six notices: `icu.resultReg`, four `LruCacheCore` fill registers left unassigned
> when the cache is built without fill (`fillWord`, `fillEndWord`, `fillIssued`,
> `fillRsp`, each `UInt[1 bits]`), and one `Mem.readAsync can only be write first`
> in the fetch stage. Six for six. Not proved — the first pass names nothing —
> but it says what to try: tag those registers `allowUnsetRegToAvoidLatch` and
> see whether the count drops by the same number. Whether `JopCoreBramSim`'s pair
> is `resultReg` plus the same `readAsync` note is unchecked.

`JopCoreBramSim` prints

```
[Warning] Elaboration failed (2 errors).
          Spinal will restart with scala trace to help you to find the problem.
```

then re-elaborates, runs, and produces correct output. Deterministic — three
consecutive runs, and it is **pre-existing**: reverting only `JopCoreConfig.scala`
to `origin/main` reproduces it exactly.

The second pass names `UNASSIGNED REGISTER
(toplevel/jopCore/pipeline/cu/icu/resultReg : UInt[64 bits])` at
`IntegerComputeUnit.scala:50`, which is [item 45](../current-status.md#item-45)'s territory — but
nobody has established that the two errors of the first pass ARE that register,
or why the second pass proceeds where the first refused.

Nothing depends on it today. It is filed because a permanent "failed" banner in
every simulation log is a warning that has become normal, and this project has
already learned what those cost (item 100's `overriding recipe`).

**Closed 2026-12-09.**

- **What the two errors were.** `UNASSIGNED REGISTER .../cu/icu/resultReg :
  UInt[64 bits]` with an init value. `IntegerComputeUnit` assigns that
  register only in its multiply and divide states, so the default core never
  assigns it.
- **Why the run carried on.** SpinalHDL's `PhaseCheck` raises it as a
  `PendingError` when the register has no scala trace (the first pass) and as
  a `SpinalWarning` when it has one (the restart).
- **How to see them.** `SpinalVerilogBoot.singleShot`, the first pass alone,
  prints what the banner only counted.
- **The fix is `allowUnsetRegToAvoidLatch`**, as `mulWide` already had.
  LruCacheCore's four registers that only a fill assigns (`fillWord`,
  `fillEndWord`, `fillIssued`, `fillRsp`) did the same to every cache-harness
  sim, and carry the same tag.
- **Nothing generated changes:** both passes make each register its init
  constant. ep4cgx150Serial's Verilog is byte-identical, and DoAll gives 68/68
  at 44,477,651 cycles with no banner.
- **The guard also found `JopSmpDdr3Sim` had never elaborated:** `io.jpc` was
  12 bits against 14. Its harness now takes its widths from `JopCoreConfig`.

Guard: `FirstPassElaborationTest` (`jop.sim`, CI's unit job). It elaborates 13
sim and board top levels through `singleShot` and fails on any first-pass
error.

- Red 10 of 13 on the unfixed RTL; the three cache harnesses stayed red until
  the fill registers were tagged.
- Green 13 of 13.
