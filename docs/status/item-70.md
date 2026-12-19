# Item 70 — ~~the UART baud is stated three times and the three disagree~~ — CLOSED 2026-12-08: every flow reads the rate from its own build's summary

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 70](../current-status.md#item-70).


**Raised 2026-08-25**, after two boards in one session refused to download until
their build's own summary was read.

The rate a bitstream actually uses comes from the CONFIG. It is stated in three
places:

1. **A preset override** — `params = Map("baudRate" -> n)`. Only four presets set
   one: `wukongFull` 1 M, `ae115fbDdr2` 2 M, `colorlightI5Bram/Sdram` 1 M.
2. **A default** — `JopCoreConfig.uartBaudRate` falls back to **2 000 000** for
   every preset that does not override, which is most of them.
3. **Twelve Makefile constants** — `BAUD_RATE`, `UART_BAUD`, `DDR3_UART_BAUD`,
   `BAUD`: seven say 2 M, four say 1 M, and they are what `make download` and
   `make monitor` pass.

Nothing checks that (3) matches (1)/(2), and the bitstream only listens to
(1)/(2).

**Two failures from this in one session.** The Wukong DDR3 flow: the Makefile
says `DDR3_UART_BAUD := 2000000`, `wukongFull` says **1 M**, and downloading at
2 M produced "FPGA not responding" on BOTH the CH340N and the Pico — which reads
exactly like a dead board. Then `wukongDdr3` on the same board, same flow, says
**2 M**, so the correct rate flipped between two presets of the same memory type.

Earlier, the i5's `UartBaudTick` work was prompted by the same class of problem
from the other end: an integer divider that only produced the requested rate on
lucky clocks.

**What to do.** One rate everywhere unless a board cannot reach it — the CH340
boards are the known constraint, and 1 Mbaud is the rate every attached board has
demonstrated. Then:

- the Makefile constants should be DERIVED, not restated. Each build already
  emits its baud in `<Top>.summary.txt`, so `make download` can read it rather
  than carry a constant that is right by coincidence.
- a preset that overrides the rate should say why, at the override.

**Cheap partial fix available now**: `download.py` and `monitor.py` could take
the config directory instead of a baud and read the summary. That removes the
guess at the point where it actually bites, without touching any preset.

**2026-11-03: one board's own console fewer.** `alchitry-au-ddr3-test` kept a
console of its own -- a `BAUD_RATE = 1000000` constant and a `make monitor`
calling `../alchitry-au/monitor.py`, which does not exist -- and
`check-console-baud.sh` only printed it as a note, on every green run. The
exerciser now has a design object (`Ddr3ExerciserDesign`, stating its rate
once) and a `Ddr3ExerciserBuild` main, like the other exercisers, so its
Makefile takes `monitor` from console.mk: the unit's console, at the rate its
build summary records; `make monitor` on `jop-au-1` showed the exerciser's
PASS lines. The guard now FAILS on a board with its own console target; the
i5 (`colorlight-i5`, `BAUD := 1000000`) is the one named exception, and the
guard fails too if it stops being one. Red first: on the unfixed tree it named
`alchitry-au-ddr3-test`. Its `make program` pointed at a bitstream path under
the board directory that nothing writes since the build moved to
`build/ddr3Exerciser/`; fixed the same day, with five more like it (item 94).

**Closed 2026-12-08 — one statement of the rate, the config's, read by every
flow from the build it built.**

- **The Makefile constants are gone.** Items 125 and 126 replaced
  `console.mk`'s inline lookup and `run_bench`'s per-board rates with one
  reader, `fpga/scripts/summary_baud`, which takes the rate from the build's
  own summary.
- **`download.py` and `monitor.py` have no default rate.** They used to
  default to 2000000 and 1000000.
- **`colorlight-i5` was the last board with its own rate.** It kept
  `BAUD := 1000000` and a download target of its own. It now includes
  `console.mk`, as `colorlight-db-i5` does: the console by alias, the rate
  from the summary (1000000 for `colorlightI5Sdram`). Until a module is
  fitted on its ext board it still refuses to download, because no unit has
  a console for it.
- **The preset override and the default remain.** That is the config, the
  one place a rate is stated.

Guard: `.github/scripts/check-console-baud.sh` (in `make check-build`).

- It checks every board's flow against real summaries, now including
  `colorlight-i5`.
- It fails on any board with console targets of its own. Its exception list,
  which named `colorlight-i5`, is empty.
- Red with the old `colorlight-i5` Makefile restored: "own console targets,
  not console.mk's: colorlight-i5".
