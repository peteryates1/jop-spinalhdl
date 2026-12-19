# Item 59 — ~~the Colorlight i5 SDRAM build does not meet timing~~ — WITHDRAWN, it passes. I read the wrong line

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 59](../current-status.md#item-59).


**Raised and withdrawn 2026-08-24. There is no failure and no regression.** The
i5 meets its 40 MHz target and always did:

| i5 build | LUT4s | DP16KD | Fmax (final) |
|---|---|---|---|
| `89da8fb^`, 08-12 code | 9,364 (38 %) | 12 | **47.45 MHz PASS** |
| BRAM stage, 08-18 | 8,847 (36 %) | 40 | **48.62 MHz PASS** |
| current default, 08-24 | 13,318 (54 %) | 15 | **49.40 MHz PASS** |

**The error.** A nextpnr log contains TWO "Max frequency" lines per clock: an
estimate after PLACEMENT, and the real figure after ROUTING. In this design they
differ by 17 MHz --

```
line 195:  32.56 MHz (FAIL at 40.00 MHz)   <- post-placement estimate
line 488:  49.40 MHz (PASS at 40.00 MHz)   <- final, post-routing
```

-- and I grepped the first match every time. The Makefile already does it
correctly, `grep -E "Max frequency" ... | tail -1`, which is where the reporting
convention was available to be read.

**What survives, and is worth keeping.** The method cache default DID cost this
board area: 9,364 -> 13,318 LUT4s and 12 -> 15 DP16KD, the latter being exactly
2 KB -> 8 KB of JBC RAM (1 -> 4 blocks). But it cost NO timing -- 47.45 ->
49.40 MHz, slightly faster. So the i5 absorbed the change that broke the 4-core
Wukong and the 12-core EP4CGX150, which fits: it is a single-core build at 54 %
LUT, not a multi-core build at 90 %+.

**And the critical-path reading stands**: the post-placement path does start at
`jbcRamWord`, the JBC RAM output mux. That is a real property of the design on
this part, and the reason `jpcWidth` rather than `blockBits` would be the knob
if this board ever did need one.

**The lesson is not about the i5.** Three claims were built on one mis-read
line, each of which sounded plausible and reinforced the last: a board failing
timing, a regression to bisect, and recorded passes contradicted by the logs.
The prior reporting was right the whole time; the check that broke the chain was
being asked "are we sure we are correct and prior reporting is wrong?" -- at
which point the surviving PASS lines were sitting in the same files I had
already grepped.
