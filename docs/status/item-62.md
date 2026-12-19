# Item 62 — ~~`JopFloatCuBramSim` reads a microcode variant that has never existed~~ — CLOSED 2026-11-05: the sim is retired; the float CU runs on the standard microcode

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 62](../current-status.md#item-62).


**Raised 2026-08-24** while moving the microcode tree. The simulation loads:

```scala
val romFilePath = s"${MicrocodePaths.root}/floatcu/mem_rom.dat"
```

`asm/Makefile` builds `simulation`, `serial` and `flash`. There is no `floatcu`
target and there is no evidence there ever was, so this simulation has never
run.

It was left pointing at the variant it asks for rather than quietly repointed at
the simulation ROM, which would make it run against microcode nobody has checked
it against — a passing test proving nothing. Same family as the `lmul_sw`
fallback that went years unexecuted: an implementation no preset selects gets no
coverage, and a simulation no variant supplies gets none either.

Decide whether the float CU wants its own microcode variant or whether the
simulation should use the standard one, then either add the target or repoint
it.

**Closed 2026-11-05 by retirement** ([item 176](../current-status.md#item-176)). The float CU
wants no microcode variant of its own: CI's `JopDcuCacheSim` has always run
every compute unit on the standard simulation microcode, and
`JopConfigJvmTestsSim ep4cgx150HwFloat` -- the float CU's own preset -- passes
DoAll on it, 68 of 68. So `JopFloatCuBramSim` went (`240a950`), with the two
other sims that loaded DoAll into 256 KB.
