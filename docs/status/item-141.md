# ~~Item 141~~ — the GC write barrier pushed references BELOW `mem_start` onto the grey list — **FIXED 2026-09-03**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 141](../current-status.md#item-141).


**Found 2026-09-03** while root-causing [item 136](../current-status.md#item-136). Live on every
board; invisible only by accident.

A `putfield` of a reference fires the write barrier, which pushes the stored
value onto the grey list. The push is guarded:

```java
if (ref < memStart || ref >= hEnd) return;
```

Measured on a running system: `mem_start = 35144`, `handleEnd = 83104`, and a
String literal at **25090** — comfortably below `mem_start`. The guard should
have returned. Instead the barrier reached its final gate and wrote
`GC.GREY_END` (-1) into `literal + OFF_GREY`, i.e. `literal + 5`.

**Reproduced** at the time by `StrLitRepro.java` (since removed) with item 136's
layout applied: the word at `literal+5` is 0 before `positivePrefix = ""` and
-1 after, and nothing else in the literal changes.

**Why it has never been noticed.** The final gate is
`if (rdMem(ref+OFF_GREY) == 0)`. With today's literal layout, offset +5 holds a
character or the next literal's first word — non-zero — so the gate stays shut
and the barrier is a silent no-op on literals. Confirmed by the control: same
probe, old layout, `+5` never changes.

**Why it matters even so.** The barrier is writing into the read-only string
table whenever that gate happens to open. Any change to the literal layout, any
literal whose +5 word is legitimately zero, or any other below-heap reference
with a zero at +5, turns a no-op into memory corruption of the program image.
It also means the collector's own invariant — that it only ever touches
addresses in `[mem_start, handleEnd)` — is not actually holding.

**FOUND AND FIXED 2026-09-03 — but the enumeration below was WRONG, and that
is the lesson.** It was called "a fourth path", which implied the set was now
closed. There are FIVE: `pushFast`, `push`, `pushYoung`, and THREE open-coded
pushes in `JVM.java` — `f_putstatic_ref`, `f_putfield_ref` and `f_aastore`.
Only the first two were screened here; `f_aastore` kept the unscreened test
until 2026-09-05, and a review found it precisely because this sentence had
declared the search over. Counting the paths you fixed is not counting the
paths that exist. Original text follows: Not `pushFast`, `push` or
`pushYoung` — all three screen correctly. `JVM.f_putfield_ref` (`JVM.java:1004`)
and `f_putstatic_ref` (`:988`) **open-code the grey-list push** and skip the
screen entirely:

```java
int oldVal = Native.getField(ref, index);
if (oldVal != 0
    && Native.rdMem(oldVal+GC.OFF_SPACE) != GC.toSpace
    && Native.rdMem(oldVal+GC.OFF_GREY)==0) {
    Native.wrMem(GC.grayList, oldVal+GC.OFF_GREY);   // no bounds, no alignment
    GC.grayList = oldVal;
}
```

`GC.java:146` states the discipline — *"push() and pushYoung() screen every
candidate root against the handle area"* — and these two sites predate or
sidestep it. Every reference store whose OLD value is a String literal reaches
that write.

**Fix:** the range and alignment checks inline, at both sites. It deliberately
does NOT delegate to `GC.push()`: that takes `GC.mutex`, which is already held
here, and the global lock is **not reentrant** — the trap that broke the SMP GC
for days.

**Verified.** Reproducer: the literal's words are now byte-identical before and
after the barrier fires (`W1` == `W2`), `"".length()` stays 0, `Z DONE`. Four
simulations green with `StringLiteral` in **strict** mode — `JopJvmTestsBramSim`
and `JopJvmTestsMcFallbackSim` at 68/68, `JopDcuCacheSim` 59/59 through the
cache path, `JopSmallGcBramSim` PASS.

**HARDWARE-VALIDATED ON ALL THREE TOOLCHAINS, 2026-09-03.** A write barrier
changes when the collector marks, so `GcStressTest` is the exercise that counts;
`DoAll` barely touches it.

| board | toolchain | DoAll | GcStressTest | drift |
|---|---|---|---|---|
| Wukong XC7A100T | Vivado / DDR3 | **68/68** | **434,817 rounds** | 0.4016 B/round |
| QMTECH EP4CGX150 | Quartus / SDR | **68/68** | **356,911 rounds** | 0.4218 B/round |
| Colorlight i5 | nextpnr / SDRAM | **68/68** | **204,355 rounds** | 0.4235 B/round |

No bitstream rebuild was needed and none was done — both fixes are Java and
linker only, and `git diff 9546916..HEAD -- spinalhdl/src/main/scala` is empty,
so the boards' RTL still matches HEAD. Checked rather than assumed.

**And it eliminates a second candidate for [item 64](../current-status.md#item-64).** The drift is
unchanged from the pre-fix measurements taken the same day (0.4014 / 0.4220 /
0.4229), so the barrier writing into the image was not that leak either — as
[item 131](../current-status.md#item-131)'s dropped card marks were not. Two down, by measurement
rather than argument.
