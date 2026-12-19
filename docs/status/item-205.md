# Item 205 — ~~JopSim's stack is bytecode-level, so the stale words a conservative scan reads differ from the board's~~ — CLOSED 2026-12-19: the mask stays by design; a leak check now runs on the RTL, and the SP disagreement was the dump's trigger point

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 205](../current-status.md#item-205).

> **CLOSED 2026-12-19.** The retention fields stay masked, by design: they
> count what a conservative stack scan keeps, which depends on stale stack
> words, and JopSim's stack holds different stale words from the board's.
> Matching them needs a microcode-accurate stack in JopSim (large) or zeroed
> frames on the board (every call pays), and buys agreement on dead data
> only. What the differential exists for -- the barrier -- shows in the
> `bad` counts, which no stale word can produce.
>
> **What the mask could hide is a leak on the RTL** -- a hardware or
> microcode change that kept dead objects alive -- and the only leak check
> ran on JopSim. **Now it also runs on the RTL:** `GcTenureDriftRtl`
> (GcTenureDrift's measurement over 4,000 rounds, ~91 M cycles, ~4.5 min of
> simulation here) in CI's card-table-tests `gc` group: after a full
> collection free memory must return to its first reading within 1 KB.
> RTL: 435,176 -> 435,820, `TENURE DRIFT RECOVERED`. **Proved red** with
> one array kept every 100 rounds: `LEAK 12168`, FAIL, exit 1.
>
> **The one-word SP disagreement was the trigger point, not the model.**
> JopSim dumped while the read's address operand was still on its stack; the
> board's microcode has popped it when the memory controller sees the read,
> where `JopGenGcAppSim` samples -- so every JopSim dump carried one more
> word, the frame's saved cp (10325, `GC`'s constant pool), which the board
> holds in B at that cycle. JopSim now dumps to sp-3: SP agrees at all 66
> GenBarrierTest dumps, and 13-22 slots differ per dump, the stale words.
>
> Guard: CI's "GC tenure drift is recovered, no leak (RTL)" step
> (`GcTenureDriftRtl`), red as above.


**Filed 2026-12-10** from CI run 48391322206, the push of items 202-143.

- **What failed.** The GenBarrierTest differential (item 189) diverged at
  round 2: the RTL kept one extra dead `int[16]` (`p32 c2` against JopSim's
  `p16 c1`), and free memory differed from then on. Both still printed
  `GENBARRIER OK`, `bad0` every round. Reverting only item 202's GC.java
  change made it pass again -- that change moved the code layout, not the
  path GenBarrierTest takes.
- **Not the top two stack words.** Stopping both root scans below their own
  frame's saved registers (where A and B leave stale RAM) changed nothing; the
  diff was identical. Reverted.
- **The dumps.** JopSim (`-Djopsim.stackdump=FILE`) and `JopGenGcAppSim`
  (`stackdump=FILE`, a copy of the stack RAM kept from its write port) dump
  the RAM-resident stack at every `IO_GC_MUTATOR` read -- the collector, just
  before it scans. In GenBarrierTest **13 to 22 slots differ at every one of
  the 66 dumps, from the first**: the RAM's init pattern in slots 64-65,
  uninitialised locals, dead operand slots, the collector's own microsecond
  timestamps, and neighbouring handles (127616 on the board where JopSim has
  127624). JopSim writes every push into one array; the board keeps the top
  two words in registers and writes only what its microcode spills, including
  microcode-internal values a bytecode interpreter never sees. (The two dumps
  also disagree on SP by one word -- the trigger or SP convention; not
  resolved, and it does not change the count of differing slots by much.)
- **So** any statistic the conservative stack scan affects -- free memory,
  promoted words, handles copied and reclaimed -- agrees between the two only
  by luck, and a layout change can end the luck. What GenBarrierTest's guard
  exists for (the barrier) shows in the `bad` counts, which no stale word can
  produce.

**Done:** `jopsim-differential.sh` takes `RETENTION_FIELDS`; CI's GenBarrierTest
step sets `f p c x`, which are compared as `<name>*` and reported (not failed)
in `GenBarrierTest.retention.diff`. Every other token is compared exactly.
Re-proved red: JopSim's barrier off gives `bad65` against `bad0` at round 0,
exit 1; at 845394ac with the barrier on, PASS with 14 retention lines reported.

**Open:**

- Matching the retention fields needs a stack model at microcode level --
  JopSim keeping the board's RAM image (spills on push, nothing written for
  words that stay in A/B, microcode-internal pushes). Large; worth it only if a
  differential needs retention-exact numbers.
- The alternative removes the cause on the board: invoke zeroes a frame's
  locals, so neither model scans stale words. It changes every ROM and costs
  cycles on every call (item 179), and only covers locals.
- The one-word SP disagreement between the two dumps.
- What the stale words cost on the BOARD itself -- dead objects promoted into
  tenure -- is [item 206](../current-status.md#item-206).
