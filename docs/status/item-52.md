# Item 52 — ~~The Java tools duplicate the hardware config by hand, and the copies are silently stale~~ — CLOSED 2026-12-19: every copy is generated, deleted, or held by a check

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 52](../current-status.md#item-52).

> **CLOSED 2026-12-19.** Audited against the tree; each copy the Java tools
> kept of the hardware configuration is now one of three things:
>
> | copy | was | now |
> |---|---|---|
> | `JOPConfig.CACHE_BLOCKS`, `CACHE_SIZE_WORDS` | 64 / 2048, read by nothing, right only for the default cache | **deleted** -- `Const.METHOD_CACHE_BYTES`/`BLOCKS` are the preset's |
> | `JOPizer.METHOD_MAX_SIZE` | 2048, read by nothing since the linker took `LinkerConfig` | **deleted** |
> | `JOPModel.getMaxMethodSize()` | `return 512` (the old cache in WORDS) | the linker's generated limit, in BYTES like the other two models |
> | JopSim's method cache | `-Dmcache` defaulting to a literal `"8,64"` | **generated**: `Const.METHOD_CACHE_BYTES`/`BLOCKS`, after the board's SMP step-down (item 53); `-Dmcache` still overrides |
> | Jopa `ADDRBITS`, `Instruction.INSTLEN` | 12 / 10, equal to `pcWidth`/`instrWidth` by hand | **checked** against `JopCoreConfig` |
> | Jopa's scratch area | constants at 32.., refused only past 62; variables never counted | `SCRATCH_LEN` = `Const.STACK_OFF` (checked); a 33rd variable or constant is refused by name |
> | JopSim's memory and card budget | 1 MB and 16 KB, the differential harness's by hand | **checked** against `JopGenGcAppSim` |
>
> **JopSim's memory is deliberately the RTL harness's, not the preset's**
> (item 189): the differential compares like with like. Generating it from
> the preset would have broken that pairing; the defect was that nothing held
> the two literals together.
>
> **The scratch area, measured:** `jvm.asm` has 23 variables (0-22) and 28
> constants (32-59). A 33rd that is used was already refused as "operand
> wrong: 32" (`ldm`/`stm`/`ldi` take 5 bits); a 33rd variable declared and
> unused assembled silently, sharing a word with the first constant. Now each
> is refused where it is declared. Microcode byte-identical in all three
> variants. Jopa's `RAM_LEN` (256) only sizes the image; the hardware loads
> the 64 scratch words from it.
>
> Verified: the six CI JopSim/RTL differentials, GcTenureDrift and
> IntHandlerGcTest pass; `jop.config.*` and the layout suites 451/451;
> `make check-build`. For the default preset the generated geometry is the
> 8 KB / 64 blocks JopSim had, so its behaviour there is unchanged.
> `architecture/constant-dependencies.md`'s graph is updated; the drivers'
> register bits for Ethernet and VGA, which nothing ties to the RTL, are
> [item 211](../current-status.md#item-211).
>
> Guard: `jop.config.JavaToolConstantsTest` (Jopa and Instruction widths, the
> scratch area against STACK_OFF, no stale copy in JOPConfig/JOPizer/JOPModel,
> Const's geometry for `ep4cgx150Serial` and `wukongDdr3SmpMshr 8` and JopSim
> defaulting to it, JopSim's memory and card budget against the harness) --
> red on HEAD for the two it adds, and proved red for the two pairings by
> setting `ADDRBITS` 13 and JopSim's memory 2 MB; and
> `.github/scripts/check-microcode-toolchain.sh` (33 constants, 33 variables,
> and 32 of each assembling) -- red on HEAD f63b689d.


**How this surfaced.** Item 51 changed one number in one place —
`JopCoreConfig.jpcWidth` 11 -> 13, `blockBits` 4 -> 6. Documenting that change
turned up **three** hand-maintained copies of the same geometry in the Java
tree, none of which moved with it, and none of which anything checks:

| copy | file | held | should be |
|---|---|---|---|
| `CACHE_BLOCKS` | `JOPConfig.java` | 16 | 64 |
| `CACHE_SIZE_WORDS` | `JOPConfig.java` | 1024 | 2048 |
| `getMaxMethodSize()` | `JOPModel.java` | `return 512;` | unclear — see below |

The first two are corrected as of 2026-08-20. **That is a patch, not a fix**,
and the next configuration change will break them again.

**Why it is worth an item rather than a shrug.** `CACHE_SIZE_WORDS` was
*already* wrong before item 51 — it declared 1024 against a hardware 512. That
error had been in the tree for years and was harmless by luck: it overstated the
cache, but in the direction that made WCET analysis pessimistic. After item 51
the same stale 1024 understates a 2048-word cache, and a WCET bound computed
from it would be **unsound** rather than merely loose. The value did not change;
the direction of its wrongness did, because the hardware moved past it. A
duplicated constant is not a small problem in a WCET tool — being conservative
by accident is not the same as being conservative.

Nothing in the current build flow reads any of them, which is the only reason
this has been survivable: `CACHE_BLOCKS` and `CACHE_SIZE_WORDS` are registered
in `jopOptions[]` but the `JOPConfig` constructor never reads them into a field
and there is no getter, and `getMaxMethodSize()` has no caller anywhere in
`java/tools`. They are dead today and wrong today. The failure mode is someone
wiring up the WCET analyser later and inheriting the drift without ever seeing
it happen.

**`getMaxMethodSize()` is left alone deliberately.** It carries its own
`// TODO get this from cache config` and its unit is ambiguous: JOP returns
512, which matched the *old* cache capacity in WORDS, while `JVMModel` and
`JamuthModel` both return 65535, which is the classfile limit in BYTES. One of
those readings is wrong and the code does not say which. Guessing a new number
for a WCET input is worse than leaving a stale one next to a TODO, so it stays
until someone establishes the unit.

**Note the constraint inverted.** Method size used to be bound by the cache
(`min(1024, 512) = 512` words); it is now bound by `METHOD_SIZE_BITS`
(`min(1024, 2048) = 1024`). Any code or analysis carrying "the cache is the
limit" is now wrong — see
[architecture/constant-dependencies.md](../architecture/constant-dependencies.md)
section 3.

#### What to build instead

Two configs, not one hand-edited set:

1. **A generated config per preset.** `JopCoreConfig` is already the single
   source of truth in the SpinalHDL tree; emit the Java-side constants from it
   at generation time, the way `DramPllGen` now emits the PLL rather than
   having it hand-edited in `dram_pll.vhd` (see the EP4CGX150 PLL trap in
   section 8 — same species of bug, already solved once here).
2. **A checked-in default** for tools run without a preset, so `java/tools`
   still builds and runs standalone.

[architecture/configuration-driven-plan.md](../architecture/configuration-driven-plan.md)
section 3c already proposes exactly this (`JopSimConfig.java` generated from
`JopCoreConfig`, then `JopSim.java` and `JOPConfig.java` importing from it).
That plan predates item 51 and was never executed; item 51 is the evidence for
why it should be. The plan's own example values were themselves stale (`// 16`,
`// 512`) and were corrected on 2026-08-20 — a plan to stop hand-maintaining
constants, whose constants had to be hand-maintained.

**Minimum acceptable outcome** if the full generator is too much: a build-time
cross-check that fails loudly when the Java copies and `JopCoreConfig` disagree.
The drift is only dangerous because it is silent. `constant-dependencies.md`
lists several other pairs with "NO LINK" against them (`METHOD_SIZE_BITS` vs
`MAX_BC`, `pcWidth` vs `Jopa.ADDRBITS`, `ramWidth` vs `Jopa.RAM_LEN`), so a
general checker would pay for itself well beyond the method cache.
