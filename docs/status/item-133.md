# Item 133 — ~~stack cache: stack walkers served from the spill region~~ — CLOSED 2026-10-02, every arm hardware-validated

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 133](../current-status.md#item-133).


**CLOSED 2026-10-02.** The last arm, the RT context switch, passes on hardware:
`jvm.ThreadAll` 3/3 on the Wukong DDR3, a thread 896 words deep switched out from
its deepest frame and back with its locals intact ([item 160](../current-status.md#item-160), which
also fixed the decode-command defect that run exposed). Every arm below is now
green in simulation AND on the board. Guards: `jop.pipeline.StackCacheArAccessTest`
(served read/write, the region-edge fault, the straddling bank, a far local's
cost), `jvm.DeepIntMem`/`DeepGc`/`DeepThrow` in `jvm.DeepAll`, `jvm.ThreadAll`,
`StackCacheDmaFormal`, `DecodeStrobeStallTest`. Left behind, as records rather than
open defects: the critical-path margin it created ([item 162](../current-status.md#item-162)), and the
multi-bank `setSP` walk's transient duplicate bank (below, "measured but not a
defect").


**2026-10-01 (later) — FIXED IN SIMULATION: a stack access the resident window
does not cover is now served from the spill region.** Three defects, each proved
red first.

**1. The original defect — AR-addressed access.** Fixed by serving the word
where it lives, NOT by rotating. Rotation was tried twice (driven from
`selRda`/`selWra == 101`, then latched at `enaAr`) and both were measured worse
(maxSp 11505; 565 fills and maxSp 65462) and reverted. Reading the FSM explains
both: the target is `activeBase -/+ bankSize`, one bank from the ACTIVE bank
rather than the bank that missed, so a word several banks down is unreachable;
and an upward rotation zero-fills, which is wrong once the window has been dragged
below SP for a walker. The fix is a second small controller beside the rotation
FSM that moves ONE word between the spill region and a register through the
stack DMA (`StackCacheDma.single`), stalling the pipeline like a rotation. A read
retries once the word is in `rdAroundData`; a write is caught in the cycle it
happens and parked. Coherent because a non-resident word's current value is in
the spill region. Design: `docs/architecture/stack-cache.md`.

| test | before | after |
|---|---|---|
| `jvm.DeepIntMem` — `rdIntMem`/`wrIntMem` of a word in an evicted frame | `d5 rw+` control, then **`RW-` at d60 (SP 651), d70, d100** — read 0, write lost | all `rw+` |
| `jvm.DeepGc` — live object held only in an evicted frame, full GC from depth | controls `g5+ n100+`, **`g70- g100-`: the object was collected** | all `+` |
| `jvm.DeepThrow` | d58, d60 failing (d58 "Uncaught exception") | **every rung, d40-d100** |
| `StackCacheArAccessTest` (RTL: StackStage + StackCacheDma + RAM) | read-around 0x00000000, write-around left the spill copy at 0 | green |

**THE COLLECTOR DEFECT IS THE WORST OF THEM.** `GC.getStackRoots`/`getYoungRoots`
scan the collector's own stack with `rdIntMem`, so on every stack-cache build a
collection started more than ~60 frames deep missed every root in the evicted
frames and freed live objects. In the red run the same scan also freed
`DeepAll.main`'s own `tc` array: the program then printed `DeepAll done` having
silently skipped `DeepThrow` — heap corruption changing control flow, with no
exception anywhere.

**2. Found by the fix's own test: `f_athrow`'s tail runs with VP far ABOVE SP.**
With the reads fixed, d58 passed and d60 still failed — now with "Uncaught
exception" printed twice. `f_athrow` ends `setSP(fp+4); unlock(0); return t`, and
from d60 on its own frame sits past the initial window. `rotNeedVp` then rotated
the window back UP for VP, and an upward rotation zero-fills, so `t` read back as
0. VP now drives rotation only while `vp0 <= smuxSignal` (the case it was built
for, a frame straddling the window base — always a downward fill), and a local
above SP that the window does not cover is served like an AR access. The new d100
rung (VP and SP more than a window apart, so no window placement covers both)
passes.

**3. Found by asking where the region's edge is: the last bank STRADDLES it.**
Banks sit at `64 + 192k`; the region is 8192 words, which 192 does not divide, so
the bank at [8128, 8320) straddles the end at 8256. A dirty spill of it wrote 64
words past this core's region — into the base of the next core's stack, or, for
core 0 at the top of memory, wrapped to the bottom. NO OVERFLOW NEEDED: SP in
[8128, 8240) is legal and below the spOv limit. Red: *"128 DMA transfers past the
region's end (byte 4096)"* on a 1024-word test region. Every bank transfer is now
clipped at the edge. And an AR or local address past the region now raises
EXC_SPOV instead of being served — a write-around there would be the same
corruption by another route.

**Regression, all green:** `DoAll` on `JopJvmTestsStackCacheBramSim` **68/68**
(it needs an 80M-cycle cap now — the hardwired 30M stopped it in `MathTest`; the
cap is the third argument) with 0 accesses served and the resident set always
contiguous; `StackCacheFlushTest` 4/4; `MicrocodeParkLoopFreezeTest` all;
`StackCacheDmaFormal` 7/7, including a new "single-word transfer never writes a
bank" proved able to fail by mutation; `JopSmpStackCacheSdramSim 2` (SMP with
the cache, the one regression where the region's edge is live) PASS, STACKROOT
over 6 minor GCs, 0 lost. `jvm.DeepAll` serves 1,149 reads and 9 writes (the sim
prints both). A non-cache build generates IDENTICAL Verilog: the full
`ep4cgx150Serial` top, diffed against HEAD with SpinalHDL's line-number-derived
names normalised, 0 lines.

**Measured but not a defect:** the contiguity guard reports 6,936 cycles in
`DeepAll`, none before `DeepThrow` — the rotation FSM's one-bank-at-a-time walk
on a multi-bank `setSP` jump holds a duplicate bank for a while. Worked through
by hand as unobservable under stack discipline (the duplicate is a clean refill of
words above the new SP); a target computed from the window's ends would remove
it. Not done.

**HARDWARE, 2026-10-02 — Wukong DDR3 (`wukongDdr3`: single core, stack cache,
generational GC, 100 MHz), `hw_verify.py`, reprogrammed before every run:**

| bitstream | timing (post-route) | LUTs / regs | `DeepAll` | `DoAll` |
|---|---|---|---|---|
| **fixed** (`08b19a5`) | MET, WNS +0.131 ns, WHS +0.058 ns | 12,974 / 11,575 | **4/4** — every rung of all four tests (3 runs, then 1 more on a rebuild after the control) | **68/68** |
| pre-fix CONTROL (`19b2369`'s RTL) | MET, WNS +0.107 ns, WHS +0.055 ns | 12,697 / 11,452 | **FAIL**: `DeepIntMem ... d60s652RW- d70s742RW- d100s1012RW-`, `DeepGc g5+ n100+ g70- g100-`, then `DeepAll done` with `DeepThrow` never run | — |

Same board, same image (download checksum `0x6d806016` in both), so the
difference is the RTL. The control reproduces the simulation's red run exactly,
INCLUDING the silent skip: on silicon too, the collector freed `DeepAll.main`'s
own array and the program went on to report itself done. The fix costs 277 LUTs
and 123 registers on this build (+2.2 %), and timing is met either way.

**STILL OPEN:** the RT context switch on hardware. In simulation it passes
since 2026-10-02 (`jvm.ThreadAll` phase 2, via [item 160](../current-status.md#item-160)).

---

**2026-10-01 — `f_athrow` IS BROKEN ON A DEEP STACK, red-proved in simulation with
a measured threshold. This is the item's ORIGINAL defect, and the vehicle is
`jvm.DeepThrow` in DeepAll.**

| arm | measured bottom SP | result |
|---|---|---|
| shallow throw, depth 20 | ~248 | **pass** |
| deep recursion, NO throw, depth 120 | ~1168 | **pass** |
| throw at depth 40 | **466** | **pass** |
| throw at depth 55 | **601** | **pass** |
| throw at depth 58 | **628** | **FAIL — "Uncaught exception"** |
| throw at depth 60 | **646** | **FAIL — garbage output** |
| throw at depth 100 | ~984 | **FAIL — mis-resume: skipped the rest of its own frame** |

**Two controls bound it.** Throwing works (shallow passes) and recursing that deep
works (deepNoThrow at depth 120 passes, deeper than every failing throw). Only the
COMBINATION fails. The resident window is stack words 64..639.

**THE CROSSING IS BELOW 639, and the reason matters:** `f_athrow` is itself a Java
method (`JVM.java:737`) and calls more Java inside the unwind
(`f_instanceof`, :768), so the unwind runs with SP ABOVE the throw point. That
higher SP rebases the window and pushes the LOW frames — the ones being unwound —
out of residency. So the threshold in terms of the throw site's SP sits somewhere in
(601, 628], not at 639. Do not quote 639 as the trigger depth.

**THREE DISTINCT SYMPTOMS, all consistent with reading zeros for `pc`/`mp`:** the
handler search finding nothing ("Uncaught exception"), resuming into nonsense
(garbage on the UART), and resuming mid-frame (depth 100 printed its entry marker
and never its exit marker, yet the next arm ran).

**MECHANISM, established in RTL independently of this test** (and confirmed by four
adversarial passes that failed to refute it):
`JVM.java:745-748` reads each frame's pc/vp/cp/mp with `Native.rdIntMem`, which is
`star / nop / ldmi` (`asm/src/jvm.asm:2190-2193`). `star` is 0x01a and latches AR.
Rotation is driven by `smuxSignal`, and `selSmux = 3` — the only case routing an
ADDRESS rather than SP — is selected solely by `stsp`, 0x01b
(`DecodeStage.scala:397`, `when(ir === B"10'b0000011011")`). AR appears NOWHERE in
`StackStage.scala:700-1000`. So the read does not rotate: it returns `ramDout := 0`
(`:511`, the mux default), the matching write is dropped (`:622-631`), and `spOv` is
keyed on `sp` alone (`:1215-1222`) so nothing faults.

**WHY IT WAS NEVER SEEN.** `AthrowTest` throws two frames deep, so SP stays far
inside the window and the whole stack is resident — the unwind is correct there and
always has been.

**TWO ERRORS OF MINE EN ROUTE, both caught by the controls rather than by
reasoning, and worth recording because they are the same error twice:**
- The first `DeepThrow` wedged, and I read that as reproducing the defect. The arm
  markers showed it wedging in the NO-THROW control, before the unwind was reached:
  its frames were wider (two params, three locals vs `deepSum`'s one and two) and at
  200 levels it reached maxSp 21410, past this sim's 16,384-word private spill RAM,
  so it corrupted memory off the end. Without that control it would have been
  reported as an `athrow` reproduction.
- The sweep's "inside the window" point was computed at ~5 slots/frame. The real
  figure is 9.0, measured from two passing points (466 at d40, 601 at d55), so that
  point was at SP ~984 and already outside. **Both errors were asserting a quantity
  instead of measuring it**; the test now reads `Native.getSP()` at the deepest
  frame and prints it before throwing.

Also: adding two `System.out.print` markers moved maxSp from 21410 to 1905 — the
method-cache placement sensitivity this item already records, now reproduced in a
third app.

**NOT YET ON HARDWARE.** This is simulation; item 133's history has sim and hardware
disagreeing in both directions. Unlike the startup fault this should reproduce
deterministically, so one run on a stack-cache board settles it.

**STATUS AT 2026-09-30 — read this before the journals below.** The journals run
chronologically and several of their early conclusions were later refuted by
measurement; this table is what survives.

| | state | evidence |
|---|---|---|
| fetch freeze destroyed pending branch targets (`brdly`, `jpdly` not held) | **FIXED** | cycle trace, red -> green in sim, hardware 6 of 7 -> 0 of 13 on the image where it dominated; guarded by a freeze-transparency property that red-proves the old bug at 2 of 24 phases |
| microcode latched one mis-read into a permanent hang (`bz cpu0_load` into a loop with no exit) | **FIXED**, one ROM word | hardware 35 % -> 0 of 40 gc-first (95 % UB 7.2 %), p = 1.5e-3, `SmpGcTest` 3 of 3, and the mitigation's own escape route (early boot) measured absent 0 of 34 |
| `DeepRecursion` returning the wrong value | **PASSES** | `JopJvmTestsStackCacheBramSim`, maxSp 1905, 20 spills / 10 fills. Repaired by the September stack-cache work, NOT by the freeze fix — a control with the fix removed is identical |
| victim bank chosen by index, leaving a non-resident hole | **FIXED** | 2026-09-15 |
| `spOv` dangling; spill region unbounded | **FIXED** | 2026-09-15, red-proved on `jvm.DeepAll` |
| DDR2/DDR3 reserving a spill region with no stack cache | **FIXED** | 2026-09-24, confirmed in generated RTL, 256 KB recovered at 8 cores |
| multi-bank + rotation flush coverage | **VALIDATED** | sp 1171, three banks + rotation, 15 of 16 runs post-fix |
| the underlying transient that starts it | **SPLIT OUT to [item 161](../current-status.md#item-161)** 2026-10-01 | Symptom fixed twice over and measured absent; cause unknown, five hypotheses eliminated. Filed separately so that two concrete unfixed defects in this item are not queued behind a latent one with no observable effect |
| **AR-addressed stack access does not rotate** | **FIXED in sim 2026-10-01 — served from the spill region, not rotated** (see the top of this item). Was: OPEN — the item's original defect, re-confirmed 2026-09-30 | `selSmux = 3` is selected ONLY by `stsp` 0x01b (`DecodeStage.scala:397`); `rdIntMem`/`wrIntMem`/`int2extMem`/`ext2intMem` all use `star` 0x01a -> AR (`jvm.asm:2190-2193`, `:2230-2233`, `:2269-2272`), and AR appears NOWHERE in `StackStage.scala:700-1000`. Non-resident read returns 0 (`:511`), write dropped (`:622-631`), `spOv` keyed on `sp` alone (`:1215-1222`) so nothing faults |
| `f_athrow` unwind reads zeros below the window | **FIXED in sim 2026-10-01**, `jvm.DeepThrow` d40-d100 green; it also needed the VP > SP fix. Was: OPEN, TEST NOT YET WRITTEN | `JVM.java:742-819` walks `fp` down with `rdIntMem(fp+1..fp+4)`; wrong once `maxSp >= 640`. `AthrowTest.java` exists but is FLAT, so it never exceeds 639 — which is why this never showed |
| RT context switch save/restore is wrong above the window | **PASSES in simulation 2026-10-02** — `jvm.ThreadAll` phase 2, a thread 896 words deep switched out from its deepest frame and back. It needed [item 160](../current-status.md#item-160)'s fixes too: the save area, and decode commands that a stall re-issued (`int2extMem` overwrote the program image). Was: MECHANISM FIXED with the AR path 2026-10-01; TEST BLOCKED by item 160 | Mechanism established: `int2extMem`/`ext2intMem` use the same `star` -> AR addressing, and `jvm.DeepThrow` has now confirmed that mechanism empirically for `f_athrow`. The TEST cannot run because a single `RtThread` needs 262 KB against 234 KB free — measured, `ThreadAll` reports INCONCLUSIVE |
| `prefillThreshold` | **CLOSED 2026-10-01 — deleted** | It was a leftover constant, not a missing feature: the demand path repairs every miss correctly, spilling a dirty victim and filling from memory (`:846-860`) with `rotBusy` freezing fetch and decode (`JopPipeline.scala:204-205`). Prefill would have been a latency optimisation only. Removed rather than left, because a declared threshold nothing reads reads later as a mechanism that exists |

**THE ITEM IS WIDER THAN THE 2026-09-29 VERSION OF THIS TABLE SAID.** Two real
defects found along the way are fixed and hardware-validated, and they were worth
fixing. But the item's ORIGINAL defect — the microcode never being taught the stack
cache exists — is real, was wrongly dismissed on 2026-09-15, and is re-confirmed
with RTL evidence on 2026-09-30. Four independent adversarial passes (two lenses x
two subjects) failed to refute it and found no bound making it unreachable.

**RE-SCOPED 2026-09-15 after measuring.** The heading and opening sentence below
were written from code reading on 2026-09-01 and are wrong in three ways that
matter. Corrected first; the original analysis follows, because most of its
individual findings hold.

1. **"The microcode was never taught the stack cache exists" is the wrong
   frame.** `Native.rdIntMem` presents its address in A, `selSmux = 3` routes A
   into `smuxSignal`, and that DOES drive rotation — see
   [the architecture note](../architecture/stack-cache.md#rotation). The path that
   does NOT drive rotation is `vpadd`, i.e. **JVM locals**, which is a different
   and narrower claim.

2. **Microcode locals and JVM locals are different things, and only one is at
   risk.** Microcode locals and constants live in scratch, addresses 0-63,
   exempted by `smuxInScratch` and therefore always resident. JVM locals live on
   the Java stack at `vp0 + offset`. `vp` itself is a microcode variable; `vp +
   offset` is a stack address. Only the latter can fall outside the window.

3. **It is not latent.** `DeepRecursion` FAILS — in simulation and **on real
   hardware** (`xc7a100tDbSerial`, DDR3, shipped topology, the board printed
   `DeepRecursion failed!`). The hardware run was done before any debugging, so
   this is not an artifact of the sim's `separateStackDmaBus = true` harness.

**What is NOT the cause**, each tested rather than argued:

- *Rotation failing to happen.* It happens and is structurally correct:
  `maxSp = 1905`, 14 spills / 7 fills, all rotation states reached, bank bases
  marching 64/256/448 → 640 → … → 1792 and sliding back. 14/7 is right —
  descending both evicts the top bank and fills the one below.
- *Bug #29 regressing.* `4ba87fc` replaced `bcfetch.io.stall := stackRotBusy`
  with `:= fetch.io.frozen`, and `frozen = (pcwait && bsy) || extStall` with
  `extStall := stackRotBusy` — a strict superset. The protection survives.
- *The victim-bank hole.* Real, and FIXED below — and `DeepRecursion` still
  fails with the window contiguous, so it was not the cause either.

**FIXED 2026-09-15 — victim selection by address.** `(activeBankIdx + 2) % 3`
is "farthest from active" in INDEX space. With SP=637 and banks `0[64] 1[256]
*2[448]` it evicted bank 1 — *adjacent* to the active bank — and kept bank 0 at
64-255, the farthest away, leaving `64-255 | HOLE 256-447 | 448-831`. Three
banks exist so the banks either side of a boundary are both resident; that needs
the bases consecutive. Now chosen by distance from `activeBase`.

Guard: `JopStackCacheSim` asserts the three bases are consecutive every cycle.
PROVED RED against the index rule — *"RESIDENT SET NOT CONTIGUOUS at cycle
664906: bases 64 448 640 (gaps 384 192, want 192)"* — and green with the fix,
*"Resident set contiguous: YES (0 violations)"*. That assertion is the only thing
standing behind this fix, because `DeepRecursion` fails either way and cannot
witness it. `sbt test` 678/678.

**FIXED 2026-09-15 — VP is a rotation input.** `DeepRecursion ok`, the first
time it has passed in this tree — **and on hardware**: `xc7a100tDbSerial`, DDR3,
shipped topology, the same board that printed `DeepRecursion failed!` before the
fix. `DoAll` still 68/68 there, timing MET (+0.298 ns).

`needsRotation` saw only `smuxSignal` (SP-derived). The read/write address MUXes
also take `vpadd = vp0 + opd` — a JVM local — and nothing checked that address
for residency; a miss returns 0 silently. Measured before the fix: **9,181
cycles with VP outside every resident bank**, at `vp=1403 sp=1415` with banks
1408/1600/1792 — SP seven words above the window base, so the window reached 568
words above SP and none below, and VP twelve words behind SP fell off the
bottom.

The window now tracks **[VP, SP]**: `rotAddr = Mux(rotNeedSmux, smuxSignal,
vp0)`, with `isUnderflow` and the target base keyed on it so a VP-driven
rotation FILLS real data rather than zero-filling over the caller's locals. SP
keeps priority; VP is fetched once SP is satisfied.

*Tried and measured to have no effect first*: "never evict the bank holding VP".
At the moment of eviction VP was inside the ACTIVE bank, so there was nothing to
protect — VP moved down into the evicted range afterwards. The bug was in VP
movement, not victim selection. Recorded because the reasoning was sound and
someone will have it again.

**The residency counter does NOT go to zero — 7,710 after the fix — and should
not be read as "still broken".** It samples "VP outside every bank this cycle",
which includes the legitimate window between VP moving and the fill completing.
The pipeline stalls through rotation, so the read gets correct data. A sharper
assertion would qualify on an actual VP-relative read, which needs a read-enable
the RTL does not currently expose.

**`DeepRecursion` cannot go in `DoAll`,** and the old comment's reason was
wrong. Without the stack cache it does not fail, it HANGS: 192 usable words
against ~250 needed, and `spOv` is not wired to `EXC_SPOV`. It now has its own
entry point, `jvm.DeepAll`, which `JopStackCacheSim` runs by default — closing
the circularity where `DoAll` said "run via JopStackCacheSim" and that sim ran
`DoAll`.

**Still open in this group**: prefill (documented in
[the architecture note](../architecture/stack-cache.md), `prefillThreshold` is
defined and referenced nowhere), the unbounded spill region, the dangling
`spOv`, the cross-core scratch aliasing, and the DDR2 waste.

**Microcode scratch, measured** (`Instruction.java:92,107,144,146`): `stm`,
`ldm` and `ldi` all carry a **5-bit** operand field (`opdSize`), so scratch is
32 variables (0-31) + 32 constants (32-63, via `CONST_ADDR = 32`) = 64 words.
That is why `require(scratchSize == 64, "fixed by JOP microcode")` exists — it
is the sum of two 5-bit address spaces, not a layout choice, and widening either
region is an ISA change (the microcode instruction is 12 bits).

Occupancy, from the generated image: **variables 23/32, constants 28/32.**

**Count occupancy by the FILL PATTERN, not by non-zero.** `Jopa.java:519`
pre-fills unused RAM with `0x12345678`, so a "non-zero" scan counts the filler
and every stack-region initialisation as data. Three separate readings here were
wrong that way before the method was checked — "9 variables", "61 of 62
constants", "constants 32/32 FULL", and a non-existent overlap of the constant
pool into the stack at 64..93. Settled empirically instead: adding a new
constant placed it at index 27, i.e. the 28th slot.

**`Jopa.java:560` is NOT a trap.** It rejects only `constMap.size() > VER_ADDR -
CONST_ADDR` = 62, which is looser than the 32 `ldi` can address — but
`Jopa.java:474` checks every operand against its own `opdSize` mask
(`if (opVal > mask) error("operand wrong")`) and fires first. A 33rd constant is
rejected, just with a message naming the instruction rather than the pool. The
loose check is redundant, not dangerous.

**`bankSize = 192` is a fossil.** `bankPhysicalSize` is 256, so each bank RAM has
64 idle words — 3×64×32 = 6,144 bits per core. The 192 is the classic layout's
arithmetic (a 256-word stack RAM minus 64 scratch), carried forward after scratch
got its own `Mem`. `bankSize = 256` would take the window from 576 to 768 at zero
BRAM cost, but each rotation moves 33 % more data, so it wants measuring against
the spill/fill counters rather than assuming.

**Depth on ordinary code, measured**: `DoAll` peaks at SP 216, `JbeBench` at
169, against a 576-word window; neither rotates. That is not headroom — it
measures how shallow the test and benchmark code is. The only code that goes
deep is the code that is broken.

**Without the stack cache `DeepRecursion` HANGS** rather than failing — 60M
cycles, name printed, nothing after, no exception. That is the dangling `spOv`
(finding #5 below) biting on every non-stack-cache board including the
EP4CGX150. Note `EXC_SPOV` can never be real recovery: raising it needs stack
and the microcode fallback needs stack. The stack cache IS the headroom
mechanism, which is why the cache outranks the exception.

**"It used to pass" is UNVERIFIED.** `docs/analysis/stack-cache-debug-log.md` is
headed *"RESOLVED (Bug #29) … DeepRecursion passes. All 58 JVM tests pass"*, but
that tree cannot be rebuilt today: `4846f31` fails on `PreLinker` and
`SerialJumpTableData`, `dedda43` on `Const.java` generation. A bisect across the
build-tree migration returns SKIP at every point tried, so treat the recorded
pass as a claim, not a baseline.

**Two dead instruments found while measuring this:**

- Every stack-cache counter in `JopStackCacheSim` sat inside
  `if (deepRecursionStarted)`, set only when the UART prints "Deep" — and
  DeepRecursion is excluded from DoAll, the app that sim runs. After 30M cycles
  and 128 passing tests it printed `spills=0 fills=0 maxSp=0` unconditionally.
- The exclusion comment is circular: `DoAll.java:140` says "Run via
  JopStackCacheSim which includes it explicitly", and that sim runs `DoAll`.

---

*Original 2026-09-01 analysis follows. Its individual findings (the victim-bank
hole, the dangling `spOv`, the spill-region bound, the cross-core scratch
aliasing, the DDR2 waste) stand; the framing above supersedes its opening
claim.*

**Found 2026-09-01** by boundary review B9. The single sentence that explains
the whole group: **spill/fill is entirely hardware, and no microcode sequence is
stack-cache-aware.** Unlike `lmul_sw` ([item 18](../current-status.md#item-18)) there is no
unselected alternate implementation here — there is no implementation at all.

Rotation is triggered only by push/pop/`stsp` (`DecodeStage.scala:388-398` sets
`selSmux` for those alone). Every other path into the stack RAM — `vp0-3`,
`vpadd`, `ar`, `dirAddr` — never triggers one. And on a miss the hardware does
not fault: `StackStage.scala:518-527` returns **0** for a non-resident read, and
`:592-602` **silently drops** a non-resident write.

The microcode and runtime do exactly that, at arbitrary depth:

- `jvm.asm:2175-2183` — `jopsys_rdint`/`jopsys_wrint` (`Native.rdIntMem`/`wrIntMem`)
- `GC.java:769` and `:1927` — the root scan walks the WHOLE stack this way
- `JVM.java:726-780` — `f_athrow` walks every frame, then WRITES a faked return frame
- `Scheduler.java:99,149` — `int2extMem`/`ext2intMem`, the RT-thread context switch

**Where it is live.** `useStackCache` is forced on by
[item 130](../current-status.md#item-130)'s override for **every single-core DDR3 build** —
`wukongFull`, `wukongDdr3`, `xc7a100tDbSerial`, `xc7a100tDbFull` — and for the
Wukong's SDR builds. It is **off** on the EP4CGX150 (`Board.scala` sets
`useStackCache = true` on `WukongXC7A100T` only), so the validated 4/8/12-core
EP4CGX150 results are unaffected. Latent rather than firing because ordinary
code never pushes SP past the resident window.

Other findings in the same group, each verified:

- **Cross-core GC root scan reads the 64-word SCRATCH RAM only.**
  `StackStage.scala:665-667` — the debug port is `scratchRam` and the address is
  `resize`d to 6 bits — while `GC.java` scans `j` from `STACK_OFF` up to
  `STACK_RAM_WORDS = 256`. Indices 64-255 alias onto scratch 0-63, which holds
  the microcode's variables and constant pool. Applies to SDR SMP **with** the
  stack cache, i.e. `wukongSdrSmp(n)`, not to the EP4CGX150.

  ~~**REFUSED AT ELABORATION 2026-09-16**~~ — **SUPERSEDED the same day, see
  below**; the `require` was removed when the flush landed. Kept because the
  red proof still describes what was wrong. `wukongSdrSmp(n)`
  is `wukongSdram` with `cpuCnt = n` and the Wukong board sets `useStackCache`
  on SDR, so the combination was reachable and elaborated cleanly, producing RTL
  whose collector reads microcode constants instead of another core's stack.
  `JopCluster` now `require`s `!(cpuCnt > 1 && useStackCache)` with the reason.
  Red-proved: `wukongSdrSmp 2` produced RTL before, is refused after; every
  validated preset (`ep4cgx150Smp`, `wukongDdr3Smp`, `wukongFull`,
  `xc7a100tDbSerial`, `auSerial`, `wukongSdram`) still builds.

  **Both directions are wrong**, which is why it is refused rather than
  tolerated: real roots on another core are never seen, so live objects are
  collected — the exact bug the root port was ADDED to fix, proven by
  `SmpGcTest`'s STACKROOT probe — and the constants read instead pass the
  plausibility filter (`v >= mem_start && v < handleEnd && (v & 7) == 0`) often
  enough to be dereferenced as handles.

  **A wider port is NOT the fix.** A non-resident bank's data is in the spill
  region in main memory, so a faithful read would need a fill while the target
  core is halted and the collector waits; and `rootSel` is 14 bits with no spare
  (13..12 what, 11..8 target, 7..0 index), so exposing bank coverage is a Sys
  change too. The tractable route is to **flush dirty banks when a core halts**:
  a halted core's stack is then wholly in main memory and the collector reads it
  with ordinary loads, no root port for stack words. It composes with
  [item 158](../current-status.md#item-158) — `halted` would mean "stopped AND flushed", so the
  collector's existing spin on `IO_GC_HALTED` covers it. A and B stay on the
  root port; they are registers, not memory. Cost to weigh: up to 3 banks × 192
  words of DMA per core per halt, on a path item 158 just made synchronous —
  gate on `bankDirty`, which already exists.

  **THE REFUSAL WAS LIFTED THE SAME DAY (`6249099`) — the flush above is
  implemented**, so the paragraph beginning "REFUSED AT ELABORATION" describes a
  `require` that no longer exists. `StackStage` gained FLUSH_START/FLUSH_WAIT,
  `othersHalted` now means "halted AND flushed", and `GC.scanOtherCoreRoots`
  reads another core's stack from its spill region on a cached build. That
  commit changed no documentation, which is the only reason this section stood
  for six days saying the opposite of the code.

  **AND THE SPILL BASE WAS WRONG BY 4x — found 2026-09-22, before any
  simulation ran.** `ConstGenerator` asked `JopConfig.effectiveMemWords`, which
  took the size from the memory DEVICE whenever one resolved. `JopTop` takes it
  from the device on the **DDR paths only**; an SDR system keeps the preset's
  `mainMemSize`, a fact written down two dozen lines away in `JopConfig.scala`
  itself. The Wukong carries a 32 MB chip and JOP is built for 8 MB, so on
  `wukongSdrSmp 2` the two generated artefacts disagreed:

  ```
  Const.java   STACK_SPILL_BASE = 8380416      (32 MB - 8192)
  RTL          22'h1fe000       = 2088960      ( 8 MB - 8192)
  ```

  Not merely a different address — 8,380,416 needs 23 bits and the design
  carries a 22-bit word address, so it truncates. Every cross-core root would
  have been read from words nothing ever wrote, in the direction that
  **collects live objects**. It was live on `wukongSdram` (single core) too,
  where the constant is emitted but unused, so a single-core pass would not
  have found it.

  Fixed by making the three `effective*` helpers derive from ONE function,
  `JopConfig.builtCoreConfig`, which is the override block moved out of
  `JopTop` — both of JopTop's copies now call it, and the generated RTL for
  `wukongSdrSmp 2`, `xc7a100tDbSerial` and `ep4cgx150Bram` is unchanged but for
  SpinalHDL's line-number-derived signal names. Guarded by
  `jop.config.StackSpillGeometryTest`, which compares `Const.java`'s
  `STACK_SPILL_BASE` against the elaborated `StackCacheConfig.spillBaseAddr`
  for ten presets and checks the region is inside the addressable range. Red
  against the unfixed code (`8380416 did not equal 2088960`, on `wukongSdram`).

  **Answering one field at a time is what let this through.** The commit that
  introduced `effectiveUseStackCache`/`effectiveStackRegionWords`/
  `effectiveMemWords` did so *because* asking `coreConfig.useStackCache` gave
  the wrong answer — and then got the third helper wrong in the same way, for
  the same reason: three transcriptions of one override block, checked against
  nothing.

  **SIMULATED 2026-09-22 — the collector reads a halted core's stack out of its
  spill region and finds the root.** `JopSmpStackCacheSdramSim` (2 cores, SDR,
  stack cache, Ihlu) runs `SmpGcTest`, whose STACKROOT probe parks a reference
  on core 1's stack and holds it there across minor collections driven by core
  0:

  ```
  STACKROOT minors 6 magic 1515851775 OK (other core's stack IS scanned)
  core1 view: ptr 108218 space 1 type 0 raw 1515851775 field 1515851775
  core0 after: ptr 108218 space 1 type 0 raw 1515851775 PTR-AGREE
  scan calls 8 words 164 cands 6 young 1
    lastYoung 56272 probeHandle 56272 MATCH spMin 64 spMax 90
  ```

  `MATCH` is the load-bearing line: the one young handle the cross-core scan
  found IS the probe's, so the words read back from the spill region are the
  ones core 1 spilled — not a survivor that happened to live. Six minors, the
  count every recorded STACKROOT result is quoted against.

  **What it does NOT cover: `spMin 64 spMax 90`.** Core 1's stack was ~90 words
  deep, which sits entirely in the ACTIVE bank, so `FLUSH_START`/`FLUSH_WAIT`
  walking more than one dirty bank is still unexercised. The probe would have to
  hold its reference deep inside a recursion, so SP crosses a bank boundary,
  before the multi-bank walk is tested. Open.

  **A vehicle needs a heap it can finish in, and that is a MEASUREMENT.** At the
  board's 8 MB nothing collects: `churnUntilMinor` gives up after 20,000
  allocations, the reference survives having never been at risk, and the probe
  prints OK — a pass that exercises nothing. Hence `wukongSdrSmpSim(n)`, which
  differs from `wukongSdrSmp(n)` in `mainMemSize` alone, and hence the sim's
  `STACKROOT minors >= 1` assertion, which is what makes a resized heap fail
  loudly instead of passing quietly.

  **`SMPGC OK` was NOT reached, at either size, and the heap is not the lever.**

  | heap | cap | wall | result |
  |---|---|---|---|
  | 512 KB | 400M cycles | 1h42m | STACKROOT OK, no `SMPGC` verdict |
  | 256 KB | 1,000M cycles | 4h13m | STACKROOT OK, no `SMPGC` verdict |

  Shrinking the heap 4x did not move it: the second run passed the first run's
  cap and kept going for another 600M cycles. So the 8 publish rounds are NOT
  dominated by heap size the way the tenuring phase is — the item 137
  amplification argument applies to the churn ahead of STACKROOT and was
  predicted, wrongly and twice, to apply to the rounds as well.

  **What the rounds are actually spending 1B cycles on is UNKNOWN, and the run
  cannot say.** `SmpGcTest` prints nothing between the STACKROOT block and its
  final verdict, so a changing PC on both cores is evidence they are executing
  and nothing more; round 2 and round 7 look identical from outside. Two things
  are ruled out and no more: the bounded publisher wait never printed
  `SMPGC STALLED`, and no exception or array-bounds fault fired.

  **Do not record this as "the rounds are merely slow" — that is the untested
  hypothesis, not the finding.** The experiment that would settle it is one
  print per round in `SmpGcTest`, then a short run to measure rounds per 100M
  cycles: a rate makes it a budget question, a stall makes it a defect. The cost
  is that `SmpGcTest` is a SHARED fixture — `JopIhluSim`, `JopGcHaltDeadlockSim`
  and the hardware flows all read its output — so a new line has to be checked
  against their judging before it is added.

  ### Hardware, 2026-09-23 — `wukongSdrSmp 2 75` on the Wukong

  **The first timing-clean SMP + stack-cache bitstream exists**, and the first
  hardware evidence that the combination works at all. `SmpCacheTest` **PASS**
  (T1 array, T2 field, T3 rounds, `JVM exit!`): core 1 runs, its writes are
  visible to core 0, and the `IO_SIGNAL` release works — on the same mechanism
  `SmpGcTest` uses. The SDR path, the arbiter and both cores' stack caches are
  sound at 75 MHz.

  ### MULTI-BANK FLUSH — now covered for TWO banks, 2026-09-24

  Every validation of the stop-the-world flush until now reported
  `spMin 64 spMax 90`. The banks are 3 x 192 words above a 64-word scratch
  area — **bank 0 is 64..255** — so a 90-word stack lives entirely in ONE bank
  and the walk across several dirty banks, which is the actual loop, had never
  run. A single-bank pass proves the mechanism starts, not that it terminates.

  `java/apps/Small/src/test/SmpDeepFlush.java` parks a `Young` object in the
  DEEPEST frame of a recursion and holds it there — the reference exists
  nowhere else, so the collector can only keep it alive by scanning the deep
  stack, and each minor GC must halt core 1 and flush every dirty bank first.

  ```
  core1 parked at sp 303 depth 30 (spans banks 0,1)
  minors 6  scanned sp 64..301  words 1430
  core1 read back magic 1515904751 OK        (= 0x5A5ADEEF)
  SmpDeepFlush OK (two banks; three untested)
  ```

  The collector scanned to 301 and the object survived six collections. **The
  multi-bank walk works for two dirty banks.**

  **UPDATE, same day — THREE BANKS *AND* ROTATION ARE NOW COVERED.**

  ```
  core1 parked at sp 478  (spans banks 0,1,2)   scanned 64..476   OK (three banks, no rotation)
  core1 parked at sp 1171 (3 banks + ROTATION)  scanned 64..1169  OK (three banks + rotation)
  ```

  The second is the one that mattered. The three banks initially cover
  **64..639 as one contiguous window**, so an SP of 1171 PROVES the window
  slid: a rotation evicted and rebased a bank while the stack was dirty. The
  collector still read all 6,638 words and the object parked in the deepest
  frame survived six collections. That is the flush's own claim — *"re-entering
  IDLE between each so a rotation would still win"* — finally exercised.
  Repeated 4 of 5 runs (the fifth was the startup fault below).

  **How, given the depth limit.** Reaching SP past 639 needs ~80 plain frames,
  and 7 attempts at `DEPTH 85` never started core 1 at all. So the frames were
  made BIGGER rather than more numerous: 28 live locals is ~37 words per frame,
  so 30 frames reach 1171. Fewer frames also disturbs the image layout less,
  and it started first try.

  **A correction to the framing that prompted this.** Going from one dirty bank
  to two is the qualitative step — it proves the walk ITERATES and terminates
  rather than firing once. Three banks is one more pass of the same loop. The
  genuinely different case was the rotation interaction, and the earlier note
  here treated "three banks" as the gap. It was not; rotation was.

  **An unexplained anomaly, recorded rather than relied on.** One `DEPTH 55`
  run printed `sp 478 (spans banks 0,1,2)` and then a verdict requiring
  `c1Sp > 639`, with `maxScanSp 874` — two reads of a write-once static
  disagreeing inside one method. Re-reading `c1Sp` at verdict time on the next
  build gave `478 / maxScanSp 476`, self-consistent, and every run since has
  agreed with itself. Not reproduced; not used as evidence.

  ### THE STARTUP FAULT — ISOLATED 2026-09-24: a GC while core 1 is parked

  **A minor GC that runs while core 1 is still parked in the microcode
  `cpux_loop` intermittently stops it EVER starting.**

  | order | started | failed | rate |
  |---|---|---|---|
  | gc-then-release | 12 | **7** | **37 %** |
  | release-then-gc | 17 | **0** | 0 % |

  Fisher one-sided **p = 0.0060**.

  **The experiment had to be paired to mean anything.** This fault's rate
  depends on IMAGE LAYOUT, so compiling one variant per order and comparing
  them confounds the question with the thing under test — an early attempt gave
  8-of-8 against 4-of-5 across two builds, which is worth nothing (p ~ 0.38).
  Both orders are therefore compiled into ONE image and chosen per run from
  `IO_US_CNT`'s low bit, so the arms share a layout exactly and differ only in
  when the collection happens.

  **What this does NOT say.** It is observed only on a stack-cache build, and
  whether a plain SMP build (`ep4cgx150Smp`, `wukongDdr3Smp`) shows it is
  UNTESTED — that would separate "the flush of a parked core" from "the halt of
  a parked core" and needs another bitstream. It is also not defect A: A's
  mechanism was the flush freezing a NON-halted core, and a parked core owns no
  lock, so it IS halted during a gcHalt and is flushed legitimately.

  **THE SIMULATION DOES NOT REPRODUCE IT — three configurations tried.**

  | sim configuration | core 1 started |
  |---|---|
  | `wukongSdrSmpSim` (256 KB heap) | yes |
  | board config (`wukongSdrSmp 2 75`, 8 MB) | yes |
  | board config + `JOP_SIM_XINIT=random`, **9 seeds** | yes, all 9 |

  This is not a matter of re-rolling. The simulation is DETERMINISTIC with
  X-state zeroed — two runs of the defect-B chase both froze at exactly cycle
  9,084,330 — so repeating a configuration returns the same answer. Reproducing
  an intermittent HARDWARE fault in a deterministic simulator means finding the
  configuration that lands on the failing side, not rolling again.

  **The X-state hypothesis is NOT yet excluded, and 0-of-3 does not exclude
  it.** A fault that is intermittent on silicon and absent from a zeroed sim is
  the signature of a register read before it is written — which is
  [item 45](../current-status.md#item-45), and which `JopSimDefaults` anticipates: *"randomised
  state that can stop the machine booting is worth fixing on its own merits"*.
  At the hardware rate of 37 %, P(0 failures in 9 seeds) = **0.025**, so after
  nine seeds the X-state hypothesis is SUBSTANTIALLY WEAKENED — unreset state
  is unlikely to be the cause. Note the contrast with defect B, which the
  simulator reproduced on the FIRST attempt at 9.08M cycles: this fault behaves
  differently in kind, not merely in degree.

  **Two sim-only switches exist for this hunt**, both on `FORCE_GC_FIRST` in
  `SmpDeepFlush`, false for hardware: it pins the failing gc-then-release order
  (in sim `IO_US_CNT` is deterministic, so the per-run coin flip would pick one
  arm forever) and it shortens core 0's give-up spin from 400 passes to 12 --
  40M spin iterations cost under two seconds on the board and HOURS in
  Verilator, so a failing sim run would otherwise never finish.

  **THE NO-STACK-CACHE CONTROL WAS TRIED AND IS INCONCLUSIVE (2026-09-25).**
  `wukongSmp 2` — DDR3, two cores, `effectiveUseStackCache=false`, MET
  +0.647 ns — was built as the discriminator between "the FLUSH of a parked
  core" and "the HALT of a parked core". It cannot answer the question:

  - **A stack-depth constraint had to be removed first.** The rotation test's
    wide frames need ~1171 words, which only fit because the stack cache has an
    8192-word spill region; a build WITHOUT one has the 256-word stack RAM, so
    all 12 first runs failed with "stuck mid-recursion" in BOTH arms — an
    overflow, not the fault. `DEPTH 4` (sp ~241) fits both.
  - **At `DEPTH 4` the fault still reproduces on the stack-cache build**:
    3 of 6 gc-then-release failed, 0 of 7 release-then-gc. Consistent with the
    p = 0.006 result at a different depth, so the shallower probe is valid.
  - **But the control build fails uniformly for a DIFFERENT reason**: 13 of 13,
    both arms equally, reporting *"reached the BOTTOM but never published"*.
    Core 0 sees `c1Mark = 0`, so statics DO propagate; it never sees `ready`,
    set four statements later, with `new Young()` in between. Core 1 stalls at
    its FIRST ALLOCATION.
  - **The build is not simply broken**: `SmpCacheTest` PASSES 3 of 3 on it
    (T1 array, T2 field, T3 rounds), so core 1 runs and cross-core statics
    work.

  Uniform failure in both arms cannot discriminate an order-dependent fault, so
  this is recorded as inconclusive, not as evidence for either side. Note also
  that `wukongSmp` at TWO cores is outside the validated set — Wukong DDR3 SMP
  is validated at 4/6/8 — so the allocation stall may be its own defect.

  ### THE CONTROL ANSWERED IT — the STACK CACHE is implicated, 2026-09-26

  `ep4cgx150Smp 2 60` — SDR, **no stack cache** (the board flag is false), no
  spill region, no flush, timing clean (+1.895 ns worst corner), and on a board
  validated at 1/4/8/12 cores. Same app, same paired A/B, `DEPTH 2`:

  | build | gc-then-release | release-then-gc |
  |---|---|---|
  | **SDR + stack cache** (Wukong) | **5 failed of 6** | 0 failed of 6 |
  | **no stack cache** (EP4CGX150) | **0 failed of 9** | 0 failed of 7 |

  Fisher one-sided on the gc-first arms, **p = 0.0020**.

  **So the startup fault is the FLUSH of a parked core, not the HALT of one.**
  A build with no flush at all shows zero failures in exactly the arm where the
  stack-cache build fails 83 % of the time.

  **This contradicts the reasoning behind the fix.** Post-fix
  `gcFlushReq = gcHaltActive && halted`, and a core parked in the microcode
  `cpux_loop` owns no lock, so it IS halted and therefore IS flushed —
  legitimately, by the new rule. Flushing a HALTED core was assumed safe. It is
  not, when that core is parked in microcode rather than in Java. The fix
  closed the case where the core was never halted; this is the case where it
  is.

  **A FIRST HYPOTHESIS HERE WAS WRONG, and the reason is worth keeping.** It
  proposed that the `extStall` freeze lands on the boot loop's `IO_SIGNAL` read
  and the sampled value is lost. **A held level cannot be missed that way** —
  lose one sample and the next poll picks it up, so nothing about it explains a
  PERMANENT failure. And the failure is permanent: core 1 never starts, long
  after core 0's collections have finished. The observation refutes it.

  **THE BETTER HYPOTHESIS: THE FLUSH FSM HANGS.** `extStall := stackRotBusy`
  freezes the fetch PC and IR for as long as `rotBusy` is high. If the flush
  enters `FLUSH_WAIT` and `dmaDone` never arrives, `rotState` never returns to
  `IDLE`, `rotBusy` stays high, and the core is frozen FOREVER — regardless of
  `gcFlushReq` dropping when the GC ends. That fits every observation:
  permanent, intermittent (a race on DMA issue/completion), requires the stack
  cache (p = 0.002), and requires a GC while the core is parked (p = 0.006).

  **This is a loose end left open by defect B's own diagnosis**, which recorded:
  *"NOT YET DISTINGUISHED: whether core 1 is livelocking (IDLE -> FLUSH -> IDLE,
  re-dirtying between passes) or stuck in `FLUSH_WAIT` with a `dmaDone` that
  never arrives."* The sim showed `ROTBUSY=TRUE` with the PC pinned — the same
  signature inferred here. If the real defect is that the flush FSM CAN HANG,
  then `&& halted` did not repair it: it removed one TRIGGER (flushing a
  running lock owner) and a parked core is the trigger that remains. One story
  covers both, and the fix is incomplete rather than wrong.

  **BUILT, AND IT EXONERATES THE FSM IN ISOLATION** —
  `jop.pipeline.StackCacheFlushTest`, 4 tests, all passing in ~4 seconds with
  no board:

  | test | covers |
  |---|---|
  | every dirty-bank combination | all 7 non-empty subsets of the 3 banks |
  | phase sweep | 40 alignments of `gcFlushReq` against the write stream |
  | writes across the flush | the LIVELOCK arm — does not happen |
  | memory stalls mid-transfer | 8 stall depths — the handshake survives |

  So the flush walk TERMINATES: with several dirty banks, at any request phase,
  with the stack still being written, and with the command channel starved.
  That settles defect B's undecided question — livelock versus stuck
  `FLUSH_WAIT` — in favour of NEITHER, at this level, and it weakens the
  hypothesis above rather than confirming it. Worth more than a confirmation
  would have been: seconds and no hardware, against a 37 %-of-the-time board
  reproduction.

  **What the testbench does NOT model is now the suspect.** Its DMA owns a
  PRIVATE single-cycle RAM; the real one shares the cluster ARBITER with the
  other core's traffic and is backed by SDRAM. Starving the command channel did
  not break it, but arbitration is not back-pressure — a response lost or
  misrouted under contention would be a different failure, and the arbiter is
  where items 5 and 31 already say the design is under most stress.

  **Two corrections made while building it**, both of which would have made the
  test lie about its own coverage: `dirAddr` is ramWidth = 8 bits ("Direct RAM
  address from decode (scratch only)"), so the first version could only ever
  dirty BANK 0 while claiming three — real multi-bank coverage needs the AR
  path (`din -> A -> AR`, `selWra = 5`), which is `spWidth` wide; and Verilator
  rejects an instance named `stack` as a C++ reserved word, which is presumably
  why `JopPipeline` calls it `stackStg`.

  **Three measurement errors were made getting here, all mine:** `DEPTH 4` was
  chosen as "241 < 256" and is actually sp 261 against an `spOv` threshold of
  **239** (`(1 << ramWidth) - 1 - 16` — the 16-word margin exists so the
  overflow handler can run), so the first two control attempts measured STACK
  OVERFLOW, not the fault; `make smp-program` re-enters the BUILD, so a loop
  around it re-ran `quartus_map` and a 120 s timeout left the board
  unprogrammed ("FPGA not responding"), where programming the `.sof` directly
  takes 9 s; and `pkill -f` matched its own command line and killed the shell.

  **Also found, incidentally:** `ep4cgx150Smp 2` at its DEFAULT 80 MHz misses
  the Slow 1200mV 100C corner by **-0.155 ns**. The board Makefile leaves
  `MHZ` empty, so a plain `make smp CORES=2` produces it. Not a regression —
  the validated points are 1/4/8/12 cores at 60/60/50/36 MHz, and two cores at
  80 was never among them — but it is an untested default that reads as
  validated. 60 MHz closes with +1.895 ns.

  **THE DEPTH LIMIT REMAINS, and not for want of trying.** Past roughly
  `DEPTH 30` core 1 intermittently never reaches `main()` at all — 3 of 5 runs
  at depth 30, 3 of 4 at depth 50 — while `DEPTH=0` always starts and
  `SmpHangProbe` always starts on the same bitstream.

  **This is NOT defect A returning.** A's mechanism is fixed and `SmpGcTest`
  shows 0 in 44. And it cannot be the recursion: `c1Main` is written by the
  FIRST statement of `main`, before any recursion, so code that runs later
  cannot prevent `main` being reached. What changes with `DEPTH` is the IMAGE
  LAYOUT — which puts this with the method-cache placement fault (the probe
  freeze), not with the flush. Unexplained, and it is what blocks SP > 448.

  Two corrections worth keeping: the failure was called "deterministic" twice
  before enough runs existed to say so — it is intermittent at every depth
  tried. And the first version of this test reported the failure with `wrInt`,
  which allocates, so it truncated mid-print inside a GC — indistinguishable
  from the bug it was looking for. The failure path is fixed strings only now.

  ### DEFECT A WAS THE SAME BUG — fixed by the same line, 2026-09-24

  A and B looked unrelated: B was a deterministic stall mid-run, A an
  intermittent failure where core 1 never reached `main()` at all
  (`mainSeen 0 pubStep 0`). They are one defect at two different times.

  **The mechanism.** `SmpGcTest` prints `tenuring` and then
  `minors after tenuring 2` — core 0 runs TWO MINOR GCs while core 1 is still
  parked in the microcode `cpux_loop` waiting for `IO_SIGNAL`. A parked core is
  spinning in microcode, NOT `halted` by the lock unit. So pre-fix it received
  `gcFlushReq` exactly like a draining lock owner, and the same non-completing
  flush froze it through `extStall` — permanently, before it ever left the boot
  loop. That is precisely `mainSeen 0`.

  **Measured, with the fix as the only variable.** The 2 Mbaud bitstream had
  not been rebuilt, so the pre-fix binary was still on disk and could be run
  against a rebuilt one at the same geometry and the same baud:

  | arm | defect A |
  |---|---|
  | pre-fix, 2 Mbaud | **5 of 25** |
  | post-fix, 2 Mbaud | **0 of 13** |
  | pooled pre-fix (both bauds) | **6 of 45** |
  | pooled post-fix | **0 of 44** |

  Fisher one-sided **p = 0.014**.

  This also retires the idea that A was baud-linked. The earlier 3-of-12 at
  2 Mbaud against 1-of-20 at 1 Mbaud was recorded as suggestive-but-not-claimed
  (p ~ 0.13); it was sampling noise on a defect whose real driver is whether a
  boot-time GC catches core 1 in the loop.

  ### FIXED 2026-09-24 — `SMPGC OK` on hardware, 6 of 6, and in simulation

  **One line.** `Sys.scala`:

  ```scala
  - io.gcFlushReq := io.syncIn.gcHaltActive
  + io.gcFlushReq := io.syncIn.gcHaltActive && io.syncIn.halted
  ```

  Flush only a core that has ACTUALLY STOPPED. The lock-owner exemption then
  works as [item 158](../current-status.md#item-158) designed it: the owner drains — finishes its
  critical section and releases the lock — *then* halts, and only then is its
  stack cache flushed, at which point nothing can dirty a bank and the flush
  completes. `othersHalted` goes true and the collector proceeds.

  | | before | after |
  |---|---|---|
  | simulation | stalled at `R0` | **`SMPGC OK`**, 13.3M cycles, 3m34s |
  | hardware | stalled at `R0`, 9 of 9 | **`SMPGC OK`, 6 of 6** |
  | `lost` / `haltLeak` | — | **0 / 0**, all 48 round-reports |
  | `sbt test` | 680/680 | 680/680 |
  | timing | MET +0.146 ns | MET **+0.456 ns** |

  `haltLeak 0` is item 158's own metric — no mutator advanced during a
  stop-the-world — so the halt is now both SOUND and TERMINATING. Before this
  it could only be one or the other: honouring the exemption meant a mutator
  ran during the collection, and freezing the owner meant the collection never
  finished.

  **This is the first complete `SmpGcTest` on SMP + stack cache, anywhere** —
  8 publish rounds, `minors 10 verified 192 errors 0`, on the board.

  **Why it took a simulation to see.** The exemption (`Ihlu`), the flush
  (`StackStage`) and the freeze (`JopPipeline`'s
  `extStall := stackRotBusy`) are each correct alone and live in three
  different files; the bug exists only at their intersection. And the flush's
  own comment ASSERTED the property that was false — "Nothing can dirty a bank
  meanwhile, the core is halted" — so reading the code confirmed the wrong
  thing. Only the RTL state at the freeze separated them.

  ### ROOT CAUSE of defect B, found in the RTL 2026-09-23

  **The stop-the-world flush is requested of a core that was never halted, and
  a lock owner is exactly such a core.**

  `JopSmpStackCacheSdramSim` reproduces the hardware hang — same phases, same
  `STACKROOT minors 6`, then a stall at `R0` — at only **9.08M cycles**, about
  2.5 minutes. With a PC-freeze detector reading the terms that actually stall
  the pipe:

  ```
  *** CORE PC FROZEN at cycle 9,084,330 ***
    core 0: pc=02c4  gcHaltReg=TRUE   HALTED=false bsy=false ROTBUSY=false
    core 1: pc=0207  gcHaltReg=false  HALTED=false bsy=true  ROTBUSY=TRUE
  ```

  Core 0's PC keeps moving for another 25M cycles, so it is not wedged — it is
  the collector, spinning on `IO_GC_HALTED`. Core 1's PC has not moved in 2M
  cycles.

  **THE CHAIN, every link observed:**

  1. Core 1 holds a lock, so `Ihlu` EXEMPTS it from `gcHalt` --
     `halted := lockWait || (gcHaltFromOthers && !isLockOwner)`. Deliberate,
     and [item 158](../current-status.md#item-158) documents it.
  2. Core 0 asserts `gcHalt` to collect.
  3. `Sys.scala` drives `io.gcFlushReq := io.syncIn.gcHaltActive`, so core 1's
     stack cache is told to flush **even though core 1 was never halted**.
  4. The flush does not complete; `stackRotBusy` stays high; and
     `JopPipeline.scala:204` `fetch.io.extStall := stackRotBusy` is the ONLY
     term that freezes the fetch PC. Hence a frozen PC with `pcwait=false`.
  5. Core 0 waits forever for `othersHalted`, which since `6249099` means
     "halted AND flushed".

  **The code states the assumption it violates.** `StackStage.scala`, in the
  flush trigger this item added:

  > *"Lowest dirty bank first; one per pass, re-entering IDLE between each so a
  > rotation would still win if one were somehow needed. **Nothing can dirty a
  > bank meanwhile -- the core is halted.**"*

  A lock owner is not halted. The exemption and the flush were each correct in
  isolation and were never considered together.

  **NOT YET DISTINGUISHED:** whether core 1 is livelocking (IDLE -> FLUSH ->
  IDLE, re-dirtying between passes) or stuck in `FLUSH_WAIT` with a `dmaDone`
  that never arrives. A PC pinned at exactly `0x0207` for 2M cycles with
  ROTBUSY continuously high favours the second, since a livelock would advance
  an instruction per pass — but `rotState` sits in a nested scope and was not
  sampled, so this is inference.

  **It also explains the method-cache dead end**: no geometry fixed B because B
  was never a method-cache problem. That result belongs to the probe's freeze,
  which is a different fault.

  ### Chased 2026-09-23 — it is NOT where it looked, and STACKROOT PASSES

  **THE STACK-CACHE WORK IS HARDWARE-VALIDATED.** With core 0's spin bounded so
  a failure yields a number instead of silence, `SmpGcTest` on the board prints

  ```
  STACKROOT: ready 1 after 0 spins
  STACKROOT: churn done, minors 6
  STACKROOT minors 6 magic 1515851775 OK (other core's stack IS scanned)
    lastYoung 488200 probeHandle 488200 MATCH spMin 64 spMax 90
  core0 after: ptr 1887895 ... PTR-AGREE
  ```

  Five of six runs. `MATCH` on hardware means the collector read the words core
  1's flush actually wrote — the same verdict the simulation gave, now on the
  real SDRAM at 75 MHz.

  **`ready … after 0 spins` disproves the original reading.** Core 1 had already
  published before core 0 even entered the loop, so the un-instrumented version
  was never stuck at `while (stackProbeReady == 0)`. The silence after the
  `arrays:` line was the run getting FURTHER than its output showed.

  **The remaining hang is in PUBLISH ROUND 0**, and only that. A per-round
  marker prints `R0` and then nothing — the stack probe completes, the rounds
  begin, and round 0 does not finish. The rounds are also what never completed
  in 1,000M simulated cycles, and hardware is ~1500x faster, so the earlier
  reading of that as a mere budget limit is WRONG: it is a real hang, in both
  vehicles, specific to SMP + stack cache (`SMPGC OK` is recorded on
  `ep4cgx150Smp` and `wukongDdr3Smp`).

  **It is INTERMITTENT and layout-sensitive.** One run in six failed earlier,
  at `STACKROOT ABANDONED (core 1 never published)` — and the only difference
  from its neighbours was a print inside the LATER rounds loop, which moves
  code and therefore method-cache behaviour. So core 1 sometimes fails to make
  progress at all. `publisher()` now writes `pubStep[id]` 11..15 through its
  prologue so the next occurrence says whether core 1 never ran (0), died in
  the allocation (11), or got as far as publishing (15).

  ### Soaked 2026-09-23 — TWO defects, and the UART was a third

  Twelve runs at 2 Mbaud, eight more at 1 Mbaud, each a fresh program +
  download. The single "hang" is really three independent faults:

  **A — CORE 1 NEVER STARTS, 3 of 12 (2 Mbaud) and 1 of 8 (1 Mbaud). FIXED
  2026-09-24 — same one-line cause as B, see above.** The run
  reports `STACKROOT ABANDONED, core1 pubStep 0` and exits cleanly. `pubStep`
  is set to 11 by the FIRST statement of `publisher()`, so **0 means core 1
  never entered it at all** — not that it died allocating (11) or before
  publishing (12-14). This is a core-start or `IO_SIGNAL`-release failure and
  has nothing to do with the GC or the stack cache. It survives the baud change,
  so it is not a garbled reading. It is also what made the original hang look
  intermittent.

  **B — PUBLISH ROUND 0 HANGS, 9 of 9 and 7 of 7.** Whenever core 1 DOES start,
  STACKROOT passes (`minors 6`, `MATCH`) and then `R0` prints and `R1` never
  does. Deterministic, at both baud rates. The apparent intermittency was
  entirely defect A.

  **C — THE UART CORRUPTION IS THE FRACTIONAL BAUD DIVIDER, confirmed.** The
  loopback jig had cleared the CH340 and the physical path; this settles where
  it actually is:

  | baud | divider at 75 MHz | perfectly-formed verdict lines |
  |---|---|---|
  | 2 Mbaud | **37.5 — fractional** | **3 of 9 (33 %)** |
  | 1 Mbaud | **75.0 — integer** | **7 of 7 (100 %)** |

  Same design, same board, same app, one number changed. `UartBaudTick` has
  been fractional since 2026-08-18 and 37.5 is exact in AVERAGE RATE, but
  average rate is not per-bit edge placement, and a 2 Mbaud receiver has no
  margin to absorb the difference. This affects ANY board running a non-integer
  divider, not just this one, and it silently corrupts the evidence every
  hardware result is read from. `JopTopVerilog <preset> baud=<n>`
  (`BaudOverride`) exists now so a rate can be changed without a new preset.
  The 1 Mbaud build closes timing too: MET +0.146 ns.

  ### Bisected 2026-09-23 — B reproduces on a CROSS-GENERATION STORE, and is layout-sensitive

  `SmpHangProbe` was walked step by step towards `SmpGcTest`'s round 0, on the
  same bitstream, no new RTL. Each step PASSED until the last:

  | step | core 1 does | result |
  |---|---|---|
  | 1 | start, allocate one object, publish | pass |
  | 2 | + a tenured live set exists | pass |
  | 3 | + core 0 runs a minor GC while core 1 is LIVE | pass |
  | 4 | + core 1 allocates hard, so ITS GC halts core 0 | pass |
  | 5 | + BOTH cores allocate, so either may collect | pass |
  | 6 | + each object stored into a TENURED holder | **FROZE** |

  Step 6's only change is `holders[slot].ref = y` — an old->young reference,
  i.e. the hardware card-marking barrier. Core 1 froze at 6,415 allocations and
  never advanced again through 29 further windows, while **core 0 kept
  running**. So B is not a mutual deadlock: core 1 alone stops.

  Steps 3, 4 and 5 are worth keeping in mind because of what they RULE OUT: a
  collection halting a live core, in EITHER direction, and two cores collecting
  concurrently, all work. The flush-on-halt mechanism this item added is not
  the fault.

  **AND THEN IT STOPPED REPRODUCING.** Adding one more static increment, to
  separate "the allocation survived" from "the barrier survived", made it run
  clean — 2 runs, then 6 more, 30/30 windows each, zero freezes. The counters
  also show the store keeping pace with the allocation (`7227/7235`), so the
  barrier is not slow when it runs at all.

  So B is TIMING- OR LAYOUT-SENSITIVE, exactly like defect A, and one static
  increment is enough to move it. That is a strong hint the two share a root
  cause, and the shape — behaviour changing with code PLACEMENT — points at the
  method cache (item 53's territory) rather than at the collector. UNTESTED.

  ### THE METHOD CACHE CONTROLS IT — 2026-09-23, byte-identical software

  The step-6 freeze is DETERMINISTIC on a given build: 8 of 9 valid runs froze
  at *exactly* 6,415 allocations. Not a timing race — a race varies. So the
  geometry could be compared properly:

  | method cache | froze | valid runs |
  |---|---|---|
  | **13/6** (8 KB, 64 blocks — the default) | **8** | 9, always at 6,415 |
  | **14/5** (16 KB, 32 blocks) | **0** | 9 |

  **The `.jop` was byte-identical across both arms** — md5
  `572cd5765b2c8bd0c505e7626bafadac`, verified before the test. That matters
  because changing `mcache=` also changes `METHOD_MAX_SIZE` in `Const.java` and
  so RELINKS the image: had each arm run its own build, a moved freeze point
  could have been the layout rather than the hardware. An image built for an
  8 KB cache runs safely on a 16 KB one, so the same bytes ran on both. Fisher
  exact p ~ 0.0004.

  **The full matrix, all four geometries, same image throughout:**

  | geometry | size | blocks | froze |
  |---|---|---|---|
  | **13/6** | 8 KB | 64 | **8 of 9** |
  | 13/5 | 8 KB | 32 | 0 of 6 |
  | 14/5 | 16 KB | 32 | 0 of 9 |
  | 14/6 | 16 KB | **64** | 0 of 6 |

  **ONLY the default pairing fails, and neither axis explains it.** Not block
  count — 14/6 carries the same 64 blocks and is clean. Not capacity — 13/5
  carries the same 8 KB and is clean. So the "block COUNT beats size" framing
  from item 53 does NOT apply here, and the guess that it would was wrong. What
  is left is a PLACEMENT interaction: this image's method layout collides in an
  8 KB/64-block cache specifically, and any of the three other geometries
  happens to avoid it.

  **AND IT IS PROBABLY NOT THE SAME FAULT AS SmpGcTest's ROUND 0.** `SmpGcTest`
  was run on the 14/5 bitstream — the geometry that fixes the probe entirely —
  and it still hangs at `R0`, with no STALL report and no `JVM exit!`. Same
  image, same hardware that cures the probe. So the probe's freeze should NOT
  be recorded as a reproduction of B; it is a THIRD phenomenon with similar
  symptoms (core 1 stops, core 0 continues, a cross-generation store required).
  An earlier note here called it a reproduction. That was premature.

  A different program has a different method layout, so a geometry that rescues
  one need not rescue the other — which is consistent with both being
  placement-sensitive without being the same defect.

  **This also explains the Heisenbug.** Every attempt to instrument the app
  hid the freeze — a static increment, a read of `IO_GC_HALTED`, anything.
  That is what a method-cache-placement dependency looks like from the source
  level, and it is why further app-side instrumentation is the wrong tool
  here. The next evidence has to come from the RTL side.

  **Do not read "step 6 froze" as a solved diagnosis.** What is established is
  that a cross-generation store from core 1 can freeze it on this build, and
  that a trivial code-layout change hides it. The reproduction is in
  `java/apps/Small/src/test/SmpHangProbe.java` and is one edit away (move the
  `c1Allocs++` back below the store and delete `c1Stores`).

  **What ruled out the obvious explanations** — `SmpHangProbe`
  (`java/apps/Small/src/test/SmpHangProbe.java`), a bisect vehicle that
  reproduces SmpGcTest's prologue step by step on the SAME bitstream, no new
  RTL. It passes with: core 1 started and allocating; the tenured live set in
  place; and a minor GC running while core 1 is LIVE with dirty stack-cache
  banks. That last one matters — it is the flush-on-halt deadlock hypothesis,
  and it does not reproduce. The mechanism works.

  ---

  **ORIGINAL READING, kept because the reasoning shaped the search and the
  first two observations still stand:**

  **`SmpGcTest` HANGS, reproducibly, twice at the same line.** Core 0 gets as
  far as

  ```
  SmpGcTest: minors after tenuring 2
  layout: cardShift 5 nurseryBase 1888129
  arrays: liveTick 539432 ... holders 539344 len 2
  ```

  and then spins forever on `while (stackProbeReady == 0)`, the flag core 1
  sets five statements after being released. **The cause is NOT isolated.**
  What `SmpCacheTest` rules out is core 1 being dead and cross-core visibility
  being broken; what is left is everything `SmpGcTest` does that it does not —
  which is the GC.

  **A HYPOTHESIS, and it is only that.** Core 1 is released, runs, and dirties
  stack-cache banks. This item's own fix redefined `othersHalted` to mean
  "halted AND flushed", with the flush triggered by `gcHaltActive`. If halting
  a core stalls the path its flush DMA needs, the flush cannot complete and the
  collector waits forever for a core that can never report flushed. That would
  deadlock exactly here: after core 1 starts, at the first GC interaction.
  Nothing has tested it.

  **The simulation could not have caught it**, which is the coverage gap
  recorded above: `spMin 64 spMax 90` means core 1's stack sat entirely in the
  ACTIVE bank, the shallowest case, so a multi-bank flush never ran.

  **NEXT STEP — give core 1 a console.** Only core 0 has a UART, which is why
  `NCoreHelloWorld` was useless as a control (its core 1 only toggles a
  watchdog, a pin, invisible over UART) and why the hang cannot be localised
  from core 0's output alone. Two mechanisms already exist and want joining up:

  - `JopTop` emits `jp1_txd` (per-core TX) and `jp1_wd` (per-core watchdog bit)
    whenever `sys.hasPerCoreUart` — i.e. when any core above 0 carries a Uart
    device in `perCoreConfigs`. No RTL work needed, a preset and an XDC pin.
  - The board's on-board Pico 2 W — the same device as the dirtyJtag probe,
    serial `0B383D0435D957EC` — exposes TWO CDCs on the J11 header:
    `wukong-pico-0` = Pico uart0, J11.4/.3 -> GP13/GP12, **verified on hardware
    2026-08-23**; `wukong-pico-1` = Pico uart1, J11.2/.1 -> GP5/GP4, still
    unverified. Core 0 can stay on the CH340N at E3/F3, so all four J11 pins
    are free.

  **THE PIN PATH IS FULLY DETERMINED — do not re-derive it.** `Board.scala`
  already carries `"J11" -> Map(1 -> "H4", 2 -> "F4", 3 -> "A4", 4 -> "A5")`
  and a `PICO_UART1` device on `J11:2`/`J11:1`, and the rig wiring was
  CONFIRMED against photographs of the board on 2026-09-23: Pico physical pins
  6/7/16/17 = GP4/GP5/GP12/GP13 land on J11.1/.2/.3/.4, exactly as the comment
  at `Board.scala:785-788` says. So:

  ```
  jp1_txd[1] -> FPGA A5 -> J11.4 -> Pico GP13 (UART0 RX) -> CDC0 -> /dev/ttyACM4
  ```

  The Pico's RX is the target because the FPGA is transmitting; GP12/GP13 are
  UART0 and GP4/GP5 are UART1, which is what makes two simultaneous consoles
  possible at all. Remaining work is a `perCoreConfigs` entry giving core 1 a
  Uart (that alone makes `jp1_txd`/`jp1_wd` appear) and one XDC pin.

  **BOTH J11 CHANNELS ARE NOW VERIFIED, and the header is confirmed
  electrically (2026-09-23).** The `wukong-uart-loopback` bring-up jig — which
  removes the FPGA design from the question entirely, RX wired straight back to
  TX — echoes cleanly on the CH340 control, on `wukong-pico-0` (CDC0, uart0)
  AND on `wukong-pico-1` (CDC1, uart1), at 115200 and at 2 Mbaud. The Pico's
  firmware bridges both CDCs, so core 1 may use either.

  The jig loops FOUR candidate pairs at once — J10's G8/G7 and G5/D5 as well as
  J11's A5/A4 and F4/H4 — precisely because its author could not tell which
  header the Pico was jumpered to, and an echo with all four looped does not
  say which one carried it. Rebuilt with the J10 pairs driven to a CONSTANT so
  they cannot echo, both CDCs still echoed: the path is J11. That is an
  electrical answer rather than a reading of the board photos, and it agrees
  with them and with `Board.scala`'s connector map.

  This matters more than it looks, because the channel could NOT have been
  fixed had it been dead: the Debug Probe is attached to the OTHER Pico, so the
  Wukong's Pico 2 W cannot be reflashed over SWD (2026-09-23). Its firmware is
  whatever it is. Settling that with a three-assign jig rather than discovering
  it through a failed 25-minute synthesis is exactly why bring-up jigs are kept
  independent of the build system.

  Same reason the watchdog route is out: `jp1_wd[1]` on a spare J11 pin would
  need Pico firmware to sample a GPIO and report it. The UART reuses a bridge
  that already works and needs no firmware change.

  **Have core 1 print a marker as its FIRST action**, before any allocation.
  Then a first line followed by silence means the channel works and core 1 died
  later; total silence means something earlier. Even on a verified link that
  removes the "is it the core or the channel?" ambiguity from the result.

  With core 1 printing, "did it reach the allocation" stops being inference.

  **Also observed: UART corruption at 2 Mbaud, mid-line — and the first guess
  was WRONG.** Two runs mangled different characters of the same line
  (`pubStep` came back as `pebStp`, then `tubSep`), which was put down to the
  CH340. The loopback jig clears the adapter: 2,840 bytes at 2 Mbaud, zero
  differing, on all three channels with the FPGA as a bare wire.

  That does NOT exonerate the design — it NARROWS THE SUSPECT TO IT. The jig's
  bits are generated by the host's own CH340 and received by the same CH340, so
  it proves the path and the adapter and never exercises JOP's UART
  TRANSMITTER, which is what produced the mangled characters. The arithmetic is
  suggestive:

  | build | clock | 2 Mbaud divider | observed |
  |---|---|---|---|
  | Wukong DDR3 | 100 MHz | 50.0 — INTEGER | `DoAll` 66/66 clean |
  | this SMP SDR | 75 MHz | **37.5 — FRACTIONAL** | mid-line corruption |

  `UartBaudTick` has been fractional since 2026-08-18, and 37.5 is exact in
  AVERAGE RATE — but average rate is not per-bit edge placement. A divider
  alternating 37/38 clocks puts each edge up to half a clock from nominal, and
  a receiver sampling mid-bit at 2 Mbaud has little margin to give. UNTESTED:
  the check is a chatty app at a baud whose divider is an INTEGER at 75 MHz
  (1 Mbaud is exactly 75.0). If the corruption vanishes there, the fractional
  path is implicated. It matters because a corrupted capture can garble the
  verdict line itself — `judge_soak` already knows a capture can be corrupt in the MIDDLE,
  not only at the end, and a single mangled verdict must be read as
  inconclusive rather than as a result.
- **Spill region unchecked against the 16-bit virtual SP.**
  `stackRegionWordsPerCore = 8192` against a hardware range of 65,472; the only
  guard (`JopCoreConfig.scala:437-438`) checks `> 0`. Past SP 8256 the lowest
  core's spill address wraps to word 0 and overwrites the image header.
- **Victim bank chosen by index, not address** (`StackStage.scala:697-702`,
  `(activeBankIdx + 2) % 3`), leaving a 192-word non-resident hole between two
  resident banks after the first rotation.
- ~~**`spOv` is dangling.**~~ **FIXED 2026-09-15.** It was driven by
  `StackStage` and read by nothing outside `JopPipelineTestRom`, so `EXC_SPOV`
  was never raised in any configuration and `JVMHelp`'s recovery was dead code.
  Now routed `StackStage -> JopPipeline -> JopCore -> Sys`, which raises
  `EXC_SPOV` on its rising edge (sticky level, so an edge; placed after the
  write decode so a hardware overflow wins a same-cycle software write).

  RED -> GREEN on `jvm.DeepAll` in the non-cache BRAM sim:

  ```
  before   DeepRecursion                             <- then 60M cycles of nothing
  after    DeepRecursion Uncaught exception: StackOverflowError
  ```

  **And the recovery is real, contrary to the "EXC_SPOV can do nothing" worry**:
  `JVMHelp.except()` resets SP to `Const.STACK_OFF` BEFORE handling, so the
  handler is not asked to run on a full stack — which is what the 16-word margin
  in `stackOverflowThreshold = (1 << ramWidth) - 1 - 16` is for. That code had
  never executed.

- ~~**Spill region unchecked against the 16-bit virtual SP.**~~ **FIXED
  2026-09-15**, by the same mechanism. `spOv` was computed only in the
  single-RAM branch, so a CACHED stack had no limit at all: past its region a
  core's spill address runs into the next core's (bases are carved downward,
  `memWords - (cpuId+1)*words`) or off the end of memory for core 0 — silently,
  because a spill is just a DMA write. `StackCacheConfig` now carries
  `spillWords` from `stackRegionWordsPerCore`, and the cached branch faults at
  `scratchSize + spillWords - 16`, the same margin the single-RAM threshold
  leaves. `spillWords = 0` (unbounded) only when `spillBaseAddrOverride` supplies
  a base whose extent the config cannot know.
- **DDR2 reserves 8192 words/core for a stack cache it never enables**
  (`JopTop.scala:502-505` vs `:515`) — the A-E115FB loses 32 KB of heap for
  nothing. **AND SO DOES MULTI-CORE DDR3, which is worse and IS testable**
  (2026-09-15). The reservation is unconditional for `isDdr3 || isDdr2`, while
  the enable is `(isDdr3 && cpuCnt == 1) || (isSdr && board.useStackCache)`:

  | config | reserves | enables | wasted |
  |---|---|---|---|
  | DDR2 A-E115FB | 8192 | no | 32 KB |
  | DDR3 1 core | 8192 | yes | none |
  | **DDR3 N cores** | **8192 × N** | **no** | **N × 32 KB** |

  `wukongDdr3Smp-6` loses **192 KB** of heap; an 8-core build 256 KB.

  **FIXED 2026-09-24**, by the prescription this note gave itself — the DDR
  branch now carries the same predicate as the enable:

  ```scala
  stackRegionWordsPerCore = if (effectiveUseStackCache(sys)) 8192 else 0
  ```

  | cores | usable words before | after | recovered |
  |---|---|---|---|
  | 4 | 67,076,096 | 67,108,864 | **128 KB** |
  | 6 | 67,059,712 | 67,108,864 | **192 KB** |
  | 8 | 67,043,328 | 67,108,864 | **256 KB** |

  Confirmed in the GENERATED RTL, not by arithmetic: `wukongDdr3Smp 4` now
  emits `32'h04000000` (67,108,864 words) for `IO_MEM_SIZE`, and the reserved
  value `0x03FF8000` appears nowhere in it.

  RED-PROVED first: `StackSpillGeometryTest` gained `wukongDdr3Smp 4` and
  `wukongDdr3Smp 8` plus an assertion that a config WITHOUT a stack cache
  reserves nothing, and failed with *"wukongDdr3Smp 4 has no stack cache, but
  Const carries base=0 words=8192"*. The preset list had only single-core DDR3
  before, which is why the guard written earlier in the day did not catch this.
  `sbt test` 680/680.

  **The DDR2 half is fixed by the same line but CANNOT be verified**: the
  A-E115FB is powered off ([item 148](../current-status.md#item-148)). `effectiveUseStackCache` is
  false for DDR2 entirely, so its 32 KB comes back too — recorded as
  fixed-but-unverified, not folded into the tested claim.

  **Same class as the spill-base defect** found at the start of the same day:
  one predicate written twice, the copies free to disagree. Both now resolve
  through `builtCoreConfig`.
  **SDR is clean** — that branch gates the reservation on `board.useStackCache`,
  the same predicate as the enable, so the two cannot disagree. The EP4CGX150
  reserves nothing (`useStackCache = true` appears once in `Board.scala`, on
  `WukongXC7A100T`). So this is not "the reservation is wrong": one branch of
  the same `if` gates it and the other does not. Fix by giving the DDR branch
  the same predicate; verifiable on Wukong SMP by watching `GC.freeMemory()`
  rise by N × 32 KB.

---

**2026-09-15 — MEASURED, and the framing above is wrong in two ways.**

**1. It is a REGRESSION, not an absent feature.**
`docs/analysis/stack-cache-debug-log.md` is headed *"RESOLVED (Bug #29) … The
DeepRecursion test (200-level recursion) passes. All 58 JVM tests pass."* The
fix it names is still present and wired (`bcfetch.io.stall := fetch.io.frozen`,
`fetch.io.extStall := stackRotBusy`). So this test used to pass and no longer
does — decay, not absence. First suspect for a bisect: `4ba87fc` "jpc free-runs
during a memory-wait freeze" and its same-day `470f050` Revert, which touch
`JopPipeline.scala` and `FetchStage.scala` — exactly the area bug 29 was about.

**2. It fails ON HARDWARE, in the shipped topology.**
`xc7a100tDbSerial` (DDR3, single core, stack cache on), DoAll with
`DeepRecursion` inserted: the board printed **`DeepRecursion failed!`**. So the
`separateStackDmaBus = true` harness is not what makes it fail — that caveat
mattered and was checked before any debugging began.

**And rotation WORKS.** Sim, `maxSp = 1905`, **14 spills / 7 fills**, states
SPILL_S/SPILL_W/FILL_S/FILL_W/ZERO_F all reached, bank bases progressing cleanly
64/256/448 → 640 → 832 → 1024 → 1216 → 1408 → 1600 → 1792 and sliding back down.
14/7 is *correct*: descending both evicts the top bank and fills the one below.
The testbench's own `bankMismatches=0 ramDoutMismatches=0`. The cache does its
job and the recursion still returns the wrong value.

The trace does confirm finding #4 concretely — after the first spill the banks
hold 64-255, 448-639, 640-831, i.e. a **192-word hole at 256-447**, because the
victim is chosen by index rather than address.

**Depth on ordinary code, for calibration**: `DoAll` peaks at SP **216**,
`JbeBench` at **169**, against a 576-word resident window, neither rotating.
That is NOT evidence of headroom — it measures how shallow the test and
benchmark code is. The only code that goes deep is the code that is broken.

**Without the stack cache `DeepRecursion` does not fail, it HANGS** — 60M
cycles, test name printed, nothing after, no exception. That is finding #5
(`spOv` dangling) biting on *every* non-stack-cache board, the EP4CGX150
included: stack overflow wedges the core instead of raising `EXC_SPOV`, and
`JVMHelp.java:110-113`'s recovery cannot run.

Note the architecture argument against prioritising `EXC_SPOV`: raising it needs
stack, and the microcode fallback needs stack, so it can only ever be "die
loudly". The stack cache IS the headroom mechanism, which is why the cache bug
outranks the exception.

**Two dead instruments found while measuring this:**

- Every stack-cache counter in `JopStackCacheSim` sat inside
  `if (deepRecursionStarted)`, set only when the UART prints "Deep" — and
  DeepRecursion is excluded from DoAll, which is the app that sim runs. After
  30M cycles and 128 passing tests it printed `spills=0 fills=0 maxSp=0`
  unconditionally. Now counted every cycle regardless of app.
- The exclusion comment is circular: `DoAll.java:140` says "Run via
  JopStackCacheSim which includes it explicitly", and that sim runs `DoAll`.

**Coverage is zero.** `JopStackCacheSim` is not in CI, and it passes
`separateStackDmaBus = true` with a private 64 KB spill RAM — a topology no real
build uses (`JopCluster.scala:47` defaults it false; `JopTop` never sets it). So
"3-bank rotation verified in BRAM" was verified against an isolated, zero-based
spill memory with no arbiter contention and no address wrap — the two things the
overrun finding is about. `DeepRecursion` is excluded from `DoAll` and runs
nowhere automatically; it allocates nothing, throws nothing and uses no threads,
so it exercises none of the above.

**[Item 14](../current-status.md#item-14) is partly stale**: per-core spill bases landed
(`JopCoreConfig.scala:543-545`). The unbounded region SIZE is the real gap.

---

**2026-09-26 — THE STARTUP FAULT IS LOCALISED. Core 1 is running core 0's
serial DOWNLOAD HANDSHAKE, and it got there before it was ever released.**

Measured, not argued, and it took no new hardware and no resynthesis. The
instrument was already in the failing bitstream: `JopCluster` hangs two probe
banks off the GC root port's spare targets (`8 + core`, `12 + core`), and
`stateCounters(i)(0)` is core `i`'s **live microcode pc concatenated with its
jpc** (`JopCluster.scala:535`). Core 0 can read where core 1 actually is, while
it runs.

`SmpDeepFlush` now does, on its failure path (`probeCore1`). One 12-run soak of
`wukongSdrSmp 2 75 baud=1000000`:

| arm | runs | failed | core 1 pc when it failed |
|---|---|---|---|
| gc-then-release | 7 | **6** | 54, 61, 64, 67, 69, 72, 75 |
| release-then-gc | 5 | **0** | — |

Fisher one-sided, p = 0.0076, and it reproduces the earlier 5/6 vs 0/6.

**EVERY ONE OF THOSE ADDRESSES IS INSIDE `rdy_poll`** — 0x34..0x4b, i.e. 52..75,
the serial downloader's "send 0xAA, poll for the host's 0x55 ACK" loop inside
`cpu0_load`. 54 is `rdy_poll+2` and 75 its timeout tail, so the pc sweeps the
whole loop: core 1 is EXECUTING, not frozen. `halt` is identical in both
samples, so it is not being held halted; `exc` is 0, so it never faulted;
`bmbOut` (BMB commands issued minus responses received) is 0, so no response was
lost. `jpc` is 0 in every sample — core 1 has never executed a single bytecode.

**AND THE PRE-RELEASE BASELINE IS THE CLINCHER.** The probe samples core 1's pc
into a static in the instant BEFORE `Native.wr(1, IO_SIGNAL)` (printed later, so
the measurement does not put UART traffic inside the window whose ordering is
under test). On all six failures that baseline is ALREADY in `rdy_poll`:
59, 63, 64, 66, 69, 71. Core 1 had left the park loop and entered the downloader
**before core 0 wrote the release signal at all.** It escaped a spin on a signal
that was still zero.

**THE LATCH THAT MAKES IT PERMANENT** — `asm/src/jvm.asm:340-356`, ROM 0x0e-0x20:

```
cpux_loop:  read io_signal;  bz cpux_loop    // spin while zero
            read io_signal;  bz cpu0_load    // read AGAIN -- if zero now, BECOME CORE 0
            jmp cpux_boot
```

The second read re-samples a level the first read already cleared, and its zero
case does not go back to waiting: it sends the core into `cpu0_load`, the serial
download handshake, which loops forever with no exit. **One corrupted read of
`io_signal` permanently hijacks a core into the downloader.** `cpux_boot`
(0x11f) goes straight to `invoke_main` and has no path to `rdy_poll`, and
`cpu0_load` has only two entries — `bz cpu0_load` at 0x0b (the `io_cpu_id` read
returned 0) and this one at 0x1d — so the route is one of those two.

It is 0x1d, by the arm asymmetry: 0x0b is executed at BOOT, identically in both
arms, long before core 0 picks an arm in Java. A misread there would fail
release-then-gc at the same rate. That arm has now failed 0 of 11.

**THE MECHANISM, and every measurement fits it:**

1. Core 1 spins on `io_signal` at 0x0e-0x14; it is still zero.
2. Core 0's pre-release GC halts core 1 and flushes its stack-cache banks
   through the shared memory path.
3. One `ldmrd` returns a **spuriously nonzero** value -- core 1 escapes early.
4. It re-reads `io_signal`, gets the true zero, and takes `bz cpu0_load`.
5. It spends the rest of the run sending 0xAA at a host that is not listening.

That accounts for the arm asymmetry (only gc-first collects while core 1 is
still in the spin), for 0 of 9 failures without a stack cache (no flush, no
contention), and for nine X-randomised sim seeds finding nothing (a simulated
memory returns correct data). `bmbOut 0` says the transaction COMPLETED and
returned the wrong value, which is also why the arbiter-contention testbench
[the flush testbench note](../current-status.md#item-133) proposed would have found nothing.

**SO THERE ARE TWO DEFECTS, and the second is the root cause:**

- **The latch (microcode).** A transient read error becomes a permanent hang,
  and the branch target is nonsense for a release protocol. Prescription:
  `bz cpu0_load` -> `bz cpux_loop` at `jvm.asm:355`, which turns the second read
  into a genuine debounce -- two consecutive nonzero reads to proceed, zero goes
  back to waiting. It changes ONE ROM WORD and shifts no addresses, so a
  rebuilt bitstream is a near-perfect A/B against the 6-of-7 rate above.
  UNPROVEN until that synthesis runs; not applied yet for exactly that reason.
- **The corrupted read (memory path).** An `io_signal` read returning the wrong
  data while the core is halted and its stack cache is being flushed. Same shape
  as the two `AlteraSdramAdapter` bugs that cost days on item 1 -- a response
  dropped or misordered **while the consumer is stalled** -- and here the
  consumer is stalled precisely because it has been halted for the flush.

**2026-09-30 — "MITIGATED SO IT CANNOT HAPPEN" IS NOW MEASURED ON BOTH ROUTES, not
argued. The debounce's own escape route was untested; it is not any more.**

The debounce needs TWO consecutive nonzero `io_signal` reads to proceed, so a
single spurious nonzero returns the core to the spin. But two in a row still fall
through to `jmp cpux_boot`, and with the signal unset that is an **EARLY BOOT** —
core 1 entering `main()` before core 0 released it. `SmpDeepFlush` checked *"core 1
never parked"* and had never checked *"core 1 parked TOO SOON"*, and in this app an
early boot would probably still PASS because the `ready`/`done` handshake absorbs
it. So 0-of-23 "no hangs" said nothing about it.

There was an argument that it cannot happen — the two reads are separated by a
`wait`, a halt raises `bsy`, so a halted core parks INSIDE the first read and cannot
reach the second until the halt releases, leaving at most one read corrupted; and
the transient is halt-correlated, with **103 release-then-gc runs across every soak
and 0 failures**. But that is inference from an arm asymmetry, and four mechanism
hypotheses have already died in this item.

So it is now instrumented: `earlyMain` (was `c1Main` already set?) and the parked
`bootPc`, both sampled in the instant before `Native.wr(1, IO_SIGNAL)` and printed
on the PASSING path too, because that is where an early boot would hide.

**34 runs on the shipping bitstream (debounce in, WNS +0.243 ns):**

| | result |
|---|---|
| hangs, gc-first | **0 of 17** here; **0 of 40** pooled over all shipping-state runs (95 % upper bound 7.2 %) |
| early boots | **0 of 34** (95 % upper bound 8.4 %) |
| `OK (three banks + rotation)` | 34 of 34 |
| `bootPc` at the release | 15..22 in every run — all inside the park loop 0x0e..0x16 |

That last row is the substantive one: core 1 was demonstrably still parked in
`cpux_loop` at the moment of release in all 34 runs.

**SO THE ACCURATE CLAIM IS:** the observed failure cannot recur, and the alternative
route the mitigation could have opened does not occur — both measured rather than
reasoned. What remains is the underlying transient, unfixed and latent, whose only
effect now is that a core occasionally takes an extra turn round its wait loop.

**2026-09-30 — THE CLOCK SWEEP IS INCONCLUSIVE, and it caught me quoting an
inflated baseline. The residual transient is ~14-27 % at every clock that works,
and resolving the difference is not affordable.**

The question was whether the remaining transient is TIMING-MARGINAL, which would
explain why no simulation vehicle reproduces it (Verilator has no notion of slack)
and would move the hunt to timing reports. Matched arms — **byte-identical image**
(`1ee54287`), identical microcode (ROM 0x1d = 0x185, pre-debounce so the symptom is
visible), both verified in the bitstream before counting a run:

| clock | WNS | gc-first failures | |
|---|---|---|---|
| 75 MHz | +0.243 ns | **4 of 15 (27 %)** | matched control |
| 70 MHz | +0.862 ns | **2 of 14 (14 %)** | 3.5x the slack |

One-sided Fisher: **p = 0.36**. Nothing supported.

**AND THE BASELINE I HAD BEEN QUOTING WAS INFLATED.** The 12-of-31 (39 %) figure
came from a DIFFERENT image, taken before the read detector was added. On the
matched image the same 75 MHz clock gives 27 %, and 39 % vs 27 % is itself p = 0.32
— i.e. consistent with noise. So the first pass at this sweep ("39 % vs 14 %,
p = 0.096, suggestive of timing") was an artefact of the image confound, which is
the THIRD time in this item that comparing against an earlier-recorded number under
since-changed conditions produced a wrong conclusion. The paired A/B exists to
prevent exactly that WITHIN a run; it was reintroduced BETWEEN runs three times.

**WHY THIS STOPS HERE.** Distinguishing 27 % from 14 % at 80 % power needs roughly
150 gc-first runs per arm — about 600 runs at ~45 s each, seven hours of board time
— for a fault that is now LATENT (the debounce means a mis-reading core retries and
boots). Pooling the matched arms gives **6 of 29, ~21 %**, and that is the best
estimate of the transient's rate.

**A REAL BY-PRODUCT: 60 MHz DOES NOT BRING UP THE SDRAM.** That build is otherwise
healthy — MET at **WNS +1.338 ns**, image byte-identical, ROM verified — but the
download completes and the board never returns its checksum, so the microcode hangs
at the end of the transfer. The SDRAM phase is passed as a fixed **-3.0 ns**
(`Makefile`, `-shift -3.0`), tuned for 75-100 MHz; at 60 MHz it lands elsewhere in
the data window. **So this board's clock is only bring-up-proven at 70-100 MHz**,
and any future attempt to reclock it below that needs a phase sweep first. 80 MHz is
also unusable: it misses timing by **-3.303 ns**.

**WHERE THE TRANSIENT HUNT NOW STANDS — four hypotheses eliminated by measurement:**

| hypothesis | eliminated by |
|---|---|
| generic read-path corruption | hardware: 612 halt events, 0 bad of 186.9M checks, p = 5.6e-58 |
| one-bit address error returning `io_cpu_id` for `io_signal` (they differ in bit 0 of a 4-bit mux select) | hardware: 180 halt events, 19.6M reads, 0 bad, detector proven armed by clearing io_signal first |
| the read value never reaching A (so `zf` is stale and `bz` is not taken) | sim: A = 0 at the `bz` across 24 freeze phases, reference arm armed |
| branch target destroyed (`brdly`) | hardware: no effect on the failing image, p = 0.77 |
| timing-marginal | **inconclusive**, p = 0.36, and not affordable to resolve |

The only vehicle left is CLUSTER-LEVEL simulation — two cores, real arbiter, real
memory — because that is the entire difference between the benches that cannot
reproduce it and the hardware that does. That is a significant build, and the
`JopCore`-level attempt short of it failed its own teeth check.

**2026-09-29 (SECOND MECHANISM FOUND AND FIXED — one ROM word, 35 % to zero) —
the startup fault is closed, and the transient behind it is now LATENT rather than
fatal.**

`asm/src/jvm.asm:356`: the second `io_signal` read's `bz cpu0_load` now reads
`bz cpux_loop`. Same DEPTH-30 image throughout (`md5 c8fc3303…`), same board, same
baud, arm randomised per run:

| bitstream | gc-first failures |
|---|---|
| pre-fix RTL | 7 of 21 (33 %) |
| branch-target fix only | 12 of 31 (39 %) |
| **+ the one ROM word at 0x1d** | **0 of 18** |

One-sided Fisher against the branch-fix-only arm: **p = 1.5e-3**; against the
pre-fix arm, **p = 7.6e-3**. All 34 runs now report
`SmpDeepFlush OK (three banks + rotation)`. Exactly ONE ROM word differs
(0x01d: 0x185 -> 0x1b0, both `bz`, 4096 words, no address shift), timing is
bit-identical (MET, WNS +0.243 ns, 15,039 LUTs), and the new word was verified
present in the bitstream's ROM init before the runs — not inferred from the build
exiting 0.

`SmpGcTest` re-validated on the new ROM, 3 of 3 PASS, `timing=MET crash=0`,
`STACKROOT: ready 1 after 0 spins`, `minors 10 verified 192 errors 0`, `SMPGC OK`.
That matters because the ROM changed for **every board**, not only this preset.

**WHAT IS PROVED: THE ROUTE.** Every failure entered through `bz cpu0_load` at
0x1d. Redirecting that one branch removes the failure completely, so the route is
measured rather than argued.

**WHAT IS NOT PROVED: WHY THE CORE GOT PAST 0x14.** Reaching 0x1d at all means the
FIRST `io_signal` read returned nonzero while the signal was zero. Two candidates
remain and this change is blind to both, because it makes both harmless:

- a genuinely spurious nonzero read (the read-path hypothesis, still untested — the
  `JopCore` vehicle for it failed its own teeth check), or
- the `bz cpux_loop` at 0x14 lost by some mechanism the `brdly` hold does not
  cover; the transparency property covers the park loop under the flush and passes.

So the transient is **real, unexplained, and now LATENT**: a core that mis-reads
goes back to waiting and boots on the next iteration instead of being hijacked into
a downloader with no exit. **"The startup fault is fixed" is now supportable. "The
read path is sound" is not**, and the green soak must not be read as saying so.

**THE SHAPE OF THE WHOLE THING, which is the transferable part.** The microcode
latch turned any transient into a PERMANENT hang, and that is what made two
different transients present as one intermittent fault with one signature. Image
layout then decided which of the two you were looking at — so validating on one
image and declaring the fault fixed was always going to mislead, and did, twice.
The latch was identified early in this item and deprioritised as "a mitigation, not
the repair"; it turned out to be the change that closed the symptom on the image
where the transient hunt had no measurable effect at all. **Removing a fault's
ability to latch is worth doing before its cause is known**, both because it is the
robustness win and because a non-latching fault is far easier to study.

**2026-09-29 (THE REAL RESULT) — THERE ARE TWO MECHANISMS, NOT ONE. The fix
eliminates the fault on one image and does NOTHING on another, and "the startup
fault is fixed and hardware-validated" is wrong as stated.**

Same image bytes, same board, same baud, arm randomised per run — only the
bitstream differs:

| image | pre-fix | post-fix | two-sided p |
|---|---|---|---|
| DEPTH 2 | 6 of 7 (86 %) | **0 of 13** | **1.8e-4** |
| DEPTH 30 | 7 of 21 (33 %) | **12 of 31 (39 %)** | **0.77** |

Both comparisons are individually clean. On the deep image the branch-target fix
makes **no measurable difference at all**.

**SO THE SYMPTOM HAS TWO CAUSES.** The branch-target defect is real — traced in
simulation cycle by cycle, red-proved, and its removal took the DEPTH-2 image from
86 % to zero. On the DEPTH-30 image something else dominates at ~35 % and is
untouched by it. The second mechanism's signature is identical in all 11 failures:
core 1 inside `rdy_poll` BEFORE the release, `bootSp` 66-67, live pc moving,
`exc 0`, `bmbOut 0`, and **0 failures in the release-first arm across 24 runs on
both bitstreams**.

**WHAT THIS CORRECTS.** Layout does not change the RATE of one bug, as this item
has assumed since the paired A/B was designed — it changes **WHICH BUG YOU SEE**.
Every claim of the form "the startup fault is fixed" in the entries below is
therefore too broad; the supported claim is that ONE MECHANISM of it is fixed,
verified on one image. And the reason it was not caught sooner is that the
validation image was chosen for an unrelated reason (DEPTH 2 keeps sp under the
no-cache `spOv` threshold of 239) and then never revisited when it became the
evidence.

**WHAT IS LEFT, and it is now well posed.** `cpu0_load` has exactly two entries.
`bz cpu0_load` at 0x0b tests `io_cpu_id`, which is `B(cpuId, 32 bits)` — a literal
in the read mux — so core 1 cannot take it. With branch-loss removed by the fix,
the only remaining route is **`bz cpu0_load` at 0x1d: the SECOND `io_signal` read
returning zero after the FIRST returned nonzero**. That requires a spurious
nonzero on the first read — the read-path hypothesis, which no test in this item
has managed to exercise.

**THE DISCRIMINATING EXPERIMENT IS ALSO THE FIX.** `asm/src/jvm.asm:355` currently
reads `bz cpu0_load`; making it `bz cpux_loop` turns the second read into a real
debounce — two consecutive nonzero reads to proceed, and a zero goes back to
waiting instead of hijacking the core into the downloader. If the failures enter
via 0x1d, redirecting 0x1d removes them; if they do not, the rate will not move.
One ROM word, no address shift, and it is a strict improvement regardless: no
release protocol has a use for "this core saw the signal and then did not, so it
should become the loader".

**AND THE HUNT NOW HAS WHAT IT NEVER HAD**: a ~35 % reproduction on a known image
with both bitstreams saved, so a candidate fix is answered by ~25 runs instead of
by argument.

**2026-09-29 (STOPPING POINT) — the read-path vehicle was built and FAILED ITS OWN
TEETH CHECK, so the read hypothesis is neither confirmed nor eliminated. The
residual stays unexplained.**

The plan was a `JopCore`-level test, so `BmbMemoryController` and `Sys` are inside
the DUT and the `io_signal` value comes from the design rather than the harness —
the one thing the transparency property is structurally blind to. It was built:
`JopCoreTestHarness` gained an opt-in `extSync` to drive `syncIn.halted` /
`gcHaltActive`, `cpuId = 1` so the core takes the cpux path, `s_out` held false so
it parks in `cpux_loop`, and a sweep of 24 phases x 3 hold lengths.

**It passed all 72 trials, and that means nothing**, because the teeth check
failed: with `brdly := brdly` REMOVED — the defect known to live in that exact
loop, which the pipeline-level sweep catches at 2 of 24 phases — this vehicle still
reported 72 clean trials. A test that cannot see a known bug in its own DUT cannot
be trusted about an unknown one.

**A diagnostic to find out why did not run either** (`scDebugRotState` was not
present in the compiled model), so whether `rotBusy` ever rises in that harness is
still unknown. **Both the vehicle and its diagnostic have been reverted rather than
committed**: an unused capability added for a test that did not work is a liability,
and a green test that proves nothing is worse than no test.

**WHAT A WORKING VERSION NEEDS**, for whoever picks this up:

- Establish FIRST that the fetch stage freezes at all in that harness — count
  cycles with `fetch.io.frozen` high and the `rotState` values reached, and fail
  the test if either is empty. Every vehicle in this item that produced a false
  result did so by not checking it was armed.
- The likely reason it is not armed: the halt arrives as `syncIn.halted` ->
  `Sys.io.halted` -> `memBusy` -> `bsy`, which freezes ONLY at a `wait`. For
  `extStall` to fire, `gcFlushReq && anyDirty` must hold, and whether the park loop
  dirties a bank in that config was assumed, not measured — the pipeline bench
  measured it (`dirty 1` in its traces) and the core-level one did not.
- Hold lengths of 4/12/40 cycles may all be shorter than the flush needs (~86
  cycles in the pipeline bench), so the un-halt may land before anything happens.

**WHERE ITEM 133 ACTUALLY STANDS:**

| | state |
|---|---|
| fetch freeze destroys pending branch targets | **FIXED**, red-proved, hardware-validated 6/7 -> 1/19 (p = 2.0e-4) |
| freeze transparency for the park loop | **GUARDED** by a property with teeth (red-proves the old bug at 2 of 24 phases) |
| `jpdly`, the jump half | held by symmetry, **UNPROVEN** — two vehicles could not arm it |
| residual ~1 in 19 | **OPEN**, cause unknown, NOT depth-related |
| read path (spurious `io_signal`) | **UNTESTED** — vehicle failed its teeth check |
| multi-bank + rotation coverage | **RE-VALIDATED** post-fix: 15 of 16 runs sp 1171, three banks + rotation, OK |

**THE NEXT MOVE IS HARDWARE, NOT SIMULATION.** Four simulation vehicles in this
item produced plausible results that dissolved under a control (the flush
testbench's claimed dirty-bank coverage, the synthetic `jmp` ROM that could not
arm, the jump test that mis-served a read across a freeze and manufactured a
convincing defect, and this one). The residual is ~5% per gc-first run and the
probe already reports core 1's live pc, so 40-60 runs at one fixed configuration
would bound the rate and collect several failing dumps to compare — which is
cheaper and more honest than a fifth bench.

**2026-09-29 (LATER) — "ONCE THE STACK IS DEEP" IS WRONG TOO, and the failing
run's own probe said so. The residual is ~1 in 19 and depth has nothing to do with
it.**

Three things the entry below gets wrong, all in the explanation rather than the
measurement:

1. **The depth mechanism is contradicted by the data already in hand.** It claims
   DEPTH 30 gives "three dirty banks, three flush passes, roughly three times the
   freeze windows". But the failing run reports **`bootSp 000066`** — core 1 is
   parked in `cpux_loop` with a SHALLOW stack, one dirty bank, exactly as at
   DEPTH 2. A core that never reaches `main()` never runs its recursion, so DEPTH
   cannot change its flush. The mechanism was invented to explain a number.
2. **The number does not need explaining.** 1 of 6 against 0 of 13 is Fisher
   one-sided **p = 0.32**. The two are entirely consistent with one underlying
   rate; there is no depth effect to account for.
3. **And that comparison carries this item's own confound.** DEPTH is a
   compile-time constant, so the two arms are DIFFERENT IMAGES — and this item
   records that the fault's rate depends on image LAYOUT, which is why the paired
   A/B was built to randomise the arm WITHIN one image. Comparing two images
   reintroduces exactly what that design removes.

**WHAT IS ACTUALLY ESTABLISHED:**

- The fix works. Pre-fix 6 of 7 against combined post-fix **1 of 19**, Fisher
  one-sided **p = 2.0e-4**.
- **The residual is real but small: one failure in 19 post-fix gc-first runs,
  ~5%.** Not zero, so something remains. Not depth-dependent.
- **The fetch freeze is now transparent for the park loop**, and that is verified
  by a property with teeth rather than by inspection: the new
  "THE FREEZE MUST BE TRANSPARENT" test requires the pc sequence on non-frozen
  cycles to be IDENTICAL to an unfrozen reference, and with `brdly` removed it
  red-proves the known bug at 2 of 24 phases with the divergence printed:

  ```
  ref  ... 0x016 0x00e 0x00f ...   <- branch taken, 0x016 -> 0x00e
  got  ... 0x016 0x016 0x017 ...   <- branch lost, repeats then falls through
  ```

  With the fix in, all 24 phases match. This replaces the earlier sweeps'
  weakness: they assert the pc stays within the SET of loop addresses, which a
  branch to the wrong address inside that set passes.

**WHAT THE TRANSPARENCY PROPERTY CANNOT SEE, and it is now the leading
candidate.** It supplies `memRdData` itself, so the value delivered to `ldmrd` is
the testbench's, not the DUT's. A spurious read result — specifically when a halt
lands between the `stmra` at 0x0f and the `ldmrd` at 0x12 — would take core 1 out
of the park loop with the pc sequence never misbehaving, and this DUT cannot
produce or detect it. The read verification done earlier does NOT cover it: that
ran in Java, in a RUNNING core's deep frame, 0 bad in ~2.7M checks, and never
exercised the park loop's stmra-immediately-before-a-halt pattern.

**THE NEXT VEHICLE IS A LEVEL UP.** `JopCore` rather than `JopPipeline`, so
`BmbMemoryController` and `Sys` are inside the DUT and the read path is the
design's rather than the harness's. Then the same phase sweep over a halt arriving
mid-read, asserting the value `ldmrd` receives equals what `Sys` presented.

**AND A PATTERN WORTH NAMING**, three times in one session: a real delta
(0.213 ns; 1-of-6 vs 0-of-13) got a plausible mechanism attached to it before
anyone checked whether the delta needed one. Both times the refuting evidence was
already collected. The rule that keeps being relearned: quantify the difference
before explaining it.

**2026-09-29 — THE FIX IS NOT COMPLETE. The startup fault still reproduces at
1 in 6 once the stack is DEEP, and the "gone on the board" claim below is wrong.**

Re-running the multi-bank/rotation coverage on the fixed freeze — `DEPTH = 30`,
sp 1171, three banks plus rotation, which is what this app was written for — put
the fault back:

| configuration | gc-first runs | failed |
|---|---|---|
| pre-fix, DEPTH 2 | 7 | **6** |
| post-fix, DEPTH 2 | 13 | 0 |
| post-fix, **DEPTH 30** | 6 | **1** |
| post-fix, DEPTH 30, release-first | 10 | 0 |

The failing run carries the SAME signature, so this is the same defect and not a
new one:

```
core 1 never parked. never reached main()
bootPc 000053 000069  bootSp 000066   <- 0x35, 0x45: already in rdy_poll
core1 A: pc 000068 jpc 0 halt 358526 bmbOut 0 exc 0 sp 67
core1 B: pc 000056 jpc 0 halt 358526 bmbOut 0 exc 0 sp 65
```

pc inside `rdy_poll` BEFORE the release, moving between samples, no exception, no
lost bus response, `jpc` 0. Core 1 is in the downloader again.

**WHY DEPTH MATTERS, and why the DEPTH 2 result was not enough.** At DEPTH 2 core
1's stack is sp 191 — bank 0 only, so ONE dirty bank and ONE flush pass per halt.
At DEPTH 30 it is sp 1171: three dirty banks, three flush passes, plus rotation.
Roughly three times the freeze windows per halt, so a small residual per-freeze
probability becomes visible. **0 of 13 at DEPTH 2 was not evidence of a complete
fix; it was evidence that the shallow case is a weak detector.** The deep
configuration is the sensitive one and should be the vehicle from here.

**WHAT IS STILL TRUE.** Fisher one-sided on pre-fix 6/7 against the combined
post-fix 1/19 gives **p = 2.0e-4**, so holding `brdly` removed the dominant
vulnerable cycle — the phase sweep's one-in-ten — and that part is real,
red-proved and hardware-measured. What is wrong is only the word "gone".

**WHAT TO SUSPECT NEXT**, in order of how cheaply it can be tested:

- **`jpdly`, the untested half.** Held by symmetry, and two vehicles could not
  arm a red proof for it (see the ignored test in
  `MicrocodeParkLoopFreezeTest`). A deeper stack executes more microcode during
  each freeze, so a frozen `jmp` is likelier here than in the shallow case.
- **`jpaddr`/`jfetch`, the bytecode dispatch target.** It has the HIGHEST
  priority in the pcMux and is not in the freeze's hold list either.
  `bcfetch.io.stall := fetch.io.frozen` is supposed to hold `jpc`, `jinstr` and
  `jbcAddr` together, and [item 29](../current-status.md#item-29) records a fix for freezing two of
  the three — but nothing tests that `io.jpaddr` itself survives a freeze.
- **A STALE hold rather than a lost one.** Holding is only correct if the register
  already carries the right target when the freeze starts. If a freeze begins on
  the cycle a target is being COMPUTED, the hold preserves the previous
  instruction's target — a wrong jump rather than a missing one. The 40-phase
  sweep shows this does not happen for the park loop's `bz`; it is unverified for
  every other branch and jump in the microcode.

**AND THE MEASUREMENT VEHICLE IS READY.** `SmpDeepFlush` at DEPTH 30 reproduces at
~1 in 6 with the probe already reporting core 1's live pc, so the next
investigation does not need new instrumentation — only more runs to localise which
instruction the freeze is landing on. Note the earlier runs all report
`spills=20 fills=10`-class rotation, so the flush and rotation paths are both
active in the failing window.

**2026-09-29 — THE 0.213 ns WAS NOT THE FIX. It is placement noise on a path the
fix is not on, and the critical path is somewhere worth knowing about.**

The entry below attributes the WNS drop from +0.456 ns to +0.243 ns to "routing on
the `pcMux` path". **Wrong**, and asserted three times without looking at the
report. The worst path in BOTH builds is the memory controller:

| | source | destination | levels | route % |
|---|---|---|---|---|
| baseline, +0.456 ns | `cores_0/memCtrl/addrReg_reg[19]` | `cores_0/memCtrl/FSM_sequential_state_9_reg[4]/CE` | 22 | 69.2 % |
| with fix, +0.243 ns | `cores_1/memCtrl/addrReg_reg[15]` | `cores_1/memCtrl/FSM_sequential_state_9_reg[0]/CE` | 22 | 68.9 % |

Same structure, different core and different bit — i.e. **which instance of that
path happened to route worst**, which moves run to run. `brdly` and `jpdly` are in
the fetch stage and appear nowhere in either path. On the evidence available the
fix is **timing-neutral**, and the board-wide timing re-check its supposed 0.2 ns
cost would have justified is not needed on its account. The lesson is the one this
document already records about reading the FINAL report rather than reasoning from
a number: a plausible mechanism for a delta is not evidence that it caused it.

**AND THE CRITICAL PATH IS A FINDING IN ITSELF.** `wukongSdrSmp 2 75` is limited
by `BmbMemoryController`'s address register feeding its own FSM state enable — 22
logic levels and **69 % ROUTE DELAY**, which is a placement problem more than a
logic-depth one. [Items 5](../current-status.md#item-5) and [31](../current-status.md#item-31) attribute this family's
clock ceiling to the BMB **arbiter**; on this build the worst path is inside
`memCtrl`, not the arbiter. One board at one core count does not overturn those
items — the arbiter may well dominate at higher core counts or on the DRAM paths —
but it is a measured counter-example and the first place to look if this preset
ever needs a faster clock.

**2026-09-28 (SCOPE CORRECTED, and TWO NEGATIVE RESULTS) — the branch bug needs
an EXTERNALLY triggered freeze, so it is SMP-only. It is NOT this item's
`DeepRecursion` failure and NOT [item 63](../current-status.md#item-63).**

The entry below says "every stack-cache configuration has this". **That is too
broad**, and two controls show why.

**1. `DeepRecursion` was ALREADY GREEN before the fix.** The obvious next thought
after finding the bug was that it also explained this item's headline failure —
`DeepRecursion` returning the wrong value while rotation is structurally perfect
(14 spills / 7 fills, `bankMismatches=0`), which is exactly what a lost branch
looks like. Measured instead of assumed: `JopJvmTestsStackCacheBramSim` on
`JvmTests/DeepAll`, run with the fix and then again with the two holds removed:

```
with the fix     DeepRecursion ok   spills=20 fills=10 maxSp=1905
WITHOUT the fix  DeepRecursion ok   spills=20 fills=10 maxSp=1905
```

Byte-identical, same detection cycle (744309). So `DeepRecursion` was repaired by
one of the September changes — victim-bank-by-address, the `spOv` routing, the
spill bounds — and **not by this fix**. The hypothesis was wrong, and without the
red control it would have been recorded as a second success.

**2. WHY ORDINARY ROTATION IS SAFE, which is what that control really shows.**
Rotation raises `rotBusy` too (`(needsRotation && !canInstantSwitch)` or any
non-IDLE `rotState`), so the reasoning that "every stack-cache build rotates,
therefore every stack-cache build is exposed" looked sound. It is not, and the
phase sweep already contained the answer: exactly **ONE cycle in ten** of the park
loop is vulnerable — the cycle with a branch in flight. A rotation freeze BEGINS
on the stack access that triggered it, so it can never begin on that cycle. The
freeze start is what destroys `brdly`, and rotation's start is synchronised to a
non-branch instruction by construction.

The stop-the-world flush is different precisely because it is **external**:
`gcFlushReq` comes from another core's collector and is asynchronous to this
core's instruction stream, so it can and does land on the branch cycle. That is
the whole exposure.

**3. SINGLE-CORE BUILDS CANNOT REACH IT AT ALL.** `JopCluster.scala:222-235`
tie-offs a lone core's sync port, and `SyncOut.tieOff` sets
`gcHaltActive := False` — *"single core: nothing to flush for"*
(`CmpSync.scala:80`). `Sys.io.gcFlushReq := gcHaltActive && halted` is therefore
false forever on every single-core configuration, `rotState` never enters
`FLUSH_*`, and the only `extStall` source left is rotation, which point 2 shows is
safe.

**SO THE CORRECT SCOPE IS:** the DEFECT is latent in the shared fetch freeze and
would bite any future asynchronous freeze source; the EXPOSURE today is **SMP +
stack cache + the stop-the-world flush**. Nothing single-core is affected, which
also means this fix should not be expected to change any single-core result.

**AND THEREFORE [ITEM 63](../current-status.md#item-63) IS NOT THIS**, on two independent structural
grounds rather than on a judgement call. `wukongSdram` is single-core, so
`gcHaltActive` is hardwired false and no flush can ever run; and even had it been
SMP, `DoAll` peaks at SP 216 against a 576-word resident window and never rotates.
The corruption signature agrees: `#"` where `32` belongs is 0x23/0x22 against
0x33/0x32, **the same bit dropped in two consecutive characters**, which is a
sampling artefact — a lost branch would produce a wrong NUMBER, still printed as
digits. Item 63 stays open on its own terms; it has not been explained.

**2026-09-28 (HARDWARE-VALIDATED) — the startup fault is gone on the board, and
the fix costs 0.213 ns of setup margin.**

`wukongSdrSmp 2 75 baud=1000000`, the same board and the same failing
configuration, with the fix in.

**TIMING FIRST**, because a build can print the right thing while missing timing:

| | baseline | with the fix | delta |
|---|---|---|---|
| WNS | +0.456 ns | **+0.243 ns** | **-0.213 ns** |
| WHS | +0.070 ns | +0.046 ns | -0.024 ns |
| Slice LUTs | 15,046 | 15,039 | -7 |
| Slice Regs | 12,626 | 12,626 | 0 |

MET, so it closes. Area is unchanged — registers identical, LUTs slightly DOWN —
so the cost is routing on the `pcMux` path, not logic. **The remaining margin is
thin and worth re-checking wherever this is enabled at a higher clock or a higher
core count**; [item 8](../current-status.md#item-8) records this family closing at +0.001 ns and
failing one run in seven.

**THE MEASUREMENT.** `SmpDeepFlush`, paired A/B, arm chosen per run from
`IO_US_CNT`:

| arm | pre-fix | post-fix |
|---|---|---|
| gc-then-release | **6 of 7 FAILED** | **0 of 13** |
| release-then-gc | 0 of 11 | 0 of 11 |

Fisher one-sided on the gc-first arms, 6/7 against 0/13: **p = 1.8e-4**.

**THE A/B IS LAYOUT-PERFECT, which is unusual here.** The relinked
`SmpDeepFlush.jop` is **byte-identical** to the image the pre-fix runs used
(`cmp` clean), so the only difference between the two experiments is the
bitstream's RTL — not the image, the board, the clock, the baud or the arm
selection. Every earlier attempt at this comparison had a confound of some kind;
this one has none.

All 24 runs parked core 1 at sp 191 and kept the read verification clean
(~800k iterations x 4 checks per run, 0 bad), which is consistent with a fault
that never corrupted data.

**THE ALL-CORES REGRESSION**, because the fix touches the fetch stage of EVERY
configuration and "the fault is gone" is only half the claim. `SmpGcTest` through
`hw_verify.py`, 3 runs, `timing=MET crash=0 exit=True` on each:

```
STACKROOT: ready 1 after 0 spins      <- where it used to hang forever
R0..R7  lost 0  haltLeak 0  haltWait 355
minors 10 verified 192 errors 0 caught=0@0,
SMPGC OK
```

`sbt test` 689/689 and `make check-build` green before any of this.

**STILL WORTH DOING.** All 24 runs report "one bank only" because `DEPTH = 2` —
chosen to stay under the `spOv` threshold of 239 while the fault was being
measured. The multi-bank and rotation coverage this app was written for (sp 1171,
three banks plus rotation) was validated separately BEFORE the fix and should be
re-run now, since the fix changes the freeze that coverage exercises.

**2026-09-28 (FOUND AND FIXED) — THE FREEZE DESTROYED THE PENDING BRANCH
TARGET. Two lines in `FetchStage`, red-proved in simulation, and the startup
fault is explained end to end.**

`brdly` and `jpdly` were the two registers the fetch-stage freeze did not hold:

```scala
when((pcwait && io.bsy) || io.extStall) {
  pcMux := pc; romAddrReg := romAddrReg; ir := ir; pcwait := pcwait; pc := pc
}   // brdly and jpdly NOT held  <- the defect
```

and leaving them free is not neutral, because `brdly := pc + ir(5 downto 0)` is
**recomputed every cycle**. During a freeze it is recomputed from the HELD pc and
the HELD ir — and the held ir is whichever instruction was in flight, which for a
branch's delay slot is a `nop`, offset 0. So `brdly` becomes `pc + 0`, *"here"*.
A branch latched before the freeze then applies to the address the core is
already sitting at, and the next cycle falls through past the delay slots. **The
branch is not delayed, it is destroyed.**

Everything that looks like the branch mechanism stays intact, which is why this
survived so long: `decode.io.br` IS held (`brReg` is gated by `when(!io.stall)`,
`DecodeStage.scala:410`) and `pcMux := brdly` DOES fire when the freeze lifts.
Only the target has been overwritten.

**THE TRACE, from `MicrocodeParkLoopFreezeTest`** — the real park loop, the real
serial microcode ROM, freeze asserted at cycle 2:

```
 1  pc 0x015  ir 0x1b9  frozen 0  br 0    <- ir = the bz; pc in its delay slot
 2  pc 0x016  ir 0x100  frozen 1  br 1    <- br asserted, freeze begins, pc held
 3..9         ir 0x100  frozen 1  br 1    <- br stays high for the whole freeze
10  pc 0x016  ir 0x100  frozen 0  br 1    <- freeze lifts, br STILL high
11  pc 0x016  ir 0x100  frozen 0  br 0    <- br drops, pc UNCHANGED: target was 0x016
12  pc 0x017                              <- falls through into the second read
20  pc 0x01e  ir 0x185                    <- bz cpu0_load
21            br 1                        <- correctly taken -> the downloader
```

**RED, then GREEN.** Before the fix: escapes to **0x017** — the second
`io_signal` read — at phases 8, 18, 28 and 38, i.e. **period 10, one vulnerable
cycle per lap of the nine-instruction loop**, and identically at freeze lengths
1, 2, 3, 4, 8, 16 and 32. Length not mattering is the tell: the target is
destroyed when the freeze BEGINS, not on the un-freeze cycle the old comment
claimed replays correctly. After holding `brdly`/`jpdly`: **5 of 5 green.**

**TWO CONTROLS, both of which pass, and they carry the argument:**

- *No stimulus at all* — the park loop is a closed cycle, so the sweep is not
  manufacturing escapes. The previous testbench's lesson was that a bench can be
  confidently wrong about what it covers; this is the check for that.
- *The HALT alone, no flush* — clean. `pcwait && io.bsy` can only freeze ON a
  `wait` instruction, and no branch is ever in flight there, so for that arm
  clobbering `brdly` is harmless. `extStall` freezes on ANY instruction, which is
  why the stack cache is what exposed a latent bug in the SHARED freeze.

That second control is the clean version of the `ep4cgx150Smp` comparison the
entry below flags as confounded. The old control's answer was RIGHT —
`ep4cgx150Smp` has `useStackCache = false`, so `stackRotBusy` never rises,
`extStall` is never asserted and the bug cannot fire — but it reached it by
changing board, toolchain, clock and memory controller at the same time. This
arm changes one signal in one DUT.

**WHAT IT EXPLAINS.** A parked core knocked out of `cpux_loop` into `cpu0_load`,
the serial downloader, so core 1 never reaches `main()`: 6 of 7 runs
gc-then-release, 0 of 11 release-then-gc. No corrupted data anywhere, which is
what the read verification independently said (0 bad in ~2.7M checks per run).
`jpc` 0, `exc` 0, `bmbOut` 0, `halt` not advancing — all consistent, because
nothing was wrong except one register's value.

**SCOPE.** Every stack-cache configuration has this, and so would any future user
of `extStall`. The wait-stall arm is safe only by the accident that `wait` is the
only instruction it can freeze on. Not yet validated on hardware: the fix needs a
resynthesis and a rerun of the 6-of-7 arm, which is the remaining step.

**STILL OPEN, and worth a look now the mechanism is known:** [item
63](../current-status.md#item-63)'s one unexplained Wukong SDR startup crash in six runs is a
candidate — same board family, same startup window — but nothing has been
measured, so it is a candidate and not a diagnosis.

**THE MICROCODE LATCH IS NO LONGER THE FIX** but is still worth hardening:
`bz cpu0_load` at `jvm.asm:355` turns any transient into a permanent hang, and
`bz cpux_loop` would make the second read a real debounce. That is defence in
depth, to be judged on its own, not the repair.

**2026-09-28 (later) — THE FLUSH *IS* INVOLVED, and the mechanism is a FROZEN
BRANCH. The correction below over-corrected; the measurement it ordered caught
that.**

Core 1's parked SP, read live off the board on three failing runs:
**66, 66, 67.** `scratchSize` is 64 and is `require`d to be
(`StackStage.scala:30,52` — fixed by the microcode), so bank 0 is 64..255 and a
parked core's stack sits two or three words INSIDE it. `bankDirty(i) := True` on
any pipeline write (`StackStage.scala:633`), and the park loop pushes the `ldi`
constant and the `ldmrd` result and pops them every iteration. So bank 0 is
dirty, `anyDirty` is true, the flush DOES run on a parked core, and `rotBusy` ->
`extStall` IS asserted. The "flush may not be involved" note below is wrong.

**THE RACE, and it predicts the rate.** Three facts that only matter together:

- The halt reaches the core as `bsy` (`fetch.io.bsy := ... || io.memBusy || ...`,
  `JopPipeline.scala:203`, and `memBusy` carries `sys.io.halted`,
  `JopCore.scala:340`). `bsy` freezes the fetch stage ONLY at a `wait`
  instruction — the freeze condition is `pcwait && io.bsy`
  (`FetchStage.scala:229`). So a halted core keeps executing until it reaches a
  `wait`.
- `extStall := stackRotBusy` (`JopPipeline.scala:204`) freezes on **ANY**
  instruction. Its own comment says so: *"Unlike wait-based stall, this can
  freeze on any instruction"* (`FetchStage.scala:224-226`).
- `io.gcFlushReq := io.syncIn.gcHaltActive && io.syncIn.halted` (`Sys.scala`),
  so the flush starts the SAME cycle the halt lands, not after the core has
  parked.

The park loop is 0x0e..0x20 and its `wait`s are at 0x10/0x11, so a core halted
anywhere in 0x12..0x16 is still walking toward them while `extStall` comes up.
Five of the loop's nine slots are `ldmrd`/`nop`/`bz`/two delay slots — and
`brdly`, the branch target, is a register that is NOT in the freeze's hold list
(`FetchStage.scala:229-235` holds `pcMux`, `romAddrReg`, `ir`, `pcwait`, `pc`).
Its inputs are held, so it is stable while frozen; whether the TAKEN branch
survives the un-freeze is a precise cycle question, and the freeze comment
asserts it does ("the frozen instruction replays") without a test.

If it does not, the core falls through 0x15, 0x16 to 0x17, re-reads `io_signal`,
gets the true zero, and `bz cpu0_load` at 0x1d is CORRECTLY taken. Every
measurement fits: no corrupted data (0 bad in ~2.7M checks), pc in `rdy_poll`,
`jpc` 0, `bmbOut` 0, `exc` 0, and ~60% per halt event, which is the right order
for a 5-in-9 landing window.

`decode.io.stall := stackRotBusy` (`JopPipeline.scala:205`) closes the obvious
hole — decode freezes with fetch, so decode cannot walk past the branch while
the PC is held.

**THE DECISIVE TEST, and it needs no hardware and no synthesis.** Drive the REAL
microcode park loop in a pipeline-level simulation and assert `extStall` at every
cycle offset within it, asserting the PC never leaves the loop while `io_signal`
reads 0. That is the same phase sweep `StackCacheFlushTest` does to the DMA,
aimed at the PIPELINE instead — which is what that testbench should have been:
its DUT is StackStage + DMA + RAM, with **no fetch stage and no branches at
all**, so it could not have found this however long it ran.
`JopPipelineTestRom` already exists as a host for exactly this kind of test.

**2026-09-28 — THE READ HYPOTHESIS IS WRONG, AND SO IS THE TITLE ABOVE.**
Two questions from the user broke it, and both were right.

**1. "Core 1 gets a hardcoded cpu id 1, so 0x0b should not be possible."**
Correct, and more strongly than the entry above argued. `IO_CPU_ID` is
`io.rdData := B(cpuId, 32 bits)` (`Sys.scala:459`) -- a LITERAL in the read mux,
fixed at elaboration. There is no memory, no bus and no register in that path to
corrupt. 0x0b is STRUCTURALLY impossible, not improbable; the arm-asymmetry
argument reached the right answer for a much weaker reason.

**2. "How do we get that bad read, and do we see bad reads elsewhere?"**
The read path cannot corrupt the way the entry above claimed. `IO_SIGNAL` reads
`syncIn.s_out`, which is `io.syncOut(i).s_out := io.syncIn(0).s_in`
(`CmpSync.scala:178`) -- a PURELY COMBINATIONAL broadcast of core 0's
`signalReg`, no state and no arbitration -- and an I/O read never leaves the
core, `memCtrl` decodes it locally. **There is no SDRAM, no arbiter and no DMA
response anywhere in that read's path**, so "same shape as the
`AlteraSdramAdapter` bugs" was wrong: that comparison needs a shared response
channel and there is none here.

**AND A HALTED CORE'S READS ARE CLEAN, measured.** `SmpDeepFlush`'s core 1 now
verifies four known values every pass of its deep-frame wait, which is exactly
the window in which core 0 collects:

| runs | reads/run | bad IO_CPU_ID | bad IO_SIGNAL (rd) | bad (rdMem) | bad mem word |
|---|---|---|---|---|---|
| 5 | 669k-803k | 0 | 0 | 0 | 0 |

Exposure is **6 minor GCs per run** -- six halt-and-flush events -- against ~2.7M
checks. The failing window has ~2 halts and fails 6 of 7 runs. Same halts, same
core, same flush, and a Java read loop never mis-reads.

**WHAT SURVIVES: A LOST BRANCH, NOT A BAD VALUE.** Every JOP branch carries two
delay slots -- the `nop`s at 0x15/0x16. If the `bz` at 0x14 or one of its delay
slots is swallowed by a freeze, the core falls through to 0x17, re-reads
`io_signal`, gets the TRUE zero, and `bz cpu0_load` at 0x1d is CORRECTLY taken.
Identical destination, no corrupted data anywhere. That is the family
`extStall := stackRotBusy` makes possible and which an earlier note in this item
suspected before the read story replaced it.

**THE FLUSH MAY NOT BE INVOLVED AT ALL, which makes the heading above wrong.**
The FSM is gated `io.gcFlushReq && anyDirty` (`StackStage.scala:872`) and a clean
cache reports `io.gcFlushDone := !anyDirty && rotState === IDLE` immediately
(:813), with `rotBusy` never asserted and therefore no `extStall`. A core parked
in the microcode `cpux_loop` has barely touched its stack, and microcode locals
live in scratch (0-63), exempt from the cache. If core 1's parked SP is inside
scratch then NOTHING is dirty, no flush runs, and what is left in the failing
window is the HALT alone -- `sys.io.halted` OR'd into `memBusy`
(`JopCore.scala:340`). The probe now samples that SP.

**AND MY OWN TESTBENCH MISSED THE CASE THAT MATTERS.** `StackCacheFlushTest`
sweeps "all 7 non-empty subsets" of dirty banks. The failing configuration is
**zero dirty banks**, which it never tests.

**THE STACK-CACHE CONTROL CARRIES A CONFOUND.** The 0-of-9 arm was
`ep4cgx150Smp 2 60`: different board, different toolchain, different clock,
different memory controller. That is a BOARD comparison, not a stack-cache
control, so "stack-cache-dependent, p = 0.002" overstates what was measured --
the same error [comparison-preset-confounds] already records. The honest control
is the Wukong with `useStackCache` off, same everything else, and it needs a
synthesis.

**What this does NOT change:** core 1 demonstrably ends up executing `rdy_poll`
inside `cpu0_load`, having got there before it was released, and the latch at
`jvm.asm:355` that turns any transient into a permanent hang is real either way.
The prescription stands, but it is a MITIGATION, not the fix -- it stops a
transient from being fatal without saying what the transient is.

**WHAT THIS CORRECTS IN THIS DOCUMENT.** The note above proposing a per-core
UART console for core 1 is superseded: it would have cost a preset, an XDC pin
(`jp1_txd` is constrained by NOTHING today -- it appears only in
`JopTop.scala:160`) and a 25-minute synthesis, to learn whether core 1 reached
Java. The probe banks answered something strictly stronger -- WHERE its pc is --
for a relink. **An instrument already in the bitstream beats a better instrument
that needs a build.** Worth checking for one before designing one.

The flush-FSM testbench's negative result also reads differently now. It was not
wrong, and its suspect ("the arbiter, which this bench does not model") was
wrong: `bmbOut 0` rules out a lost response. What the bench could not model is
a response that arrives with the WRONG DATA, which no amount of arbiter
contention in a single-cycle private RAM will produce.
