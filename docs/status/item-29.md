# Item 29 — ~~`BytecodeFetchStage: JumpTable integration` is flaky in CI — FIXED~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 29](../current-status.md#item-29).


**FIXED 2026-08-18 — Verilator X-state. Same root cause as items 30 and 32.**
The analysis below was correct in every particular and stopped one step short:
"randomised post-reset state" *is* the answer, and the fix is to stop
randomising. `TestVectorUtils.simWave` now applies `--x-initial 0`, so every
unit test built on it starts from zero, as an FPGA does.

Closed A/B on the original failing seed, local Verilator 5.032:

| X-state | seed 360571106 | result |
|---|---|---|
| randomised (old behaviour) | 360571106 | **FAILS** — `1868 did not equal 550`, byte-identical to CI |
| zeroed, `--x-initial 0` (new default) | 360571106 | **PASSES** |

The seed is now **pinned in the test as a regression guard**, not removed: it
is a known-adversarial seed, so if anyone drops the flag this test is the
alarm. Check the guard still bites with
`JOP_SIM_XINIT=random sbt 'testOnly jop.pipeline.BytecodeFetchStageTest -- -z "JumpTable integration"'`.

The register that actually powers up dirty is still worth an `init()` — see
the note under item 30 on why zeroing is a floor, not a ceiling.

**Original analysis, retained:**

**`BytecodeFetchStage: JumpTable integration` is flaky in CI
failure is seed-dependent.** It broke the 2026-08-08 push and a rerun of the
*same commit* passed, so it is not a regression. Reproduce on demand:

```scala
// BytecodeFetchStageTest.scala:161
bcfSimConfig.compile(createDut(jbcData)).doSim(seed = 360571106) { dut =>
```

gives the CI failure exactly — `1868 did not equal 550, NOP should map to
0x226, got 0x74C`. `0x74C` is `entries[0xEC]`, and `0xEC` is an *undefined*
bytecode (the highest address in the table, the not-implemented handler), so
the DUT sampled an undefined bytecode rather than byte 0/1/2 of the test ROM
— randomised post-reset state, not a mis-timed read. Adding a settle cycle
does **not** fix it (tried; identical failure), so the cause is upstream in
what the JBC RAM or `jpc` hold after reset.

Ruled out, each of which looks plausible until checked: stale generated
artifacts (`asm/generated/` is gitignored and CI rebuilds it, but
regenerating locally with CI's exact `make && make serial && make
flash-altera` gives **byte-identical** output); parallel test collisions
(`build.sbt` sets `Test / parallelExecution := false`).
