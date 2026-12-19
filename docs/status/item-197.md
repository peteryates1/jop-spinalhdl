# Item 197 — ~~Without a stack cache, one large frame near the limit wraps SP into the microcode scratch: no StackOverflowError, a hang~~ — CLOSED 2026-12-06: 512 words by default, a margin that holds, and a GC root port that reaches it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 197](../current-status.md#item-197).


**Found 2026-12-06** answering "can we keep 16 slots reserved and have 176
usable". **Red in simulation** (`JopJvmTestsBramSim`, `ep4cgx150Serial`
image).

The non-cache stack is one 256-word RAM with an 8-bit SP; `spOv` is the level
`sp >= stackOverflowThreshold` = 239, leaving 16 words. But the invoke
microcode (`jvm_call.inc`) moves SP up by the callee's `varcnt` (locals minus
args, a 5-bit field: up to 31) in ONE `stsp`, then pushes the 5-word frame. A
call made with SP at 225-238 into a method with enough locals lands SP past 255,
which wraps to the bottom of the RAM -- microcode variables 0-31 and constants
32-63. SP never reads >= 239, so no overflow is raised, and the frame and the
callee's locals are written over the microcode's scratch.

| `jvm.SpOvWrap`: climb to SP >= 227 with small frames, then call | result |
|---|---|
| a method with 31 locals (the test) | `BigFrameOverflow`, then nothing for 60M cycles: **FAIL: no StackOverflowError reported** |
| control: the same climb, a method with 8 locals | `Uncaught exception: StackOverflowError` at 0.86M cycles: PASS |

Only the wrap differs. Operand-stack growth moves SP one word at a time and
always crosses 239 visibly; only the `stsp` jump can skip the 239-255 window.

**Who is hit:** every core with no stack cache (multi-core DDR3, DDR2, SDR
boards without `useStackCache`) running ordinary Java that recurses near the
limit into a method with 18+ locals. A deeper RAM (`ramWidth = 9`) moves the
window, not the hole: the same jump wraps at 511.

**What a fix needs** (none chosen): a margin of at least 31 + 5 + a few (~40
words, so ~152 usable of 192), or the overflow compare made on the
un-truncated value `stsp` writes (the 32-bit TOS) plus a write guard so the
wrapped frame never reaches scratch, or `ramWidth = 9` with the larger margin.

**Failing test:** `jvm.SpOvWrap`, judged by `SimVerdict.fatalStackOverflow`
(`JopJvmTestsBramSim JvmTests SpOvWrap`). Not in CI at 256 words: it is red
there.

**Progress 2026-12-06 -- a deeper non-cache stack, with a margin that holds.**
`stack=<words>[/<margin>]` (a preset switch, like `methodmax=`; `StackOverride`)
sets `ramWidth`; from 512 words up the margin is 64 (`JopCoreConfig.
stackOverflowMargin`), a smaller share of a bigger RAM. `Const.STACK_LIMIT`
(new) is the spOv threshold, so `SpOvWrap` climbs to the real limit at any
size; `GC.STACK_RAM_WORDS` is `Const.STACK_SIZE`, not 256.
`JopJvmTestsBramSim` takes the switch as a third argument and links the image
built with `JOP_PRESET="ep4cgx150Serial stack=N"`.

| `JopJvmTestsBramSim`, no stack cache | result |
|---|---|
| `SpOvWrap`, 512 words, margin 16 (`stack=512/16`, red) | hang, 60M cycles: **the same wrap, at 511** |
| `SpOvWrap`, 512 words, margin 64 | StackOverflowError reported, 0.87M cycles: PASS |
| `SpOvWrap`, 1024 words | reported: PASS |
| DoAll, 512 / 1024 / 256 (default, unchanged) | 68/68 each |
| DeepAll, 512 / 1024 | `DeepRecursion` overflows, reported cleanly -- it needs ~1000 words |
| **DeepAll, 2048 words** | **4/4**: SP to ~1011, deep GC scan, deep throw, deep `rdIntMem` |

Found on the way, both widths fixed: `JopCore.io.debugRamAddr` and
`JopCluster.gcRootRamAddr` were hardcoded 8 bits (elaboration failed at
`ramWidth = 9`). **And a real limit, now guarded:** the cross-core GC root
port's index is `Sys.rootSel(7 downto 0)` and `GC.rootRead` masks
`index & 0xff`, so on a MULTI-core cluster with no stack cache a stack above
256 words would be scanned modulo 256 -- roots missed, live objects
collected. `JopCluster` now refuses `cpuCnt > 1` with `ramWidth > 8` and no
stack cache until `rootSel` is widened.

Unit: `StackDepthTest` (sizes, margins >= 31 + 5 from 512 up, refusals,
`Const.STACK_SIZE`/`STACK_LIMIT`). CI: `SpOvWrap` at 512 and DeepAll at 2048
in the deep-stack DoAll-matrix entry.

**On hardware, A-E115FB (Cyclone IV E, `ae115fbDdr2`, single core), 2026-12-06.**
A control build at the same HEAD and a `stack=512` build, one seed each:

| | control (256) | `stack=512` |
|---|---|---|
| stack RAM | 256x32, 1 M9K | 512x32, **2 M9Ks** |
| M9Ks total | 214 / 432 | 215 / 432 |
| logic elements | 28,833 | 28,894 (+61) |
| JOP clock (`pll1|clk[0]`) setup slack, slow 100C | +0.684 ns | +1.108 ns |
| worst hold, any clock | +0.085 ns | +0.116 ns |

