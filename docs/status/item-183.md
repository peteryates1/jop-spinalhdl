# Item 183 — ~~Software `idiv`/`irem` and `lrem` give wrong answers at `MIN_VALUE` with a large divisor~~ — CLOSED 2026-12-06: fixed, red then green in simulation

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 183](../current-status.md#item-183).


**Found 2026-12-03** by boundary review B14 ([item 110](../current-status.md#item-110)).
**Verified by running `JVM.java`'s code on a desktop JVM against Java's own
operators.**

- **`f_idiv`/`f_irem`** (`JVM.java:278`, `:366`) test `r >= b` signed, which
  overflows once `r` reaches 2^31. With dividend `Integer.MIN_VALUE` and
  |divisor| > 2^30: `MIN_VALUE / 0x7F7FFFFF` gives 0 (Java: −1), `irem` gives
  `0x80000000` (Java: `0xFF7FFFFF`); `MIN_VALUE / 0x80000001` gives 0 (Java: 1).
  The Java path is the DEFAULT for idiv and irem (`JopCoreConfig.scala:227-228`).
  The hardware integer unit is right on all of them (0 mismatches in 19,678
  cases, MIN/−1 included), so `idiv->hw` presets and the rest compute different
  answers.
- **`f_lrem`** (`JVM.java:399`) has the same overflow: `Long.MIN_VALUE %
  Long.MAX_VALUE` gives `MIN_VALUE` (Java: −1). `f_ldiv` avoids it with a
  `(r-1) >= (b-1)` comparison at `:315` and is correct. ldiv and lrem have no
  `BytecodeEntry` and no microcode, so EVERY preset takes this path; the long
  unit's correct divider is unreachable.

**Failing test first:** JvmTests cases `Integer.MIN_VALUE / Integer.MAX_VALUE
== -1`, the matching `irem`, and `Long.MIN_VALUE % Long.MAX_VALUE == -1`, run
in a software-divide simulation — plus the desktop differential the review
used, kept as a unit test of `JVM.java`'s arithmetic. None of the existing
arithmetic tests has a `MIN_VALUE`-with-a-large-divisor case, which is how this
passed DoAll everywhere.

**FIXED 2026-12-06** — red then green in simulation.

**The tests** (`java/apps/JvmTests/src/jvm/math/`): `IntArithmetic.divTest`
and `LongArithmetic.divTest` gained `MIN_VALUE` cases with divisors above
2^30 / 2^62, and both classes gained a `remTest` (neither had any `%` case),
with the same edges plus `MIN_VALUE % -1` and `MAX_VALUE % MIN_VALUE`. Every
expected value checked on a desktop JVM first (both classes `true`).

| runtime | `JopJvmTestsBramSim` (DoAll) |
|---|---|
| HEAD | 66 of 68: `IntArithmetic failed!`, `LongArithmetic failed!` |
| fix | 68 of 68 |

**The fix** (`JVM.java`). In `f_idiv`, `f_irem` and `f_lrem` the
shift-subtract remainder is below 2b, so it can reach 2^31 (2^63), which is
negative as a signed number; `r >= b` then said no. It is now `r < 0 || r >= b`:
a negative `r` is at least 2^31 unsigned, so always at least `b`. `f_ldiv` was
already right (`(r-1) >= (b-1)`), and is unchanged.

The review's desktop differential, rerun on the functions as they stand
(200,000 cases, edges plus random): HEAD wrong idiv 1124, irem 1124, ldiv 0,
lrem 129; fixed 0 in each.

**Regressions:** DoAll 68/68 on all three of CI's DoAll sims:
`JopJvmTestsBramSim` (Java handlers), `JopJvmTestsMcFallbackSim` (microcode
fallbacks) and `JopDcuCacheSim` (all compute units, so the hardware divider
answers the new cases too: the presets now agree).

**Guard:** the new cases are in DoAll, which CI runs on all three. The
differential was not made a unit test: `JVM.java` does not compile on a host
JVM (it needs `Native` and the JOP runtime), so it was run from an extracted
copy of the four functions.
