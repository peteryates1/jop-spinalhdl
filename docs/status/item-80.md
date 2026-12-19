# Item 80 — ~~`PerfCounterVerifySim` fails, and has been failing~~ — FIXED 2026-08-30

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 80](../current-status.md#item-80).


`sbt test` on 2026-08-26: **651 succeeded, 1 failed**.

```
[Warning] UNASSIGNED REGISTER (toplevel/jopSystem/pipeline/cu/icu/resultReg : UInt[64 bits])
          with init value, please apply the allowUnsetRegToAvoidLatch tag if that's fine
    at jop.core.IntegerComputeUnit.<init>(IntegerComputeUnit.scala:50)
```

The ICU's 64-bit `resultReg` has no driver, and elaboration refuses.

**PRE-EXISTING, established by bisect rather than assumed.** It fails identically
at `c022296`, before any of this session's changes: same register, same message,
same ~48 s. The failing harness builds `JopCoreConfig` directly with default
bytecodes, so it never sees the `ep4cgx150HwMath` change that made `imul`
hardware -- but "it can't be mine" is a hypothesis, and checking it cost one
worktree.

**The first bisect attempt was worthless and looked conclusive.** The test
"failed at base" in 37 ms -- because `java/apps/JbeBench/JbeBench.jop` is a
gitignored artifact that does not exist in a fresh worktree, so it failed on a
missing file rather than on the defect. A pass/fail comparison across trees is
meaningless until both trees fail the same WAY. Copying the fixture in gave the
real answer. This is the gitignored-artifact CI trap wearing a different hat.

**Not diagnosed.** Whether `resultReg` lost its driver or never had one under
this particular `JopCoreConfig` (no `bytecodes` map, so ICU ops take their
defaults) is open.
