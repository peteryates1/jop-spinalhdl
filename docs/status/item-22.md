# Item 22 — ~~Five `_sw` handlers exist but do not work — RESOLVED. It was two~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 22](../current-status.md#item-22).


~~**Five `_sw` handlers exist but do not work**~~ — **RESOLVED**. It was two
different faults, and only one was in microcode.

**`lmul_sw` was never broken.** It needs the ICU's *multiplier*, and
`IntegerComputeUnitConfig.withMul` is `needsIntMul`, i.e. `imul == Hardware`
specifically. The `require` guarding it checked `needsIntegerCompute`
(`isHw("imul","idiv","irem")`), which `idiv = hw` satisfies on its own — so
`idiv = hw, imul = mc, lmul = mc` passed validation and then built an ICU
with **no multiplier at all**. `sthw 3` had nothing to dispatch to and lmul
returned garbage: 6 DoAll failures, the float and double ones because
SoftFloat32/64 call lmul for mantissa multiplication.

With `imul = hw` the same handler passes DoAll 66/66. The `require` now
checks `needsIntMul` and says why `idiv/irem = hw` is not sufficient.

Worth recording how this looked from outside: a handler that had never been
executed, documented as broken, produced exactly the failure signature of a
broken handler — and was fine. The evidence that it was "broken" and the
evidence that it was "fixed" were both inference rather than measurement.

**`fadd_sw`/`fsub_sw`/`fmul_sw`/`fdiv_sw` were genuinely dead** — I/O
handlers for the BmbFpu peripheral, writing to 0xF0-0xF3 which stopped
decoding when that peripheral was removed. Deleted, along with their
`fpu_*` address constants. Those four bytecodes are now `NoMicrocode`, which
is true rather than merely enforced.

Net: `altEntries` goes 16 -> 12, and all 12 are real. "Has an alternate" and
"has a *working* alternate" mean the same thing again, so
`JumpTableResolutionTest`'s `noSw == noMc` invariant is now sufficient as
well as necessary.
