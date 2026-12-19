# Item 190 — ~~The hardware float/double units flush subnormals to zero; Java requires gradual underflow~~ — CLOSED 2026-12-06: fixed, red then green in unit tests and simulation, and DoAll 3/3 on the Wukong

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 190](../current-status.md#item-190).


**Found 2026-12-03** by boundary review B14 ([item 110](../current-status.md#item-110)).
**Verified in Verilator.** **Decided 2026-12-03 by the user: the hardware
must compute what Java requires**, not document flush-to-zero as a difference
between presets.

The flush is intended in the source (`FloatComputeUnit.scala:18,112,692`,
`DoubleComputeUnit.scala:715,753,896`), but it changes what a program
computes, and the software path is exact, so the answer depends on the preset:

- `fcmpl(Float.MIN_VALUE, 0f)` gives 0 in hardware, 1 in Java, `fcmp_sw` and
  `SoftFloat32.cmp` — so `fcmpl -> hw` and `fcmpl -> mc` branch differently.
- `Float.MIN_NORMAL * 0.5f` gives 0 (Java `0x00400000`); subnormal ÷
  subnormal gives NaN (treated as 0/0); `(double)Float.MIN_VALUE` and `d2f`
  into the subnormal range give 0.
- About 60 % of fdiv/fmul/ddiv/dmul cases with a subnormal disagree; dcmp is
  wrong on 309 of 2,637.

A second, software-only finding: **software `fcmpl`/`fcmpg`/`dcmp*` push the
raw difference, not −1/0/1** (`SoftFloat32.java:240,247`; `fcmpl(0, 1.0f)`
pushes `0xC0800000`). javac's code only tests the sign, so nothing breaks
today, but it violates the JVM specification and is the default `fcmpl`.

**Failing tests first:** unit-test cases for each line above, and the random
differential of [item 184](../current-status.md#item-184) extended to subnormal operands; a JvmTests
case for `fcmpl` returning exactly −1/0/1. The cost in LUTs and Fmax of
denormal handling must be measured per preset before and after.

**FIXED 2026-12-06** (`d1eaf126`) — red then green in the unit tests and in
simulation, and on the Wukong.

**The fix.**
- **Subnormal operands** are normalised on unpack (`unpackFloat`,
  `unpackDouble`): leading-zero count, shift, exponent `-126 - lz` (down to
  -149) or `-1022 - lz` (down to -1074). Every operation then sees a hidden
  bit; fcmp/dcmp compare them correctly with no change.
- **Results below the normal range**: ROUND first shifts the significand right
  into the subnormal range (exponent -126 / -1022; -126 for `d2f`), the bits
  shifted out joining sticky, and rounds on the next cycle; a result with that
  exponent and no hidden bit packs with exponent field 0, and one that rounds
  up into the hidden bit is the smallest normal. Only an underflowing result
  pays the cycle.
- `f2d` normalises a subnormal float into a normal double; `d2f` no longer
  flushes below the float range, and the bits the shift moves below its round
  bit count as sticky (a near-tie case caught that hole in my own first
  version: 2.5 ulp + e rounded to 2, not 3).
- `x + 0` returns x's own bits instead of re-packing the unpacked value.
- `SoftFloat32.cmp` returns -1/0/1 (`float_cmpl(1.0f, 2.0f)` was
  `-8388608`). `SoftFloat64.cmp` already did.

**A worse bug, found on the way.** A one-off 120,000-pair run of the new
differential failed on `0x0057C000 - 0x0057C062`: ADD_NORM normalised a
cancellation with `resExp - shAmt.asSInt.resize(n)`, reading the 5-bit (6-bit
for double) left-shift count as SIGNED, so a shift of 16 (32) or more moved
the exponent UP. **On every hardware-float preset, `(1 + 2^-23) - 1` gave
512.0 and the double `(1 + 2^-32) - 1` gave 4294967296.0.** Item 184's
differential and DoAll missed it: random pairs almost never agree in their top
16 bits. Fixed by widening first; the 184 differentials now draw nearly equal
pairs a third of the time (red with the old count: fsub 652 of 6,000, dsub 412
of 3,000), and `sub_massive_cancellation` pins it.

**The tests.** Each unit test gains "subnormal_cases" (the record's lines
above), "subnormal_differential_against_jvm" (operands subnormal, small, near 1
and large, every op including the compares; for double also `d2f` into the
float subnormal range and `f2d` of subnormal floats) and
"sub_massive_cancellation". `mul_underflow_to_zero` asserted flush-to-zero
(`1e-20f * 1e-20f == 0`) and now asserts Java's subnormal; the double
`1e-200 * 1e-200` really is 0 and stays. DoAll's FloatTest and DoubleArith
gain subnormal, cancellation and software-`fcmp` cases.

| | before | after |
|---|---|---|
| float subnormal differential, 6,000 pairs | fadd 1,787, fsub 1,787, fmul 1,482, fdiv 2,763, fcmpl/fcmpg 957 wrong | none wrong |
| double subnormal differential, 3,000 pairs | dadd/dsub 746, dmul 497, ddiv 1,298, dcmpl/dcmpg 321, d2f 408, f2d 1,486 wrong | none wrong |
| one-off run, other seeds: all four differentials, 120,000 float / 60,000 double pairs each | | none wrong |
| DoAll, `JopDcuCacheSim` (all compute units) | 66/68: FloatTest, DoubleArith | 68/68 |
| DoAll, `JopJvmTestsBramSim` (software float) | 67/68: FloatTest (the fcmp value) | 68/68 |
| DoAll, `JopJvmTestsMcFallbackSim` | | 68/68 |

**Cost, measured** (`wukongSdrAllCu`, post-route, same flow; item 184's build
as the before):

| | before | after |
|---|---|---|
| `FloatComputeUnit` LUTs / registers | 1,488 / 441 | 1,767 / 441 (+279 LUTs, +19 %) |
| `DoubleComputeUnit` LUTs / registers | 4,213 / 1,076 | 5,071 / 1,406 (+858 LUTs, +20 %) |
| design LUTs / registers | 13,387 / 7,505 | 14,546 / 7,832 (+8.7 % LUTs) |
| WNS / WHS | +0.012 / +0.066 ns | +0.004 / +0.054 ns |

The worst path is the microcode fetch both times (`fetch/ir_reg` -> the ROM
address), not a compute unit; the 8 ps is placement noise on that path.
Reports: `build/item190-hw/{before,after}/` (gitignored).

**Hardware, 2026-12-06.** `hw_verify wukongSdrAllCu JvmTests/DoAll`: 3/3,
68/68 each, timing MET (`build/item190-hw/doall-fix.txt`).

**Not covered:** the other hardware-float presets (`ep4cgx150HwFloat`, whose
probe is in use elsewhere; `wukongDual`, `wukongDdr3Fcu`, `wukongFull`), which
share these units and should now be rebuilt; none was timed here.

**Guard:** the unit tests above in CI's `jop.core.*` suite, and DoAll's
FloatTest and DoubleArith on every DoAll sim.
