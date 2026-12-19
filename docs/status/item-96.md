# Item 96 — ~~`JopCoreWithSdramSim` stalls~~ — WITHDRAWN 2026-08-30, never a bug

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 96](../current-status.md#item-96).


README step 5. Runs, exits cleanly at its `maxCycles = 500000` cap, and never
prints "GC done" or "Hello World!" — the trace stops after `Small boot / GC
init...`.

**Diagnosed, not merely observed.** The cap is hard with no other exit, so "no
output" could have been a short window. It is not:

- last UART byte at cycle 42,189; nothing for the remaining 457,811
- from ~100 k to 500 k the trace visits **exactly three PC values** (`0638`,
  `02c8`, `02d2`) in a fixed 4:2:1 ratio, near-identical between the
  100k–110k and 250k–260k windows (137/68/273 vs 138/68/273)
- the BRAM sim, which does finish, visits **360** distinct PCs
- BMB cmd/rsp counters keep climbing, so it is issuing real bus traffic

A closed loop in steady state. **More cycles will not help** — this is a real
bug in the SDRAM/memory-controller interaction, not a timeout to tune.

> **RETRACTED 2026-08-30 (`17d3e5c`). The paragraph above is wrong**, and it is
> left standing because the reasoning is instructive: every observation in it is
> accurate, and the conclusion drawn from them is not. More cycles were exactly
> what it needed — the budget was **19x short**. `maxCycles` is now 12,000,000
> in `JopCoreWithSdramSim.scala:111` and the simulation completes.
>
> The three-PC steady state is what a *slow* boot looks like through a narrow
> window, not what a deadlock looks like. Distinguishing the two needs a run
> long enough to falsify the loop hypothesis, and no amount of detail inside the
> window can substitute for that.

Pre-existing: the file was last touched in `4e1c669`, long before the build
port.
