# Item 88 — The CI formal failure was a build cache, not a proof

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 88](../current-status.md#item-88).


The 2026-08-26 push failed `formal-verification` with **"The job has exceeded
the maximum execution time of 45m0s"**. Every other job passed. It reads as a
formal regression and was reported as one.

**It was neither the push nor the proofs.**

The push touched 41 files -- docs, FPGA Makefiles and `.qsf`s, four
config/generator Scala files, `JopTopVerilog`, one config test. **No RTL, no
formal test, no microcode, no CI config.** The formal suites instantiate
`jop.core.*` / `jop.memory.*` / `jop.io.*` components, none of which changed, so
the job's inputs were byte-identical to the previous green run.

Re-running the same commit reproduced it exactly, which ruled out the first
hypothesis (SMT nondeterminism) -- and the job log then gave it away:

| | green run 03:55 | failing run 14:01 |
|---|---|---|
| first `Run sbt` | 03:55:28 | 14:01:52 |
| next `Run sbt` | 03:56:04 (+36 s) | **14:30:54 (+29 min)** |
| `Building ...` lines | **1** | **307** |
| proof window | ~19 min | ~15 min, then killed |

**The yosys cache HIT -- 290 MB restored -- and `make install` rebuilt yosys
from source anyway**, 27 minutes of it, reaching 88 % before the wall. The
re-run did the same: 318 `Building` lines, 25.5 minutes. The proofs never got
their ~19 minutes and were killed mid-flight with z3 still running.

**Why caching the build tree can never work here.** `make install` re-derives
`kernel/version_*.cc` from the git state, which a restored tree does not
reproduce, so everything downstream is stale on every restore. Fixed by caching
the **installed** tree instead (`make install DESTDIR=...`, restore with
`cp -a`): the install output is a handful of files with no build rules behind
them, so restoring it cannot trigger a rebuild.

**And the budget was always too small for a cold cache.** 25 min build + 19 min
proofs + setup does not fit in 45, and GitHub evicts a cache after 7 days
without a hit -- so any quiet week brings the cold path back, presenting as a
formal timeout rather than as a build cost. Raised to 75.

**What made this expensive to diagnose** is that the job-level wall reports
nothing about what was slow. The project already knew the shape of this: the
comment on `BytecodeFetchStageFormal.withTimeout(900)` says a formal timeout
"should mean 'this property has become intractable', not 'the runner was
busy'". That lesson was applied per-proof and never reconciled at the job level
-- **the per-proof timeouts sum to 400 minutes against a 45-minute budget**, and
twelve of the twenty-three suites set no timeout at all. So the wall always
wins, and always anonymously.

**Still open:** splitting `formal-verification` so a genuine blowup names its
suite. Runtime is dominated by four deep suites (`CacheToMigAdapterFormal` alone
was 540 s, 47 % of the job); the other ~18 finish in about two minutes and would
gate a push far faster.
