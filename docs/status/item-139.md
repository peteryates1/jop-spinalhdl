# Item 139 — ~~`JopCoreWithCacheTestHarness` takes `hasCard = true` and contains no card table, so `JopCardMarkSim` cannot elaborate~~ — FIXED 2026-10-13

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 139](../current-status.md#item-139).


> **FIXED 2026-10-13.** Reproduced first, at HEAD: `JopCardMarkSim` stopped on a
> missing `CardMarkTest.jop` (`make test-apps` did not build it), and once that
> was built, at elaboration with `NO DRIVER ON` `io_card_rdData` and `io_card_busy`.
> Both harnesses now build the card table through one helper,
> `CardTableTestWiring` — the BRAM harness's inline wiring moved there unchanged,
> and it is `JopCluster`'s for one core — so a `CardCtrlPort` change reaches both
> or neither. `JopCardMarkSim`: `CARD OK`, 1.64 M cycles. On the refactored BRAM
> harness `JopCardClearStallSim` (stall 4099 cycles, sweep 4096) and
> `JopGenGcBramSim` pass. `make test-apps` builds `CardMarkTest`. Guard:
> `.github/workflows/ci.yml`'s card-table-tests job now runs `JopCardMarkSim` and
> demands its PASS line.
>
> On the [item 115](../current-status.md#item-115) guess below: the 3 errors here were hard
> `NO DRIVER` errors, not item 115's kind. With the wiring in, the first pass
> reports 6 errors, none of them the card table's — see item 115.

**Found 2026-09-02** while building the stall test for [item 131](../current-status.md#item-131).

`JopSmallGcCacheSim.scala`'s harness has exactly one occurrence of the string
`CardTable`, and it is `hasCardTable = hasCard` in the config. There is **no
`CardTable` component**. But `hasCardTable = true` makes `JopCore` expose
`io.card`, and nothing drives it:

```
NO DRIVER ON (toplevel/jopCore/io_card_rdData : in Bits[32 bits])
```

`JopCardMarkSim` is the only caller that passes `hasCard = true`, and it is the
sim whose docstring says it verifies the Stage-1 card-marking barrier
end-to-end and *"Requires CARD OK"*. It cannot have been doing that.

**This is pre-existing, not collateral from item 131.** The harness never had a
table to drive `rdData` from. Item 131's `busy` port merely added a second
undriven signal to the same list — which is how it was noticed.

**It is probably [item 115](../current-status.md#item-115).** That item records *"every simulation
reports `Elaboration failed (2 errors)` and then succeeds; pre-existing,
deterministic, unexplained"*. This harness now reports **3**, one per undriven
card signal, and SpinalHDL's message after the count is *"Spinal will restart
with scala trace to help you to find the problem"* — the two-pass behaviour that
makes a hard error look like a warning followed by a successful run. Worth
checking whether the other sims' 2 are the same shape before closing 115.

**The Stage-1 card table IS hardware-validated** — `CardMarkTest` prints
`CARD OK` on real boards, which is where that claim came from. What is lost is
the simulation half, and with it any pre-silicon coverage of card marking.

**Note the near-miss.** Diagnosing this, I ran `git stash push` on three files
that were already committed. Git had nothing to save, silently created no stash,
and the following `git stash pop` took a **months-old** entry off the stack and
merged it across 31 files. Nothing was lost — `HEAD` was intact, the three
pre-existing stashes are still on the stack, and the working tree was restored
from `HEAD` plus copies — but the before/after comparison it was meant to
produce was invalid, because both runs still had the fix in. **Use a worktree or
`git show <rev>:<path>` for a before/after; never `stash` on committed files.**
