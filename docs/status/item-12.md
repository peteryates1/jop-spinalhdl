# Item 12 — ~~`LongComputeUnitConfig` has no enable flag for its base 64-bit ALU~~ — CLOSED 2026-12-09: flags for the adder and the compare; the microcode's reach is now tested

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 12](../current-status.md#item-12).


**`LongComputeUnitConfig` has no enable flag** for its base 64-bit ALU
(`ladd/lsub/lneg/lcmp`), unlike `FloatComputeUnitConfig.withAdd`. Worked
around at the `ComputeUnitTop` level (conditional instantiation), but the
config asymmetry remains and would bite anyone relying on the `with*` flags
alone.

**Closed 2026-12-09** (agent, then merged).

- `LongComputeUnitConfig` gains `withAdd` (ladd/lsub/lneg) and `withLcmp`
  (lcmp), both default true. `JopPipeline` sets them from the new
  `JopCoreConfig.needsLongAdd` / `needsLongCmp`, as it sets the FCU's
  `withAdd`.
- **Gating the adder on "ladd/lsub/lneg in hardware" broke the JVM suite**:
  JopJvmTestsBramSim and JopJvmTestsMcFallbackSim fell to 58/68, failing
  exactly [item 17](../current-status.md#item-17)'s ten tests. The cause: `lneg_sw` in
  `asm/src/jvm_long.inc` ends "fall through to ladd_sw", but what follows is
  `ladd:`/`ladd_hw:`, which issues `sthw CU_LADD`. So a microcode `lneg` -- the
  default everywhere -- runs on the long unit's adder. `needsLongAdd` therefore
  also counts `lneg = mc`, which keeps the adder on every preset as before;
  only the compare follows its bytecode. Both sims 68/68 after.
- **Not byte-identical defaults, deliberately.** All 74 core configs have
  identical jump tables and untouched microcode. The 11 with lcmp in hardware
  generate identical Verilog (normalised); the other 63 differ only in
  LongComputeUnit, where the LCMP state and its 64-bit signed compare -- which
  no microcode reaches -- are gone.
- **Left for item 17:** make `lneg_sw` reach `ladd_sw` (or sit next to it), then
  let `needsLongAdd` go back to hardware-only, recovering the ~400 LE adder per
  core on microcode-long presets. It changes every ROM.
- **Proved red** on ce37f84b (the default pipeline built LCMP for a microcode
  lcmp; an lneg-only pipeline built the compare) and on the intermediate
  1d7187b5 (`lneg` → CU_LADD named on every microcode-lneg preset).

- **On the board:** CYC5000 (`cyc5000Serial`, lcmp in microcode, so the LCMP
  state is gone) DoAll 68/68, timing MET, at fde3424c.

Guard: `spinalhdl/src/test/scala/jop/core/LongAluFlagTest.scala` and
`spinalhdl/src/test/scala/jop/config/MicrocodeCuReachabilityTest.scala` -- the
latter walks the microcode from every `_sw` handler (fall-through, branches and
their delay slots, up to `nxt`) and fails on any compute-unit operation the
configuration does not build.
