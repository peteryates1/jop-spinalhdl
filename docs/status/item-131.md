# ~~Item 131~~ — the card-table clear-all dropped every concurrent mark — **FIXED and hardware-validated 2026-09-02**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 131](../current-status.md#item-131).


> **CORRECTED 2026-09-10 (audit of closed items).** *"`CardTableTest` is in
> neither `.github/workflows/` nor the `Makefile`"* is contradicted two lines
> earlier in its own paragraph and by `ci.yml`, which runs it. It is in CI.
>
> ~~Still open: *"DDR2 (A-E115FB) is BUILT AND UNTESTED"*~~ — **CLOSED
> 2026-10-12**, the board back on the Terasic ([item 148](../current-status.md#item-148)). `ae115fbDdr2`
> at HEAD, timing met: DoAll 68/68 (on `ae115fbDdr2Eth`), `CardMarkTest` CARD OK,
> and a 30-minute `GcStressTest` soak of **3,370,278 rounds** with no fault --
> thousands of minor collections, each clearing this board's 64 KB card table,
> the worst case for the fix. Free memory fell as item 64's staircase does on
> every board (0.400 B/round). `GcPauseTest` and `GcMajorPauseTest` pass too
> (corrupt 0).

**Found 2026-09-01** by boundary review B7. **Verified in full**, both halves.

`CardTable.scala:107-112` — one write port, sweep wins:

```scala
val wrEn   = s1valid || io.clrEn || clrAllActive
val wrIdx  = Mux(clrAllActive, clrAllCnt, Mux(io.clrEn, io.clrIdx, s1widx))
val wrData = Mux(clrAllActive || io.clrEn, B(0, 32 bits), newWord)
mem.write(wrIdx, wrData, enable = wrEn)
```

A mark reaching stage 2 while `clrAllActive` has **both its index and its data
replaced** by the sweep's. No stall, no retry, no backpressure — the mark is
lost. `io.clrBusy := clrAllActive` exists at `:84` and **is read by nothing**
(`grep -rn clrBusy spinalhdl/src` matches only its own definition). Someone
built the signal to gate on and never wired it; that is the whole defect in one
line.

The sweep runs `cardWords32` cycles: **4096** on `ep4cgx150Serial`,
`xc7a100tDbSerial` and `wukongDdr3` (16 KB budget over 8 MB), **16384** on
`ae115fbDdr2` (64 KB over 1 GB — 218 µs at 75 MHz), 2048 on `wukongSdram` and
`colorlightI5Sdram`.

Against that, `GC.java:2230-2239`:

```java
if (cardClearEnabled) Native.wr(-1, Const.IO_CARD_CLEAR);   // starts a 4096-cycle sweep
nurseryAllocPtr = nurseryTop;  youngObjects = 0;
Native.invalidate();
...
Native.wr(0, Const.IO_GC_HALT);                             // resume the other cores
```

`Native.wr` to an I/O register never leaves `State.IDLE`, so `notBusy` stays
true and nothing waits. Eight statements — a couple of hundred cycles at most —
then the world restarts with ~3,900 cycles of sweep still to run.

**Why it is a correctness bug and not a slowdown.** `GC.java:2228` states the
safe direction: "Leaving cards dirty is always SAFE, only slower." A dropped
mark leaves the card **clean**, which is the unsafe direction. A tenure→nursery
store in that window is invisible to the next minor GC, and the canonical
generational pattern lands squarely in it: `allocGen` calls `minorGc()`, returns
the object, and the mutator's next act is usually the `putfield` that links it
into an older object. That object then has no other root → collected while live.

**It matches a mystery already recorded in the source.** `GC.java:194-196`
describes exactly this symptom — *"The card for a cross-generation store is
provably marked, and the holder provably lies in a range scanCards() visits, yet
the reference is still lost"* — and `cardClearEnabled` was added as an A/B to
test the clear as a suspect. The A/B was judged worthless because toggling it
perturbs the heap layout. **The RTL answers it without a rebuild.** Whether this
is also [item 64](../current-status.md#item-64)'s 0.42 bytes/round is a separate question and should
be settled by a test, not by the resemblance.

**Nothing would catch it.** `CardTableTest.scala:46-48` defines `clrAll()` as
*assert, then `waitSampling(nWords + 4)`* — the testbench deliberately waits out
the exact window the software does not, so a lossless-marking test coexists
with a lossy design. That is a test shaped around the defect.

**FIXED 2026-09-02.** `clrBusy` now covers the request cycle, the mark-pipeline
drain and the whole sweep, and is routed `CardTable` → `CardCtrlPort.busy` →
`JopCluster` → every core's `pipeline.io.memBusy`. So `Native.wr(-1,
IO_CARD_CLEAR)` does not return until the table is clear, exactly as
`Native.wr(end, IO_ZERO_END)` already waits for the zero-fill DMA.

Three details that are not obvious:

- **`io.clrAll` is ORed into `clrBusy`.** Both state registers set on the next
  edge, so without that term a core sampling busy in the cycle it issues the
  write reads 0 and does not stall — the defect moved one cycle, not removed.
- **The sweep waits for the mark pipeline to drain** before it starts. A write
  already accepted on the BMB is two register stages from the table, so raising
  busy alone would still lose up to two in-flight marks.
- **Busy is broadcast to every core, not just the issuer.** The dangerous mark
  is another core's: on SMP the mutators resume eight statements after the
  clear. Stalling all of them makes "the world is stopped" true for the sweep's
  duration, which is what the software already assumed.

`sbt test` 666/666, and **hardware-validated on all three toolchains 2026-09-02**
— the change adds a stall term to every card-table build, so one board would not
have been enough:

| board | preset | card shift | sweep | timing | DoAll | GcStressTest |
|---|---|---|---|---|---|---|
| Wukong XC7A100T (Vivado) | `wukongFull` | 512 words | 4096 cyc | MET, WNS **+0.315 ns** | **67/67** | **439,450 rounds** |
| QMTECH EP4CGX150 (Quartus) | `ep4cgx150Serial` | 16 words | 4096 cyc | MET, setup **+0.824 ns** (Slow 100C) | **67/67** | **359,753 rounds** |
| Colorlight i5 (yosys/nextpnr) | `colorlightI5Sdram` | 32 words | 2048 cyc | PASS, **53.93 MHz** post-route | **67/67** | **206,451 rounds** |

Three different card shifts, so three different stall durations, and no board
regressed. All three slack figures are slightly BETTER than the same presets
that morning; that is placement variation, not a gain from adding logic — do not
read it as one.

**Three TOOLCHAINS, but only TWO memory systems.** The EP4CGX150 and the i5 are
both SDR — different controllers (`BmbSdramCtrl32`'s 32→16 bridge against
`BmbSdramCtrlWide`'s 1:1) but the same memory type. An earlier draft of this
entry said "three memory systems"; it was wrong.

**DDR2 (A-E115FB) is BUILT AND UNTESTED — 2026-09-02.** It is the single most
valuable board for this change and the one that did not run:

- its `cardTableBudgetBytes` is **64 KB**, not the 16 KB the others use, giving
  `cardWords32 = 16384` — a **4x longer sweep** than any board above, ~218 µs of
  stall per minor GC at 75 MHz. It is the worst case for a blocking clear.
- DDR2 is the one memory path with **no simulation model at all**
  (`Ddr2BlackBox`, Altera ALTMEMPHY vendor IP), so hardware is the only place it
  can be exercised.

The build is done and clean: `ae115fbDdr2`, Quartus, timing MET at the binding
Slow 1200mV 100C corner — **setup +0.779 ns, hold +0.336 ns** (the −40 °C corner
reports +1.304; take the 100 °C one). `DoAll.jop` and `GcStressTest.jop` are
built for the preset.

**It could not be programmed.** `quartus_pgm` read the correct IDCODE
`0x020F70DD` for the EP4CE115, then failed mid-configure with
`Expected JTAG ID code 0x020F70DD ... but found 0xFFFFFFFF` /
`Can't access JTAG chain`; `jtag_probe_map --assert-device ae115fb` now reports
*"found no device in 10 attempts — the cable enumerated but TDO came back
empty"*. The probe (`e6616408`, the level-shifted Pico) is still enumerated, and
so is the board's CH340, but the board emits nothing on the UART.

Reading the right IDCODE once and then losing it is a physical-layer signature,
not a configuration one. On a level-shifted cable VTREF comes from the target,
so a board that has lost power produces exactly this while the probe stays
enumerated — [item 100](../current-status.md#item-100) and the 2026-08-31 cable notes cover the
other candidate, a marginally seated header. **Needs someone at the bench**:
check the board's power and re-seat the JTAG header, then re-run

```
make -C fpga/a-e115fb-ddr2 program
make -C fpga/a-e115fb-ddr2 download JOP_FILE=build/ae115fbDdr2/java/apps/JvmTests/DoAll.jop
make -C fpga/a-e115fb-ddr2 download JOP_FILE=build/ae115fbDdr2/java/apps/Small/GcStressTest.jop
```

Recorded rather than quietly skipped, because "validated on every board" and
"validated on every board that happened to answer" are different claims.

**It also settles [item 64](../current-status.md#item-64), in the negative.** `GcStressTest`'s free
memory still declines at the same rate with the clear made blocking:

| board | rounds | bytes lost | rate |
|---|---|---|---|
| Wukong | 439,449 | 176,412 | **0.4014 B/round** |
| EP4CGX150 | 359,752 | 151,828 | **0.4220 B/round** |
| Colorlight i5 | 206,450 | 87,316 | **0.4229 B/round** |

Item 64 records 0.42 B/round on two boards; this is the same rate on three,
after the fix. So the dropped marks were NOT the cause of that leak, and the
resemblance noted above — a lost reference that "should" have been marked — was
exactly the false lead this item warned against treating as evidence. **One
hypothesis eliminated by measurement rather than argument**, which is what item
64 asked for.

**THE STALL ITSELF IS NOW PROVEN, 2026-09-02** — `JopCardClearStallSim`, and it
is the half no board could test. The three-board validation showed nothing broke
and `GcStressTest` soaked a million rounds, but that would read identically if
the stall were a cycle short or absent: a dropped mark costs a live object only
when a cross-generation store lands in the window AND that object has no other
root. It is rare, statistical and silent. A soak passing is not evidence the
stall happened.

The sim runs `CardMarkTest` on `JopCoreTestHarness` with a **16 KB** card budget
— the real EP4CGX150/XC7A100T figure, giving a 4096-cycle sweep, rather than the
GC sims' 512 B and 128 cycles, which is inside the range an ordinary cache miss
occupies and would prove nothing:

```
longest stall BEFORE the clear (ordinary memory):     51 cycles
longest stall overall:                              4099 cycles
the sweep should be:                                4096 cycles
```

Both halves are asserted: the stall must reach the sweep length, AND ordinary
memory must not — otherwise a slow backend could satisfy it. Removing only
`|| cardBusy` from `JopCore.scala:337` takes the maximum straight back to 51 and
fails the test, so it is falsifiable.

**The first version of this test measured the wrong signal and said the fix did
not work.** It gated on `io.memBusy`, which `JopCore.scala:471` exports as
`memCtrl.io.memOut.busy` alone — deliberately excluding the other stall terms
that reach `pipeline.io.memBusy` at `:337`, `cardBusy` among them. A frozen PC
is the observable that means "not retiring". Recorded because the failure mode
was a confident, specific, wrong accusation against working RTL.

**REPRODUCED 2026-09-01**, so this was never a source-reading argument. The
first version of the test marked card 7 eight cycles into the sweep and read
back `word0=0x0` where `0x80` was expected.

**That test then had to be rewritten, because it asserted something the fix
deliberately does not provide.** The component cannot tolerate an overlapping
mark at all: priority for the mark still loses any mark landing on a word the
sweep has not yet reached, and buffering for replay is unbounded. The overlap
has to be made impossible instead, which moves the guarantee to the interface —
so the test now asserts the property the stall actually rests on: **`clrBusy` is
high from the cycle the request is seen, with no gap, until the table is
clear.** That fails against the old `clrBusy = clrAllActive` (low on the request
cycle) and passes after. Case 6b is the control — a consumer that honours
`clrBusy` loses nothing — and passes both before and after.

Writing the red test first is what exposed this: the fix and the first test
disagreed about what the contract was, and the test was wrong.

**The test ran nowhere WHEN THIS WAS WRITTEN** — both are in CI now (`ci.yml`, `CardTableTest` and `JopCardClearStallSim`). `CardTableTest` is in neither
`.github/workflows/` nor the `Makefile`, which is both why case 6 was never
there to be caught and why it can sit red without breaking CI. Adding it to CI
has to follow the fix, not precede it.

**Fix shape — and the obvious fix is WRONG.** Giving the mark priority over the
sweep does not work: a mark that lands on a word the sweep has not yet reached
is erased when it gets there. Priority only helps for the half of the window
that is already safe. The race is not between two writers, it is between a mark
and a sweep that has not finished, so the two must not overlap at all.

Two that do work:

1. **Make the clear BLOCKING**, the way the zero-fill DMA already is —
   `notBusy` excludes `ZERO_RUN`/`ZERO_WAIT` (`BmbMemoryController.scala:312-317`),
   so `Native.wr(end, IO_ZERO_END)` returns only when the fill is done. The same
   treatment for `IO_CARD_CLEAR` costs the collecting core 4096 cycles (~41 µs at
   100 MHz) against a 12-20 ms minor pause, and needs no software change. This
   matches an existing pattern in the same file and is the recommended one.
2. **Expose `clrBusy` and poll it** before `Native.wr(0, IO_GC_HALT)`. No RTL
   behaviour change, but it needs a new I/O register and it leaves the hazard
   live for anyone who forgets the poll.

Either way the test above is the acceptance criterion, and it asserts the BIT
rather than a cycle count so it stays valid under both.
