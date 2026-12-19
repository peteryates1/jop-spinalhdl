# Item 17 — ~~`needs*Compute` predicates understate compute-unit reachability~~ — CLOSED 2026-12-10: `lneg_sw` reaches the software adder, and microcode-long presets drop the long unit's adder

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 17](../current-status.md#item-17).


**`needs*Compute` predicates understate compute-unit reachability.**
`621aac7` used them to skip instantiating unused CUs and regressed the JVM
suite 66/66 -> 56/66; reverted in `eda6de7`. The area win is real (~474 LE
per core, ~5,700 across 12 cores) and worth recovering, but needs a
predicate that asks *"can any dispatch path reach this unit"* rather than
*"is any bytecode set to Hardware"*. Two known ways the current ones
understate it:
- `needs*Compute` is `isHw(...)`, i.e. `impl == Hardware` only. A bytecode
  set to `Microcode` that reaches a CU is invisible. The `lmul` require at
  `JopCoreConfig.scala:353` documents exactly that (`lmul_sw` drives the ICU
  via `sthw`), so the predicates were known incomplete *before* `621aac7`
  relied on them.
- ~~`JumpTable.useAlt` fails open~~ — **fixed** (`useAlt` now throws). It had
  kept the `_hw` (CU) handler when a bytecode was set to `Microcode` with no
  `_sw` alternate. `BytecodeConfig.validate` was supposed to catch that via
  the `NoMicrocode` constraint, but only 12 of the 19 bytecodes lacking a
  `_sw` were marked — `idiv`, `irem`, `fneg`, `i2f`, `f2i`, `fcmpl` and
  `fcmpg` were `JavaOk`, so `mc` passed validation and then silently
  dispatched to a compute unit. (`fneg` turned out to be the opposite case:
  pure microcode already, with no `_hw` variant at all. It needed the
  missing `fneg_sw` label, not a restriction — now fixed, so 18 remain.) Both layers are now correct and
  `JumpTableResolutionTest` pins them against each other.

**The exact dispatch path is still unexplained** — on paper the default
config reaches no CU at all, so removing them should be free. Reproduce with
`JopJvmTestsBramSim` (default config, no board involved); it fails in ~15 min.
Do not re-land the optimisation without that sim passing 66/66.

**2026-12-09, from [item 12](../current-status.md#item-12): the dispatch path is found.** `lneg_sw`
(`asm/src/jvm_long.inc`) ends "fall through to ladd_sw", but what follows is
`ladd:`/`ladd_hw:`, which issues `sthw CU_LADD` -- so a microcode `lneg`, the
default everywhere, runs on the long unit's adder. Gating the adder on "ladd/
lsub/lneg in hardware" failed exactly this item's ten JVM tests (58/68).
`needsLongAdd` now counts `lneg = mc`, and `MicrocodeCuReachabilityTest` walks
every `_sw` handler and fails on any compute-unit operation the build lacks.
Left here: make `lneg_sw` reach `ladd_sw`, then return `needsLongAdd` to
hardware-only (~400 LE per core on microcode-long presets; changes every ROM).

**Closed 2026-12-10** (agent, then merged; cee0c611, 3eae8946).

- **The fix.** `asm/src/jvm_long.inc`: the `lneg` block now sits between the
  end of `ladd_hw` and `ladd_sw`, so `lneg_sw`'s fall-through really reaches
  `ladd_sw` -- no instruction, jump or delay slot added; the ROM length is
  unchanged. `needsLongAdd` is `isHw("ladd", "lsub", "lneg")` again.
- **RED on the old microcode with the hardware-only predicate:**
  `MicrocodeCuReachabilityTest` 3 of 3 failed ("lneg_sw reaches
  Set(CU_LADD)", 43 preset cores named), and `JopJvmTestsBramSim` 58/68 --
  this item's ten tests (FloatTest, LongTest, LongArithmetic, TypeConversion,
  DoubleField, DoubleArith, WrapperTest, MathTest, BigMathTest,
  TextFormatTest). GREEN after the move: 10/10 and 68/68; LongTest's seven
  `lneg` edge cases now run on a core with no long adder.
- **Follow-up the full suite caught** (3eae8946): with every LCU flag false
  on the default core nothing writes its `resultReg`, and SpinalHDL's first
  elaboration pass rejects that ([item 115](../current-status.md#item-115)'s shape;
  `FirstPassElaborationTest` 13/13 red). The register carries
  `allowUnsetRegToAvoidLatch()`, as the ICU's does.
- **Area.** 34 of 44 preset systems no longer build the adder (every
  ep4cgx150 preset, the CYC5000s, the A-E115FB, both Colorlights, the
  Wukong's DDR3/SDR/BRAM defaults, `xc7a100tDbSerial`/`Smp`); the ten that keep
  it set long to hardware. The unit alone, yosys: 375 LUT4 + 198 FF -> 2 + 4
  (ECP5: 64 CCU2C + 76 LUT4 -> 2 LUT4). Cost: a microcode `lneg` is 34 cycles
  (8 + `ladd_sw`'s 26), the figure `compute-unit-design.md` already gave.
- **The rest of this item** -- recovering the other CUs' area with a
  reachability predicate -- is what `MicrocodeCuReachabilityTest` now makes
  safe: it walks every `_sw` handler and fails on any CU operation a build
  lacks, so `needs*Compute` can no longer understate silently.

- **Batch regression at 3eae8946** (with items 204/207): unit 1,218 + 12
  (formal included); DoAll-family sims 68/68 x3 and DeepAll 4/4; all six
  JopSim/RTL differentials; CI's card, SMP, lock, interrupt, ThreadAll and
  stack-overflow sims; README steps 1-8. **On the CYC5000** (Quartus,
  timing MET): `cyc5000Serial` 3,749 ALMs (was 3,952 with the adder), DoAll
  68/68; `cyc5000Smp 2` 7,538 ALMs, DoAll 68/68 and SmpGcTest `SMPGC OK`.

Guard: `MicrocodeCuReachabilityTest`; `JopJvmTestsBramSim` (CI matrix) runs
DoAll 68/68 on a core with no long adder.
