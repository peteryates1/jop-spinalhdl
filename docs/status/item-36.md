# Item 36 — ~~The `stall freezes jpc, jinstr and the dispatch address` formal~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 36](../current-status.md#item-36).


~~**The `stall freezes jpc, jinstr and the dispatch address` formal
property timed out in CI**~~ — **FIXED 2026-08-15**, timeout 300 -> 900 s.
Not a regression and not a counterexample: SymbiYosys was killed at the wall
having reached BMC step 5, reported as `*** FAILED *** (5 minutes, 2
seconds)` + `java.lang.Exception: SymbiYosys failure`. The property takes
**2m47s locally** and CI's runner is roughly twice as slow, so it failed or
passed according to how busy the runner was — including on commits touching
no RTL at all (`fb3e8b6` is Java and docs only, and failed; `0da41f1` has
the same RTL and passed). Worth recognising the signature: a formal
"failure" with no counterexample and a duration equal to the timeout is a
timeout.

Tried and rejected: pinning `jbcWrAddr`/`jbcWrData`, which under
`assume(!jbcWrEn)` cannot affect anything and so looked like 19 free bits
per step the BMC need not carry. It made the property **slower**, 2m47s ->
3m42s — extra assumes change the solver's search and here for the worse.
The note is left in the source so it is not re-attempted.

This property is worth its runtime: it is the one that pins the freeze
invariant behind the three cascading fetch bugs, and no whole-system sim
catches that class.
