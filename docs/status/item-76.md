# Item 76 — the 4-core BRAM SMP stall is gone, cause unknown

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 76](../current-status.md#item-76).


`ep4cgx150BramSmp` exists to bisect a failure: at 4 cores SmpGcTest passed in
simulation on both memory models but STALLED on the board with one core starving
deterministically, and its comment concluded *"the remaining difference is
silicon itself."* Built and run for the first time under the new tree on
2026-08-26:

| clock | timing | hardware |
|---|---|---|
| 50 MHz | **MET +1.906 ns** | **`SMPGC OK`, 4 cores** |
| 60 MHz | VIOLATED −0.629 ns | also prints `SMPGC OK` -- NOT a verification |

**The stall does not reproduce.** Something fixed it between then and now and
**which fix is not established** -- the plausible candidates (the CmpSync
reentrancy fix, the GC work) were never tested against this preset.

**Timing closure was the obvious explanation and it is REFUTED.** The preset
defaulted to 60 MHz, which misses by 0.629 ns, and an unclosed design starving
one core is exactly the right shape of story. So the violated build was run
deliberately (`--allow-violated`) and it passes too. One run each -- enough to
kill the hypothesis, not enough to certify the 60 MHz build, which the log
records as `timing=VIOLATED!OVERRIDDEN` and `NOT A VERIFICATION`.

The default is now **50 MHz**, which closes. The 4-core critical path REVERSES
direction relative to the single-core BRAM presets: it runs from core 3's
`BmbMemoryController.addrReg` INTO the shared `BmbOnChipRam` port-A address and
write-enable registers -- four cores arbitrating for one on-chip memory, not the
read-data path out of it (item 71).

**Do not treat this preset as still demonstrating the original defect.**

## Gotcha — `JOP_PRESET` must carry the SAME arguments as `CFG`

Building the Java tree with `JOP_PRESET="ep4cgx150BramSmp"` while the RTL was
built with `CFG="ep4cgx150BramSmp 4 50"` puts the `.jop` under
`build/ep4cgx150BramSmp/` and the bitstream under
`build/ep4cgx150BramSmp-4-50/`. Both commands succeed. `hw_verify` then reports
no image, and the near-miss is worse: a bare preset RESOLVES (to the argument
defaults), so the app tree is built against a different configuration than the
hardware without anything failing.

`BuildLayout` keys on the invocation precisely so two configurations cannot
collide; it cannot help when the operator hands the two halves of one build
different invocations.
