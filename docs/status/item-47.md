# Item 47 — ~~A push cancelled the nightly scheduled CI run — FIXED~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 47](../current-status.md#item-47).


**FIXED 2026-08-18.** `concurrency.group` was
`${{ github.workflow }}-${{ github.ref }}`. On `refs/heads/main` a push and the
nightly `schedule` share that group, and `cancel-in-progress: true` then lets a
push **kill an in-progress scheduled run** — which is what happened to
[32096717541](https://github.com/peteryates1/jop-spinalhdl/actions/runs/32096717541)
at 03:47 on 2026-08-18 (1 of 13 scheduled runs in the sample).

That is the expensive one to lose: several jobs are schedule-only precisely
because they are 60M-cycle Verilator runs too slow for every push, so a
cancelled nightly is a silent hole in exactly the coverage the comment above
`jvm-suite-sims` exists to protect. It reports as `cancelled`, not `failure`,
so nothing draws attention to it.

Adding `-${{ github.event_name }}` to the group separates them. Pushes still
cancel each other, which was the original intent.
