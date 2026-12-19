# Item 124 — ~~on Altera the microcode comes from the `.mif`, and one call site decides which variant~~ — CLOSED 2026-12-08: the path is the boot mode's for every caller, and no search path can substitute another checkout's

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 124](../current-status.md#item-124).


**Boundary review B3 (item 110), 2026-08-31.**

**The `.dat` files are not in the bitstream on any Altera board.**
`Parts.scala:45,51-53` give every Altera family `memoryStyle = AlteraLpm`, and
`JopCoreConfig.scala:126,143` build `AlteraLpmRom/Ram` from `"$mifBasePath/rom.mif"`
while **discarding** `initBigInt`/`initData`. Evidence:
`build/ae115fbDdr2/rtl/JopDdr2Ae115fbTop.v:16929` reads
`.LPM_FILE ("../../../build/microcode/serial/rom.mif")`.

**Exactly one call site sets the variant** — `JopTopVerilog.scala:374-375`,
`MifPathOverride(config, … MicrocodePaths.dir(bootMode))`. That is the fix for
the `ep4cgx150BramGc` failure. `JopTopVerilog.generate` has three callers;
the other two (`AlteraUtilSweep.scala:125`, `UtilSweep.scala:100`) do not apply
it and survive on their bases' boot modes.

**The class default is wrong in two ways.**
`JopCoreConfig.scala:121` defaults `mifBasePath = "../../build/microcode/serial"`
— the wrong VARIANT for a Simulation-mode design, and the wrong DEPTH (two
levels, where a generated project sits at `build/<cfg>/quartus`, three).

**Two comments in the tree contradict each other about whether that matters.**
`QuartusProject.scala:158-160` says SEARCH_PATH lets Quartus find the mif by
name from wherever the project is; `JopConfig.scala:277-278` says SEARCH_PATH
does not rescue it because Quartus resolves the literal. If the first is right,
a wrong path resolves silently to the **serial** mif — the known failure, with
no `Error (127001)` to notice. **This is settled by one Quartus run, not by
reading**, and it is the highest-value thing in this item.

**The record omits the deciding fact.** `summary.txt` prints `ROM:`/`RAM:` as
the `.dat` paths, which on Altera nothing reads, and never prints
`mifBasePath`, which decides the outcome. A mif/dat divergence would be
invisible in the file that exists to catch this class.

**Coverage: none.** No `require`, no assertion, no test relates boot mode to
the artefacts it selects. The cheapest fix closing all of it: print
`mifBasePath` into the summary and `require` that the resolved mif directory
ends in `bootMode.dirName`.

**Closed 2026-12-08 — settled by one Quartus run, then made impossible to get
wrong.**

- **What Quartus does.** Measured with quartus_map 25.1 on a minimal
  `lpm_rom` project using the repo's `arom.vhd`. The projects sit three levels
  down, and the serial and simulation `.mif` files differ. Quartus resolves
  the `LPM_FILE` literal against the project directory, then against EACH
  SEARCH_PATH directory, as a relative path and never by basename.
  - A literal that resolves from nowhere is `Error (127001)`, even with
    `rom.mif` in a SEARCH_PATH directory.
  - The old class default, `../../build/microcode/serial`, is
    `Error (127001)` in the repo's layout. **It never silently became the
    serial `.mif`.**
  - **But from a checkout nested three levels inside another**
    (`.claude/worktrees/<name>`), the repo-root SEARCH_PATH turned a correct
    `../../../build/microcode/simulation/rom.mif` into the OUTER checkout's
    file when this one had none: exit 0, no warning. Without the SEARCH_PATH
    it is `Error (127001)`.
  - Both comments were wrong: QuartusProject's "find them by name" and
    `MifPathOverride`'s "Quartus resolves the literal".
- **The path is the boot mode's, made in one place.**
  - `AlteraLpm(mifBasePath)` has no default.
  - `MemoryStyle.of(family, bootMode)` makes the path
    (`MicrocodePaths.mifDirFromQuartus`).
  - `JopConfig.resolvedSystems` re-derives it for every LPM core, including
    one copied from a resolved system with a new boot mode (the idiom
    `JopConfigJvmTestsSim` uses).
  - `MifPathOverride` is gone. `generate` checks each path against the real
    `quartusDir` and calls `bootModeOf` for every caller.
- **The summary records it:** `Microcode:   <variant>
  (build/microcode/<variant>)` for every system, and on LPM the `MIF:` line,
  both from `configSummary`.
- **No SEARCH_PATH in generated projects.** It existed only for the `.mif`
  (e5c434d8). The real ep4cgx150BramGc project maps without it and loads this
  checkout's `build/microcode/simulation/{rom,ram}.mif`.
- **`ep4cgx150Bram`** declared `memoryStyle = Generic` but has been built LPM
  since 2026-08-24, because the override replaced the style. That line is
  removed, so the preset says what is built.
- **Verilog is byte-identical** for ep4cgx150Serial, ep4cgx150Bram,
  ep4cgx150BramGc, ae115fbDdr2, max1000Sdram, `ep4cgx150Smp 2`, wukongSdram
  and colorlightI5Sdram.
- **Not done:**
  - `AlteraUtilSweep` cannot run on HEAD: its `no_icu` entry asks for
    `idiv: mc`, which validation refuses.
  - The unused `arom_sim.vhd`/`aram_sim.vhd` still name a two-level path.

Guard: `MicrocodeVariantTest` (`jop.config`, in CI's unit job), 7 tests:

- every LPM preset's path resolves from its project to its boot mode's
  variant;
- a re-moded resolved system and a hand-set path both build the boot mode's
  microcode;
- the summary lines are present;
- no generated project has a SEARCH_PATH;
- `generate`, called as the sweeps call it, writes the flash `LPM_FILE`.

Six were red on c921ed68. The seventh checks that the presets are not
vacuous.
