# Item 57 — ~~The XDC/QSF generators exist and NOTHING USES THEM~~ — DONE

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 57](../current-status.md#item-57).


> **CORRECTED 2026-09-10 (audit of closed items). The headline claim was false
> when it was written.** This item said *"every board build now reads generated
> constraints"* and *"the tracked `.xdc`/`.qsf` files that remain are no longer
> INPUTS"*.
>
> **As of 2026-08-31**, nine Vivado targets passed **tracked** `.xdc` on the
> command line, including the flagship DB V5 DDR3 build — and `git log -L` dates
> two of those lines to 2026-08-26, five days *before* this item closed.
>
> **As of 2026-09-10** the DB V5 flagship, the Wukong SMP DDR3 path and
> `wukong_jop_bram` are converted and the rest are declared: **9 by design,
> 6 gap**. The live number is whatever `make check-build` prints — this
> paragraph is dated because the previous version of it said "nine … including
> the flagship DB V5 build" in the present tense and was false within a day of
> being written. A count in prose is a snapshot; the guard is the fact.
>
> **Why nothing caught it:** `check-generated-deps.sh` enumerates boards by
> `include ../quartus.mk`, reaching **7 of 12**. Every flow that would have
> contradicted the claim sat outside the guard's own board list. *A guard that
> enumerates its own subjects decides what it is allowed to find.*
>
> **The claim is now CHECKABLE, which is the actual fix.** Every tracked
> constraint a build reads must be declared in `check-generated-deps.sh`, in one
> of two categories, and an undeclared one fails the build:
>
> | | count | meaning |
> |---|---|---|
> | **by design** | 9 | nothing in a `JopConfig` knows these facts — PHY clock and false paths, `set_clock_groups` on an IP-created clock, SPI flash properties, stand-alone bring-up exercisers |
> | **gap** | 6 | should be generated; each names what blocks it |
>
> Separating those two is the point. Item 57 could claim "every board build"
> only because hand-written-on-purpose and not-yet-generated were never
> distinguished — and **this guard repeated the mistake one level down**: it
> matched `$(CONSTRAINTS)/` and `$(XDC)/` but not `$(SHARED_XDC)/`, so the three
> references to the deliberately hand-written set in `fpga/constraints/` were
> excluded *by a regex rather than by a decision*. They are declared now, which
> is why the total went 13 → 15 while the work shrank.
>
> Converted and hardware-proven 2026-09-10: the DB V5 flagship (`DoAll` 3/3),
> the Wukong SMP DDR3 path, and `wukong_jop_bram` (generated == tracked,
> diff=0). The six remaining gaps are [item 149](../current-status.md#item-149).
>
> Guard: `.github/scripts/check-generated-deps.sh` — an undeclared tracked
> constraint fails, and so does a declaration nothing reads any more. Both
> proved red 2026-09-10.
>
> **This item stays DONE, and the DONE is honest for its TITLE:** the generators
> existed and nothing used them; things use them now. What was false is the
> closing summary below, which generalised from "the flows I converted" to
> "every board build". Corrected in place rather than left for the next reader
> to trip over.

> **Closed 2026-08-31.** ~~Every board build now reads generated constraints.~~
> **FALSE — see the correction above.** What was true on that date: the Wukong
> and i5 Makefiles invoke `XdcGeneratorMain` / `LpfGeneratorMain`, the EP4CGX150
> takes a generated `pins.tcl`, and `quartus.mk` generates the `.sdc` and the
> project Tcl. ~~the Wukong's SMP SDR flow — the last one reading a tracked
> file~~ — it was not the last: nine Vivado targets still read tracked `.xdc`,
> two of them since 2026-08-26.
>
> ~~The tracked `.xdc`/`.qsf` files that remain are no longer INPUTS.~~ **Also
> false.** Some are oracles — `ConstraintDriftTest` checks the generators
> against them, and deleting those as "unused" would remove the only thing that
> would notice the generator drifting. Others are still INPUTS, named on
> `JOP_XDC=` command lines. Both kinds live in the same directory, which is
> exactly why the distinction was easy to lose.
>
> And some are correctly hand-maintained and always will be: PHY timing
> (`create_clock e_rxc`), clock-group exclusions on IP-created clocks, SPI flash
> configuration, and the stand-alone bring-up exercisers. Nothing in a
> `JopConfig` knows those exist.

**[Full journal →](item-57.md)** — 124 lines of investigation detail.

---

## Journal (split out on 2026-08-31, item 116)

Journal split out of `docs/current-status.md` on 2026-08-31 (item 116).
Summary and current state: [item 57](../current-status.md#item-57).

---

> **CORRECTED 2026-09-10 — the two claims below were FALSE when written.** See
> [item 57](../current-status.md#item-57) for the full correction and
> [item 149](../current-status.md#item-149) for the remaining work. Kept here in
> struck form because this journal is the record of what was believed, and the
> belief is the instructive part.
>
> **Closed 2026-08-31.** ~~Every board build now reads generated constraints.~~
> Nine Vivado targets still passed tracked `.xdc` on the command line, two of
> them since 2026-08-26 — five days before this was written. What was true:
> the Wukong and i5 Makefiles invoke `XdcGeneratorMain` / `LpfGeneratorMain`,
> the EP4CGX150 takes a generated `pins.tcl`, and `quartus.mk` generates the
> `.sdc` and the project Tcl. ~~the Wukong's SMP SDR flow — the last one
> reading a tracked file~~ — it was not the last; it was converted 2026-09-10.
>
> ~~The tracked `.xdc`/`.qsf` files that remain are no longer INPUTS.~~ Some are
> oracles, as described — `ConstraintDriftTest` checks the generators against
> them, and deleting those as "unused" would remove the only thing that would
> notice the generator drifting. Others were, and some still are, INPUTS named
> on `JOP_XDC=` command lines. Both kinds share a directory, which is how the
> distinction was lost.

**Raised 2026-08-23**, after a summary sent the wrong console port and cost an
hour. `jop.generate.XdcGenerator` and `jop.generate.QsfGenerator` both exist,
both take a `JopConfig`, and both resolve pins through `PinResolver`. Neither
is invoked by any Makefile or TCL under `fpga/` — `XdcGeneratorMain` prints to
stdout and stops there. **Every board build reads hand-maintained
constraints.**

So the config is not the source of truth for pins, and the two drift:

| | says |
|---|---|
| `wukongFull` preset | `devicePart = Some("CH340N")`, assembly `SystemAssembly.wukong` |
| `wukong_ddr3_base.xdc` (what the build reads) | UART on **J11 -> Pico uart0** (A4/A5); the CH340N at E3/F3 is hardwired and "cannot be tapped" |

The XDC is right and the config is wrong, and the generated summary faithfully
reported the wrong one. [Item 52](../current-status.md#item-52) is the same disease pointing at the
Java tools; this is the constraints half.

**Adopting the generator today would emit the wrong pins**, so this is not
"wire it up". `SystemAssembly.wukong` has no J11 device at all — only
`wukongWithJ11Uart` carries `Board.J11UartAdapter`, and it is described as the
DUAL-subsystem assembly, though single-system DDR3 builds use J11 too. The
assembly data has to be corrected before generation can be trusted.

Note the J11 choice is a HOST-side decision, not electrical: the XDC explains
that a second `1a86:7523` bridge is indistinguishable from the A-E115FB's, so
J11 gives a Pico CDC with a real serial number. That reasoning lives only in an
XDC comment and is invisible to the config.

**Scope, honestly.** Pin constraints are generable. Some of what is in these
files is not: `wukong_ddr3.xdc` carries hand-tuned timing exceptions (a
`ui_clk` -> `sys_clk` UART crossing, with a comment explaining it stayed
invisible while the clocks were exactly equal). The realistic split is
**generate the pins, keep hand-written timing exceptions in a separate
file** — which also makes it obvious which constraints are derived and which
are judgement.

**On templating (jmustache or similar): not recommended.** The existing
generators build strings in plain Scala from typed `PinResolver` output, and
that is the right shape — the output is structured data (pin -> property), not
prose with holes, so a template would stringify early and lose the typing that
catches a bad pin at elaboration. It would also add a dependency and a second
artefact to keep in sync. The problem here is adoption and wrong assembly data,
not the rendering mechanism.

**Order:** (1) fix the assembly so `wukongFull`'s UART resolves to J11,
(2) diff generated XDC against the hand-written one per board until they agree,
(3) switch one board's build to the generated file, (4) roll out. Step 2 is the
real work and is a pure comparison — no build risk until step 3.

#### Step 2 done for the Wukong, 2026-08-23 — the gap is TWO PINS

Ran `XdcGeneratorMain` per preset and compared pin-by-pin against the files the
builds actually read. This is far better than the item assumed.

**`wukongSdram` vs `wukong_jop_sdram.xdc`: PIN-IDENTICAL.** 45 pins each, no
mismatched assignment, nothing missing on either side — all 16 SDRAM data pins,
address, control, clock, reset, UART and LEDs. **That board is adoptable
today.**

**`wukongDdr3` vs `wukong_ddr3_base.xdc`: identical except the UART.**

| port | generated | hand-written |
|---|---|---|
| `clk` + `create_clock` | M21, 20.000 ns | same |
| `resetn` | H7 | same |
| **`ser_txd`** | **E3** | **A5** |
| **`ser_rxd`** | **F3** | **A4** |
| `led[0]`, `led[1]` | G21, G20 | same |
| CFGBVS / CONFIG_VOLTAGE / COMPRESS | same |

The whole DDR3 gap is the two UART pins — E3/F3 is the CH340N, A5/A4 is J11 ->
Pico uart0. So step 1 is not merely a prerequisite, it is *the entire remaining
difference* for this board.

**The non-pin content splits exactly as predicted.** Generated already:
`create_clock`, `CFGBVS`, `CONFIG_VOLTAGE`, `BITSTREAM.GENERAL.COMPRESS`. Not
generable and must stay hand-written: the `set_clock_groups -asynchronous`
timing exceptions in `wukong_ddr3.xdc`. One real gap: the generator emits
`# source <path-to>/fpga/constraints/sdram_sdr.xdc` as a COMMENT, so a generated
file used as-is would lose the SDR IOB packing — it needs to emit a real
`source` line, and the relative path differs per board directory.

#### Step 2 for Quartus, same day — one MISSING pin, and it is the reset button

`QsfGeneratorMain` against `fpga/qmtech-ep4cgx150-sdram/jop_sdram.qsf`:

- **44 shared ports, ZERO assignment conflicts** — including `clk_in` on
  PIN_B14 and the whole SDRAM bus. The generator gets the Altera port names
  right, which is not obvious: the RTL port is `clk_in`, not `clk`.
- **`reset_n` (PIN_AD24, the SW1 reset button) is not emitted at all.**
  `QsfGenerator` has **no reset handling whatsoever** — its only "reset" match
  is a comment — while `XdcGenerator` has a section calling
  `PinResolver.resetFpgaPin`. This is an omission, not a decision. Adopting the
  generated file as-is would leave the reset button unassigned for Quartus to
  place wherever it likes.
- **37 generated-only pins**: the Ethernet and SD daughter-board pins that
  `QsfGeneratorMain` adds unconditionally "for pin reservation". Reasonable for
  the DB build, but it means the output is not a drop-in for a preset without
  those ports.

**The reset fix is not a copy-paste from the Xilinx side.** `XdcGenerator` emits
the port as `resetn`; the Altera top level calls it `reset_n`. The name is
family-specific, which is exactly the sort of detail that makes "just wire the
generators up" the wrong instinct.

**Overall after step 2:** two boards compared, and between them the generated
constraints are wrong in **three pins total** — two UART on the Wukong DDR3 and
one reset on the EP4CGX150 — with everything else, including every memory-bus
pin on both, already identical. The generators are much closer to usable than
this item assumed when it was filed.

**Not yet checked:** the A-E115FB `.qsf`, and the non-Wukong Vivado boards.
