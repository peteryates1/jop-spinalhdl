# Item 184 — ~~Hardware float/double: `f2i` is wrong from 2^24 to 2^31, and add/subtract with mixed signs rounds 1 ulp high~~ — CLOSED 2026-12-06: fixed, red then green in unit tests and simulation, and DoAll 3/3 on the Wukong

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 184](../current-status.md#item-184).


**Found 2026-12-03** by boundary review B14 ([item 110](../current-status.md#item-110)).
**Verified in Verilator** against Java arithmetic (scratch differential test;
`sim.log` in the session scratchpad).

1. **`f2i`.** `FloatComputeUnit.scala:589` computes
   `shR = (S(23, 10 bits) - aExp).asUInt.resize(5 bits)`. The comment there
   says the branch covers `0 <= exp <= 30`, but for exponents 24-30 the
   subtraction is negative, wraps, and shifts right where it should shift left.
   `(int)16777216f` gives 0 (Java 0x01000000); `(int)1.07374182e9f` gives 0
   (Java 0x40000000). 252 of 13,458 random normal inputs are wrong.
2. **`fadd`/`fsub` and `dadd`/`dsub` with differing signs.** The sticky bit is
   ORed in after the truncated smaller operand is subtracted, and normalisation
   then shifts left, so the result rounds 1 ulp high. `1.0f - 0x1.8p-25f` gives
   `0x3F800000` (Java `0x3F7FFFFF`); `1.0 - 0x1.8p-54` likewise for double.
   Wrong on fsub 1,164 / 16,458, fadd 231, dsub 715 / 7,363, dadd 41.
   `FloatComputeUnit.scala:330-395`, `DoubleComputeUnit.scala` ~373-412.

The software path (`SoftFloat32`/`SoftFloat64`) is exact on both.

**Who is hit:** every preset that puts float or double in hardware —
`ep4cgx150HwFloat`, `wukongDual`, `wukongDdr3Fcu`, `wukongSdrAllCu`,
`wukongFull`. `wukongFull`'s DoAll 66/66 is real; DoAll just has no such case.

**Failing test first:** `FloatComputeUnitTest`/`DoubleComputeUnitTest` cases
for `f2i` at 2^24..2^31 and for mixed-sign add rounding, and a random
differential against the JVM in the unit tests (the review's harness, kept).
Fix together with [item 190](../current-status.md#item-190): both are in the same datapaths.

**FIXED 2026-12-06** (`19b76418`) — red then green in the unit tests and in
simulation, and on the Wukong.

**The tests.** `FloatComputeUnitTest` gains "f2i_exponents_24_to_30" and
"add_mixed_sign_rounding"; `DoubleComputeUnitTest` the rounding case. Each gains
"random_differential_against_jvm": every arithmetic and conversion op,
bit-exact against the JVM, on normal operands with normal results (subnormals
are [item 190](../current-status.md#item-190)), half the pairs drawn within a few binades of each
other so add/sub cancel and round. DoAll's `FloatTest` and `DoubleArith` gain
the same cases, so every preset is held to them (the count stays 68).

| | before | after |
|---|---|---|
| float differential, 6,000 pairs | fadd 380, fsub 362, f2i 174 wrong; fmul, fdiv, i2f exact | none wrong |
| double differential, 3,000 pairs | dadd 167, dsub 166 wrong (every one 1 ulp high); dmul, ddiv, d2i, d2l, d2f, i2d, l2d, f2d exact | none wrong |
| one-off run, another seed: 150,000 float / 80,000 double pairs | | none wrong |
| DoAll, `JopDcuCacheSim` (all compute units) | 66/68: FloatTest, DoubleArith | 68/68 |
| DoAll, `JopJvmTestsBramSim`, `JopJvmTestsMcFallbackSim` | | 68/68 |

**The fix.**
- `f2i` (`FloatComputeUnit`): exponents 24-30 now shift the significand LEFT
  by `exp - 23`; 0-23 still shift right. 31 and above still saturate.
- Mixed-sign add/sub (`FloatComputeUnit` ADD_EXEC, `DoubleComputeUnit`'s
  speculative `addDiffAB`): when the alignment shift lost nonzero bits
  (sticky), the true difference is A - B - e with 0 < e < 1 LSB. The unit
  took A - B and rounded it as "A - B and a bit more". It now takes A - B - 1
  and keeps sticky set: the exact floor plus "something below", which is all
  guard/round/sticky rounding needs, also after the at most 1-bit left
  normalisation that can follow (an exponent difference of 3 or more, the only
  case that sets sticky, leaves the leading bit at most one place down).
  Sticky is set only when B was shifted, so A > B there and the subtraction
  cannot underflow. A carry-in on the existing subtractor; no new adder.

**Hardware, 2026-12-06.** `wukongSdrAllCu` (every bytecode in hardware, SDR,
100 MHz), built in 7 minutes: timing MET, WNS +0.012 ns, WHS +0.066 ns. The
worst path is the microcode fetch (`fetch/ir_reg` -> the ROM address, 13
levels), not a compute unit. `hw_verify` DoAll: 3/3, 68/68 each, so the new
FloatTest and DoubleArith cases pass on the board. Log:
`build/item184-hw/doall-fix.txt` (gitignored). No board control was built:
the red is the same RTL in `JopDcuCacheSim`.

**Not covered:** subnormals ([item 190](../current-status.md#item-190), the same datapaths);
fcmp, not in the differential (its existing tests stand); the EP4CGX150's
`ep4cgx150HwFloat` (its probe is in use elsewhere) and the other Wukong
hardware-float presets, which share these two units.

**Guard:** the differentials and cases in `FloatComputeUnitTest` and
`DoubleComputeUnitTest` (CI's unit-test job), and DoAll's FloatTest and
DoubleArith on every DoAll sim.

**Missed, 2026-12-06** ([item 190](../current-status.md#item-190)): this differential never drew a
pair that cancels by 16 bits or more, and the hardware got every such
subtraction wrong (`(1 + 2^-23) - 1` was 512.0). It now draws nearly equal
pairs a third of the time.
