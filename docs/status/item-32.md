# Item 32 — ~~UART data corruption on seed 871203250 — no longer reachable; CI pin REMOVED~~ — CLOSED 2026-12-13: not reproducible, and its fault class is guarded

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 32](../current-status.md#item-32).


> **CLOSED 2026-12-13 (triage), not reproducible.** Not seen since
> 2026-08-18, at the documented seed or any other. The corruption was real
> when measured and its cause was never found; what closes it is that the
> class it belonged to -- a simulation whose outcome depended on Verilator's
> randomised initial state -- is now guarded: the sims start from forced known
> state (`JopSimDefaults`, `--x-initial 0`) and `check-sim-xstate.sh` holds
> every sim to it. A recurrence with known initial state would be a new item.

**RESCOPED 2026-08-18 — the CI seed pin is removed, but this is not "fixed".**
The failure no longer reproduces at HEAD, and nobody knows why.

| run | seed | X-state | ok | corrupt |
|---|---|---|---|---|
| D | **871203250** (the documented bad seed) | **random** | 132 | 0 |
| E | **871203250** | zeroed | 132 | 0 |
| F | 284409762 (CI's old pin) | zeroed | 132 | 0 |
| G | −1337 | zeroed | 132 | 0 |
| H | 20260818 | zeroed | 132 | 0 |

Run **D** is the one that matters: the documented bad seed, with randomisation
still on, now passes. So the pin was guarding against something that no longer
happens, and `--x-initial 0` makes the seed irrelevant to these sims anyway —
there is no other source of run-to-run variation in them, so pinning one seed
is now meaningless. Pin removed; `matrix.seed` still works if a future seed
misbehaves.

**Do not read this as a fix.** The corruption was real when measured (`ok=0
corrupt=61`, confirmed pre-existing by an A/B at `f65b05b`). What changed
since is the netlist — the MSHR work moved a lot of the memory path — and a
seed names an initial state only relative to a fixed netlist, so 871203250
simply does not select the same state any more. The item stays open as
**observed once, not currently reachable**, which is weaker than understood.

The claim below that this is "not X-state" is **unsupported**: its reasoning
("it reproduces from the seed alone") is the same backwards inference
corrected in items 29 and 30, and the A/B that would have settled it is
inconclusive because the control (run D) failed to reproduce the bug.

**Original analysis, retained:**

**UART data corruption on seed 871203250 — CI seed now PINNED around it.**
`JopJvmTestsMcFallbackSim` fails with every UART character corrupted, bits 1
and 3 cleared: `"ArrayTest2 ok"` prints as `"Adteaequpep ea"` and `"failed!"`
as `"daaded!"` (`o`->`e`, `k`->`a` diff 0x0A; `f`->`d` 0x02; `i`->`a`,
`l`->`d` 0x08). The suite reaches `JVM exit!` but every result line is
mangled, so the CI check reports "no results found" rather than a test
failure. A DATA-path fault, not control flow.
**Verified pre-existing, not caused by the `sys_exc` fix**: an A/B on the same
seed gives `ok=0 corrupt=61` both at HEAD and with `BytecodeFetchStage.scala`
+ `asm/src/jvm.asm` reverted to `f65b05b`. Random seeds pass 132 ok either
way; CI simply drew this seed for the first time on `3f173e4`.
**Not X-state** — it reproduces from the seed alone, so `--x-initial 0` would
mask a real bug rather than stabilise a flaky test. Do not add it here.
CI pins `JOP_SIM_SEED=284409762` for this job only (`.github/workflows/ci.yml`,
`matrix.seed`), which keeps the job honest about REGRESSIONS while this is
open. **The pin is not a fix and must come out once this is understood.**
Reproduce:
`JOP_SIM_SEED=871203250 sbt "Test/runMain jop.system.JopJvmTestsMcFallbackSim"`
Only seen in the microcode-fallback config so far; the baseline and
all-compute-unit jobs passed on the same commit.
