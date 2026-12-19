# Item 180 — ~~fifteen formal properties check nothing: below BMC depth 4 an assertion under `pastValidAfterReset()` is never reached~~ — CLOSED 2026-12-03: all run at depth 4, each proved red, one was wrong, and a guard holds the class

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 180](../current-status.md#item-180).


**Found 2026-11-12** while proving a new jump-table property could fail ([item
165](../current-status.md#item-165)): with the jump table's GC-stop branch disabled, it still passed.

**Calibrated in this flow** (SpinalHDL 1.12.2, SymbiYosys, Z3), against the
jump table:

| assertion | depth 2 | depth 3 | depth 4 |
|---|---|---|---|
| `assert(False)` under `pastValidAfterReset()` | passes | passes | **fails** |
| the GC-stop property, branch disabled | -- | passes | **fails** |

An unguarded `assert(False)` passes at depth 2 as well.

**Fifteen tests assert only under that guard, at depth 3 or less,** so they have
never checked anything -- found by scanning each `test(` block for `withBMC(d)`,
d <= 3, together with the guard:

- **`JumpTableFormal`, all four.** FIXED with item 165: at depth 4 all four hold
  on the RTL, and the GC-stop one fails with its branch disabled.
- **`ShiftFormal`, all four** (USHR, SHL, SHR, full shift by 31), at depth 2.
- **`StackStageFormal`, six:** the zero, negative and equal flags, and SP
  decrement, increment and hold, at depth 3.
- **`Crc8MaximFormal`, "clear resets CRC to zero",** at depth 3.

The formal job's pass count (147 on 2026-11-12) has included them all along.

**Next:** raise each to depth 4 or more, prove each red with its feature broken,
and guard the class -- no formal test may assert under `pastValidAfterReset()`
below depth 4. A property that has never been checked may be false the first
time it is, so expect to debug some of them, not only change a number.

**Closed 2026-12-03.**

- **Re-calibrated against `Crc8Maxim`,** a real DUT through `FormalDut`. A
  guarded `assert(False)` holds at depths 2 and 3 and fails at 4, and so do
  `when(past(x))` and `when(past(x, 2))` under the guard: `past` needs no
  extra step. (A first scratch harness, a bare component with its own
  register, failed in Yosys prep -- "$check cell ... TRG_WIDTH > 1 is not
  support by async2sync" -- for every case in milliseconds, which a
  `shouldFail` wrapper would have read as calibration.)
- **The remaining eleven run at depth 4** (`ShiftFormal` from 2,
  `StackStageFormal` and `Crc8MaximFormal` from 3).
- **One was wrong.** Checked for the first time, `ShiftFormal` "full shift by
  31" failed: for SHR of `0x80000000` the RTL gives `0xFFFFFFFF`, which is
  right, and the property expected `0x1`. It computed
  `(din.asSInt >> 31).asUInt`, and in SpinalHDL an `SInt` shifted by a constant
  `Int` NARROWS to one bit, which `asUInt` then zero-extends. The expectation
  is now spelled out (all ones when bit 31 is set, else zero). The shifter
  itself was never wrong: the general SHR property, which shifts by a `UInt`
  and keeps the width, held.
- **Each proved red, in a scratch copy, one break at a time.** Every break
  turned exactly the property it guards red:

  | break | red |
  |---|---|
  | Shift: SHR fills zeros, not the sign | SHR, full shift by 31 |
  | Shift: SHL counts `off`, not `~off` | SHL, full shift by 31 |
  | Shift: USHR fills ones | USHR, full shift by 31 |
  | StackStage: `zf` compares with 1 | zero flag |
  | StackStage: `nf` reads bit 30 | negative flag |
  | StackStage: `eq` inverted | equal flag |
  | StackStage: `selSmux` 01 selects `sp` | SP decrement |
  | StackStage: `selSmux` 10 selects `sp` | SP increment |
  | StackStage: `selSmux` 00 selects `spp` | SP hold |
  | Crc8: clear loads 1 | clear |
  | Crc8: always enabled | stable when not enabled |
  | Crc8: the update keeps the old CRC | non-zero byte gives non-zero CRC |

  The jump table's four were proved with item 165.
- **Guard: `FormalDepthGuardTest`** (in `jop.formal`, so the formal job runs
  it; it reads the sources and needs no solver). It fails on any `withBMC`
  below 4 or not a literal. Red on the tree before the change, listing exactly
  the eleven; green after.
- **The formal suite:** 149 of 149, 25 suites (147 before, plus the guard's
  two).
