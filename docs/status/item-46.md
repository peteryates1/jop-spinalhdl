# Item 46 — ~~`formal-verification` fails intermittently — ALREADY FIXED (2026-08-15)~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 46](../current-status.md#item-46).


**Filed and closed the same day, 2026-08-18 — the fix predates the
investigation.** Recorded because the failure pattern is still visible in the
CI history and will otherwise be re-discovered.

`formal-verification` was the only failing job in **5** of the 20 CI failures
in the 200 runs to 2026-08-18 (31883019262, 31877585619, 31695840571,
31691895916, 31530822513), signature:

```
##   0:02:51  Checking assertions in step 5..
- formal_stall freezes jpc, jinstr and the dispatch address *** FAILED *** (5 minutes, 2 seconds)
  java.lang.Exception: SymbiYosys failure
```

No counterexample and no trace: the run died, the proof did not fail. It was
the SymbiYosys wall clock, then **300 s**. `6bce639b` (2026-08-15 12:54)
raised it to **900 s** with the reasoning written into
`BytecodeFetchStageFormal.scala` — *"a formal timeout should mean 'this
property has become intractable', not 'the runner was busy'."*

**The last formal-only failure was 2026-08-15 11:49, 65 minutes BEFORE that
commit, and there has been none since.** Confirmed independently here: the
property passes locally in **2 min 58 s** against a 900 s budget, and CI's
runner is roughly half the speed — so the headroom is real.

Lesson worth keeping: a `*** FAILED ***` whose only detail is a duration and a
backend exception is a resource limit, not a disproof. Check the configured
budget against the elapsed time **before** filing it as a bug — this item was
opened on the guess "timeout", corrected to "cause unknown" for lack of
evidence, and then closed on finding the budget in the source. Only the last
step involved reading the code.
