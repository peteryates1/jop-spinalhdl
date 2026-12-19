# Item 149 — ~~Nine Vivado targets read tracked constraints~~ — CLOSED 2026-12-09: every JOP Vivado flow reads its generated XDC; the rest are declared per target

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 149](../current-status.md#item-149).


[Item 57](../current-status.md#item-57) closed 2026-08-31 claiming *"every board build now reads
generated constraints"* and that the tracked files *"are no longer INPUTS"*.
Both are false, and were false when written — `git log -L` dates two of the
offending lines to 2026-08-26.

Still passing tracked `.xdc` on the command line:

| flow | file |
|---|---|
| DB V5 `ddr3-build` (the +0.117 ns flagship) | `xc7a100t_dbv5_base.xdc` |
| Wukong `create-project` / `ddr3-smp-bitstream` / dual / sdram | 4 tracked `.xdc` |
| Alchitry Au (both flows) | `alchitry_au_v2.xdc`, `flash.xdc` |

Note the split *inside* the Wukong: the non-SMP DDR3 path uses the **generated**
`wukong_ddr3_base.xdc`, the SMP path the **tracked** one. Two layouts for one
board is what makes a regression silent — [item 60](../current-status.md#item-60)'s lesson.

**Why nothing caught it.** `check-generated-deps.sh` enumerates boards by
`include ../quartus.mk`, reaching **7 of 12**. Every flow that would have
contradicted item 57 sat outside the guard's own board list. *A guard that
enumerates its own subjects decides what it is allowed to find.*

**Declared 2026-10-10: `colorlight-db-i9plus`** (Vivado, not `quartus.mk`).
It caught that board on its first push: the guard did its job. Its PIN
constraints are GENERATED (`XdcGeneratorMain`, written to an absolute path in
the build tree). The one tracked file is `constraints/sdr_cdc.xdc`, the
`set_clock_groups` exclusion naming the clk_wiz's clocks -- the "clock-group
exclusions referencing IP clocks" kind in the table below, which is **hand**
by design, the same file the Wukong SDR flows read.

**Declared 2026-10-27: `colorlight-db-i5`** (nextpnr, not `quartus.mk`). The
guard caught it before its first push. Like `colorlight-i5` it reads no tracked
constraint file at all: its LPF is GENERATED (`LpfGeneratorMain`, written into
the build tree), and since the same day the generator places its Ethernet pins
and applies `Board.portPulls`, which it did not before.

**Done so far:** the guard now prints the gap and **fails if an undeclared board
appears**, so it cannot grow silently — `constraint check reaches 7 of 12
boards; 5 declared outside it, 15 tracked-constraint reference(s)`.

**Progress 2026-09-10.** The conversion is **not** uniformly possible, and
attempting it found a defect.

**Not everything should be generated.** Classifying all 15 tracked files by what
they constrain:

| kind | files | verdict |
|---|---|---|
| config-derived base (16 lines: clock, reset, UART, LEDs) | `wukong_ddr3_base`, `xc7a100t_dbv5_base`, `wukong_jop_bram` | generatable |
| PHY timing | `rtl8211eg_gmii` (`create_clock e_rxc`, false paths) | ~~**hand** — not derivable from a `JopConfig`~~ **generated since 2026-10-12** (`f7e435f`, from the Ethernet device's parameters); the files are deleted |
| clock-group exclusions referencing IP clocks | `wukong_ddr3` (74 lines, `set_clock_groups` on `e_rxc`) | **hand** — depends on a clock the GMII file creates |
| SPI flash configuration | `flash`, `flash_minimal` | **hand** |
| stand-alone bring-up exercisers | `uart_echo`, `uart_loopback`, `uart_txgen` | **hand** — not JOP builds at all |

**Done:** `ddr3-smp-bitstream` now reads the **generated** base file. It had been
reading the tracked one while `ddr3-build`, two targets above it, read the
generated file *of the same name* — one board, one filename, two sources.
Generated and tracked are identical for `wukongSmp 4` (16 constraint lines
each), so this is a change of source, not of content, and
`ConstraintDriftTest` now asserts it stays that way.

**Done, and HARDWARE-PROVEN 2026-09-10:** the DB V5 `ddr3-build` reads the
generated file. Converting it first required fixing [item 151](../current-status.md#item-151) — the
generator crossed the console TX/RX and omitted the reset pin — which the
conversion is what exposed. `DoAll` **3/3 at 2 Mbaud**, timing MET, WNS
+0.417 ns.

**EP4CGX150 regression: `DoAll` 68/68, timing MET.** Its constraints changed by
**zero lines** — the renumber is output-neutral — so this checks that shifting
216 connector keys and 155 device references did not disturb the Quartus/QSF
path. Both boards the change can reach are now green; the Wukong is standalone
and shares none of it.

> **Gotcha — the first hardware run FAILED, and it was a flake.** Run 1 gave
> `ok=0 crash=71` with `GC: generational, -word cards`; a control build from the
> previous commit then passed, which reads exactly like "the change broke it".
> It had not: the generated and tracked XDC are byte-identical in **content and
> order**, and the RTL is byte-identical between the two commits — same ports,
> zero diff lines. No design difference can produce opposite results, so the
> variable was elsewhere. Re-running the same bitstream gave 3/3.
>
> Two lessons. **One hardware run on this board is not evidence** — it failed
> once in four with provably identical inputs. And the equivalence check that
> mattered had been run through `sort`, which would have hidden an ordering
> difference; XDC order is load-bearing here (the Makefile's own GMII note says
> so). The unsorted diff is the one that holds.

**Open — six, each with a named blocker** (declared in
`check-generated-deps.sh`, so the list cannot rot):

| file | blocker |
|---|---|
| `wukong_dual.xdc` | `XdcGeneratorMain` calls `JopConfig.system`, which *requires* a single-system config (`JopConfig.scala:352`). A dual-cluster preset needs the generator to iterate `.systems` and merge. Generator feature; no hardware risk to develop |
| `alchitry_au_v2.xdc` ×2 | the tracked file has **no `create_clock` at all**, while the generated one adds one on the top-level `clk`. Converting may expose a pre-existing timing hole — [item 153](../current-status.md#item-153) |

**Three closed 2026-09-10, and two of them were not conversions at all:**

- `wukong_peripherals.xdc` ×2 — **deleted, not converted.** It constrains `e_*`
  and `sd_*`, and neither `wukongSdram` nor `wukongSdrSmp` declares an eth or
  sdNative device: the generated RTL has **zero** of those 18 ports, so Vivado
  matched none of them and warned for each. Every port those designs do carry is
  generated already.
- `wukong_sdram.xdc` — **reclassified as by-design.** It belongs to
  `SdramExerciserWukongTop`, a stand-alone bring-up exerciser, not a JOP build.
  It was called a gap because it had been diffed against the `wukongSdram` JOP
  preset — a different design entirely, which is why 9 pins looked "missing"
  (a `j10_led` debug bank and a `clk_in` port no `JopTop` has).
- `wukong_jop_bram.xdc` — converted cleanly, generated == tracked, diff=0.

The count went **6 → 3** and only one of those three was a conversion. Two were
a misclassification and a dead reference, which is what happens when a gap list
is assembled by pattern rather than by reading each case.

**Not open, and never will be:** the nine by-design files. PHY timing,
clock-group exclusions on IP-created clocks, SPI flash configuration and the
stand-alone bring-up exercisers are hand-written because no `JopConfig` knows
those facts. Counting them as debt is what made the gap look unbounded.

**2026-11-06: one more, on purpose.** `fpga/cluster-carrier-mesh` reads the
JOP cluster carrier's pin plan exactly as its designer delivered it,
`carrier_U1`-`U4.xdc`, because before the carrier is made that plan is what
is under test ([item 178](../current-status.md#item-178)). They are declared as gap until the
carrier is a `hw.Board` that can generate them. Its own `mesh_prbs.xdc` is
declared by design.

**2026-11-08: converted, both.** The carrier flow now builds one bitstream for
all four sockets and generates its XDC with the RTL from `mesh_pads.csv`. No
build reads `carrier_U1`-`U4.xdc` (kept in the plan, as delivered) or
`mesh_prbs.xdc` (deleted), and their five declarations are gone.

**Closed 2026-12-09.**

- **Converted:**
  - the Wukong's `ddr3-build` and `ddr3-smp-bitstream` dropped
    `wukong_ddr3.xdc`. Its clock groups are now generated (item 159 adds
    `sys_clk`'s), and its pins already were;
  - `jop-sdram-build` and `jop-sdram-smp-bitstream` dropped
    `wukong_sdr_cdc.xdc`, and the i9+ dropped `sdr_cdc.xdc`. Both files are
    deleted;
  - the Alchitry Au takes `XdcGenerator`'s file (item 153).
- **Vivado before and after (HEAD 86463914):**
  - wukongDdr3, wukongFull, wukongSmp 4, wukongSdram, wukongSdrSmp 2 75 and
    the i9+ give identical WNS/WHS and utilisation;
  - the Wukong DDR3 builds' critical warnings drop from 58 to 2;
  - DB V5: +0.147 to +0.146 ns;
  - Au: see item 153.
- **The remaining tracked reads are declared per `board:target`:**
  - the exercisers and the flash programmer, by design;
  - `wukong_dual.xdc`, a gap: the generator renders one system;
  - `project-flash`, a gap: blocked by item 82.
- **`wukong_ddr3.xdc` and `alchitry_au_v2.xdc` stay** as
  `ConstraintDriftTest` oracles. Their headers now say no JOP build reads
  them.
- **Why the old guard missed these.** It matched `$(XDC)/`-style text by file
  name, so it missed the `$(CURDIR)/` reads. The new one expands every recipe
  token through `make -p`.

Guard: `.github/scripts/check-generated-deps.sh` (constraint section).

- Red on 86463914 with six undeclared reads: Au `project`, i9+ `build`, and
  the Wukong's `ddr3-build`, `ddr3-smp-bitstream`, `jop-sdram-build` and
  `jop-sdram-smp-bitstream`.
- Also red on a stale declaration, an unexpandable token and a cross-board
  read.
