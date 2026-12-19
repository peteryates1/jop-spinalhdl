# Item 98 — ~~`JopInterruptSim` fires 2 of 5 interrupts~~ — WITHDRAWN 2026-08-30, budget was 4x short

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 98](../current-status.md#item-98).


```
FAIL: Expected 'I:TTTTTOK' in output, got: '...I:TT'
```

Runs its full 4,000,000-cycle cap. **Deterministic** — reproduced twice with
identical output, once under heavy concurrent load and once on a nearly idle
machine, so it is not a scheduling flake. The README describes this as "5
interrupts, ~2.6M cycles", so the expectation is documented and unmet.
