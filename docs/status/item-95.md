# Item 95 — ~~The README promises 13 simulations; CI watches a different set~~ — DONE 2026-08-30

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 95](../current-status.md#item-95).


Found by pointing a cold agent — no project context, no memory, a fresh clone
from GitHub — at README.md and asking it to build the project and show it
working. It reached `Hello World!` in about 45 s, so the headline path is
sound. Then it found four broken simulations (items 96-99), and the reason
they were all still broken is this item.

**None of the four is in CI, and three were mentioned nowhere in this
document.** The README advertises 13 simulation and test commands; CI runs
`testOnly jop.core.* jop.io.* jop.pipeline.* jop.memory.* jop.ddr3.*
jop.config.* jop.sim.*` plus a JVM-suite matrix. Those two sets are not the
same, and **the difference between them is precisely where the rot is**.

Same shape as the flash microcode nobody built and the PLL tests that
`assume`d themselves into silence: nothing was watching, so nothing said
anything.

**DONE 2026-08-30.** `.github/scripts/run-readme-walkthrough.sh` extracts the
fenced block under "### Build and Run Simulation" from README.md and executes
it. **One CI job calls it: `readme-walkthrough` runs steps 1-8 on every push**
(~13 min). It was two jobs until 2026-09-09 — a nightly `readme-walkthrough-long`
carried step 8, which took 25-50 minutes on a 128 KB heap. Item 147 cut step 8 to
~1 minute, at which point the "long" job ran 4m15s against this one's 12m37s and
both rebuilt steps 1-3 to get there, so it was absorbed.

**The sync problem is solved by construction, not by discipline.** Listing the
commands in the workflow would create two lists that drift apart -- the same
defect this project keeps finding in itself, a constant outliving whatever it
was copied from. There is ONE list, in the README, and CI runs it.

**It found a defect on its first run**, one that had survived two cold-newcomer
walkthroughs: step 2's `sbt compile` executed in `asm/`, because step 1 leaves
you there and step 2 only said "from project root" in a COMMENT. It reported
success while compiling none of the HDL, then self-healed because the later
runMain steps compile from the root. Both agents missed it by running the
commands sensibly rather than literally. **An executable README is stricter
than a careful reader**, which is the point.

Covers the SIMULATION section only. The FPGA section cannot run in CI, so
hardware stays with newcomer runs and the bench.

Related: a seventh symptom of the same class was fixed at the same time — the
documented simulations load `.jop` files that no documented build step
produced. See `java`'s `test-apps` target.