No measurable timing cost: the 512 build is the better of the two on one
seed, i.e. within placement noise. `hw_verify ae115fbDdr2 stack=512` DoAll
**3/3, 68/68 each, timing MET**. `SpOvWrap` on the board: `BigFrameOverflow
Uncaught exception: StackOverflowError`, `JVM exit!` -- right; hw_verify scores
it FAIL only because `--expect-text` rejects any uncaught exception.

**CLOSED 2026-12-06 -- 512 words is the default** (`JopCoreConfig.ramWidth = 9`,
the user's choice over a 40-word margin at 256). `stack=256` restores the
original stack AND its 16-word margin, so the hole remains there, opt-in.

**The default exposed a second defect, multi-core only: the GC lost deep
roots.** The cross-core root port (`Sys.rootSel`) carried an 8-bit stack index
and `GC.rootRead` masked `index & 0xff`, so a collector reading another core's
512-word stack read it modulo 256. `SmpGcTest`'s STACKROOT probe now runs DEEP
when the stack has no cache and is over 256 words -- core 1 recurses past
word 300 before taking the only reference -- and `JopIhluGcBramSim` (2 cores,
no stack cache) now fails on STACKROOT LOST:

| `JopIhluGcBramSim` | probe SP | result |
|---|---|---|
| 256 words (control) | 99 | OK, PASS |
| 512 words, 8-bit index (guard disabled for the run) | 309 | **LOST** (magic 15789, not 0x5A5A0FFF): **FAIL** |
| 512 words, 16-bit index | 309 | OK, PASS, 10 minors, 192 verified |

The fix: `rootSel` is 22 bits, index bits 15..8 in 21..14 (existing fields
unmoved, so an index below 256 encodes as before); `JopCluster` builds the
index as `rootSel(21 downto 14) ## rootSel(7 downto 0)` at `ramWidth` bits;
`GC.rootRead` sets the high byte. The temporary guard refusing multi-core above
256 words is gone.

**Regressions on the default (512):** DoAll 68/68 (`JopJvmTestsBramSim`),
`SpOvWrap` PASS, cached `wukongDdr3` DeepAll 4/4 and `SpOvAll` 1/1 (the
stack-cache path only widens its port types), unit tests 572/572
(`jop.config/pipeline/io/sim/generate`), `SysFormal`/`StackStageFormal` pass.

**Multi-core on hardware at the 512 default, 2026-12-06** (after the push,
`1617cb23`, whose CI went 12/12):

| board | build | `SmpGcTest` (all cores) | DoAll |
|---|---|---|---|
| Wukong DDR3, `wukongSmp 4` | WNS +0.016, WHS +0.045 ns; 54 RAMB36 + 19 RAMB18 | 2/2 `SMPGC OK`, STACKROOT OK at core 1 SP 309 | 3/3, 68/68 |
| A-E115FB DDR2, `ae115fbDdr2Smp 2` | seed 5: +0.140 ns (JOP clock), worst +0.086; 234 M9Ks (+2) | 2/2 `SMPGC OK`, STACKROOT OK at SP 309 | 3/3, 68/68 |

So the cross-core scan reads a root above word 256 on both vendors' boards.

**The A-E115FB 2-core's timing is seed-bound, not stack-bound.** JOP-clock
setup slack, slow 100 C, control at the same HEAD with `stack=256`:

| seed | 256 words | 512 words |
|---|---|---|
| 1 (default) | +0.390 | -0.105 |
| 2 | +0.019 | -1.447 |
| 3 | +0.104 | +0.550 |
| 5 | -- | +0.140 |

Both failing 512 seeds fail on ONE path, and it is not the stack: core 1's
`BmbMemoryController.addrReg` -> `LruCacheCore.cmdFifo` (a LUT-RAM FIFO); no
`StackStage` node is among the ten worst at either seed. The same design at
256 missed on the default seed too at item 181 (-0.210, which is why item 181
ran seed 5). The extra M9K per core moves placement; the weak path is the
cache's command FIFO. A seed is still needed for this preset; a fix for that
path is its own question. Evidence: `build/item197-hw/` (seed projects,
`seed1-output_files`).

**Colorlight i5 (ECP5, `colorlightDbI5Sdram`, open-source flow), 2026-12-07.**
A 256 control from the same HEAD (`stack=256`) and the 512 default, nextpnr
seeds 1-8 each (ECP5 Fmax swings with the seed, item 175), target 40 MHz:

| | 256 words | 512 words |
|---|---|---|
| Fmax over seeds 1-8 | 47.20-54.42 MHz, mean 51.15 | 50.36-53.96 MHz, mean 52.07 |
| DP16KD | 19 / 56 | 19 / 56 -- 512x32 fits the one block 256x32 used |
| LUTs (TRELLIS_COMB) | 13,165 | 13,314 (+149) |

No cost. On the board (seed 1, 50.58 MHz): DoAll **3/3, 68/68**; `SpOvWrap`
`Uncaught exception: StackOverflowError`, `JVM exit!`.

**Not covered:** other presets' hardware builds (EP4CGX150 cannot be loaded:
no blaster), the i9+. Xilinx holds 512 words in the block a 256-word stack
already used (Wukong above); Cyclone IV takes one more M9K per core.

**Guard:** `StackDepthTest`; in CI's deep-stack entry `SpOvWrap` (default),
`JopIhluGcBramSim` (STACKROOT, default) and DeepAll at `stack=2048`; every
DoAll sim now runs at 512.
