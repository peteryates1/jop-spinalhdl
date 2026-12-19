# Item 185 — ~~Stack overflow is raised once per run, and the stack cache's spill-region fault is lost with it~~ — CLOSED 2026-12-06: fixed in simulation, cached and uncached; the recovery itself was broken too

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 185](../current-status.md#item-185).


**Found 2026-12-03** by boundary review B11 ([item 110](../current-status.md#item-110)).
**Verified by reading.**

`spOvReg` is only ever SET (`StackStage.scala:307`, `:1471`, `:1481`); nothing
clears it. `Sys.scala:254-255` raises `EXC_SPOV` on its RISING edge. So the
first stack overflow of a run raises StackOverflowError and every later one
raises nothing. Worse, `StackStage.scala:1512` ORs `arFault` — the stack
cache's spill-region edge check, item 133 — into the same sticky level, so
after the first overflow an access past a core's spill region raises nothing
either, and on the cached design nothing then stops writes into the next
core's stack (`StackStage.scala:954-957`).

Several comments say this path does not exist at all: `HwExceptionTest.java:15-16`
("no hardware writes EXC_SPOV"), `DoAll.java:142`, `DeepAll.java:12`,
`JopJvmTestsBramSim.scala:20` ("spOv is not wired"). `Sys.scala:530-535` and
`JopCore.scala:295` show it is wired. No test catches a hardware-raised
StackOverflowError, and `except()`'s reset of SP to `STACK_OFF` has never run
on the stack-cache design.

**Failing test first:** catch StackOverflowError twice in a row, in a cached
and an uncached simulation; both must be caught. Then an AR access past the
spill region after a caught overflow must still fault. Correct the four stale
comments with the fix.

**FIXED 2026-12-06** — red then green in simulation. **The record was half the
story: recovery from a hardware stack overflow did not work even ONCE.**

**What the test found.** `jvm.StackOverflowTwice`, in its own suite
`jvm.SpOvAll` (it must overflow the stack, so not in DoAll), recurses until
StackOverflowError, catches it, three times over, and checks the catching
frame's local and that the suite reaches its last line. On HEAD:

| design | result |
|---|---|
| no stack cache (`JopJvmTestsBramSim`) | `Uncaught exception: StackOverflowError` on the FIRST overflow |
| stack cache (`JopJvmTestsStackCacheBramSim`) as it was | no overflow at all: SP ran to 65,471 and wrapped. The harness sets `spillBaseAddrOverride`, which forced `spillWords` to 0, "unbounded", so `spOvReg` was never assigned (Spinal warned UNASSIGNED REGISTER) |
| stack cache, with the harness given its real 64 KB extent | `Uncaught exception: StackOverflowError` on the first overflow (SP 16,443 against a limit of 16,432) |

Why the first one is uncaught: `JVMHelp.except()` moved SP down to `STACK_OFF`
to make room, so `handleException()` and `f_athrow` ran on top of the OLDEST
frames, `main`'s, overwriting them. `f_athrow`'s unwind must only descend (it
breaks on `next >= fp`, a guard against corrupt frames), and the first link
from those frames points back up to the overflowed stack: break, "uncaught".
Relaxing the guard would only resume on frames the handler had already
overwritten.

**The fix.**
- `StackStage`: `spOvReg` is a registered LEVEL, `sp >= limit`, in both modes,
  not a latch. It falls when a caught overflow's unwind moves SP back down, so
  the next overflow, or an `arFault` pulse, is a new rising edge for `Sys`.
- Stack cache: the limit is `scratchSize + spillWords - overflowHeadroom`,
  with `overflowHeadroom = 128` (was 16). Recovery now runs ON TOP of the
  overflowed stack. Measured: it went 49-51 words past the limit for a small
  overflowing frame, and the frame that crosses the limit is pushed whole
  first (up to ~67 words), so 16 never fitted. 128 of 8,192 words per core. A
  `require` keeps the region at least twice the headroom.
- `JVMHelp.except()`: on a stack-cache core (`Const.STACK_CACHE`) it no longer
  moves SP; StackOverflowError is thrown and caught like any exception.
- **Without a stack cache an overflow is fatal, deliberately.** There are 192
  stack words in all; 128 of headroom would leave 64. `except()` still drops
  SP to `STACK_OFF` there, so the "Uncaught exception: StackOverflowError"
  report can run, and the program ends -- a clear report, never a hang and
  never a resume on overwritten frames. That is what HEAD already did;
  it is now documented as the design.
- `JopCoreConfig.spillWordsOverride`: a harness with its own spill memory can
  state its extent; `JopStackCacheSim` passes its 64 KB BRAM, so cached-harness
  runs overflow as a board does instead of wrapping SP.
- The four comments that said EXC_SPOV is never raised or that a non-cache
  overflow hangs (`HwExceptionTest`, `DoAll`, `DeepAll`, `JopJvmTestsBramSim`)
  now say what happens.

**Red then green** (cached sim, `wukongDdr3`-linked image -- its Const has
the stack-cache constants):

| | result |
|---|---|
| HEAD (latch, SP reset, 16 headroom) | uncaught on the first overflow |
| the fix with only the latch put back | first overflow caught, second never raised: SP ran to 65,471, no verdict |
| the fix | `StackOverflowTwice ok`, `PASS: 1 ok of 1 tests`, max SP 16,369 |

`StackCacheArAccessTest`'s straddle case put SP at 1,070 in a 1,088-word
region and asserted no spOv; with 128 words of headroom that SP is past the
limit (960), so it now asserts spOv IS raised there and falls again once SP is
back at 150 -- a unit test of the level.

**Regressions:** unit tests `StackCacheArAccessTest`, `StackTest`,
`StackSpillGeometryTest`, `StackCacheFlushTest`, `SysFormal` 92/92; DeepAll on
the cached sim 4/4 (`wukongDdr3` image and CI's default-preset image); DoAll on
the uncached sim 68/68; `JopExcIntSim` (item 186) PASS.

**Split out: [item 195](../current-status.md#item-195).** The record also asked that a stack
access past the spill region still fault after a caught overflow. The level
makes `spOv` rise for it (unit-tested), but in the whole machine such an access
-- alone, with no overflow before it -- hangs the program instead of throwing.

**Not covered:** hardware (simulation only); SMP; an overflow inside an
interrupt handler or a synchronized method (the unwind's monitorexit path).

**Guard:** `SpOvAll` on `JopJvmTestsStackCacheBramSim` in CI's deep-stack
DoAll-matrix entry (built for `wukongDdr3`), and the straddle case in
`StackCacheArAccessTest`.
