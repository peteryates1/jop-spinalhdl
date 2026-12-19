# Item 147 — ~~A cleanup made a test slower until it blew CI's wall~~ — FIXED

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 147](../current-status.md#item-147).


`JopSmpBramSim` ends at the **first observed GC**, which arrives when the heap
first exhausts. Its runtime is therefore the time spent **filling** memory, not
the time spent testing — and filling takes longer when the program is smaller.

Item 137 removed ~190 lines of dead interpreter scaffolding from `Startup`. That
left **+644 words** of free heap (34748 → 35392), pushing the GC **28 rounds**
further out — about 6% more cycles. The nightly job had been using **81 of its
90 minutes**, so 6% was enough, and `readme-walkthrough-long` was cancelled
three nights running. **A cleanup was punished with a red build.**

**The amplifier.** Free heap is `memSize - image`, a difference of two similar
quantities, so it magnifies any change in image size. Halving the heap does not
halve free memory — measured, it cut it 6.1x:

| heap | free at R0 | rounds to GC | cycles | wall |
|---|---|---|---|---|
| 128 KB | 35392 | 464 | 58.0M | 48m 23s |
| 64 KB | 5776 | 16 | 2.7M | 46s |

**The assertion is identical in both** — `1 GC cycles observed` with 2 cores.
The 464 rounds are the countdown to the assertion, not the assertion. What they
do buy is soak: sustained two-core allocation.

**Fixed** by making the choice explicit rather than inherited:

- default heap **64 KB** — same assertion, 56x less wall clock, deterministic
- `JOP_SMP_GC_HEAP=131072` — the deliberate soak, still available
- a **cycle budget** (10M default) replacing the flat 100M ceiling
- the CI job's wall cut 90 → 30 minutes

**Gotcha — two failures used to read the same.** Running out of cycles while
free memory is still *falling* means the test never reached its assertion; the
collector is not implicated. It now says so, naming the trend and the levers:

```
FAIL: no GC within the 1000000-cycle budget -- free was still FALLING
(5776 -> 4496 over 5 rounds). The heap is 64KB; this test ends when the heap
first exhausts, so a SMALLER program takes LONGER to get here.
```

Before this, that same condition reached CI as `The operation was canceled` and
took a log diff against the last good run to identify.

**Evidence.** Red: budget below the GC point fails with the message above.
Green: default 64 KB passes in 46 s, 2.69M of 10M cycles. Soak: 128 KB via the
env var reproduces the old 464-round run.
