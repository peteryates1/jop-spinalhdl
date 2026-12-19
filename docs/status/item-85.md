# Item 85 — Build port, phase 2: the exerciser folds in, and the baud it never reported

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 85](../current-status.md#item-85).


`fpga/qmtech-ep4cgx150-sdram-test` now includes `quartus.mk`. It was already
GENERATING everything (item 78: Verilog, PLL, SDC and the Quartus project all
come from `SdramExerciserDesign`), but it still carried its own copy of the four
`quartus_*` commands, its own `quartus_pgm` line with a hand-resolved blaster,
its own `BAUD_RATE = 1000000`, and a monitor pointing at another board's
`monitor.py`. What let it fold in was `GEN_MAIN` / `GEN_MAKES_PROJECT` from
phase 0 -- an exerciser is a standalone `BoardDesign`, not a preset, and those
two knobs are the whole difference. The emitted command sequence is identical.

**The conversion introduced a regression, and catching it produced the better
fix.** `console.mk` derives `BAUD` from the build's own `*.summary.txt` rather
than a Makefile constant (item 70). The exercisers **never emitted a summary**,
so `BAUD` came out EMPTY and `make monitor` would have run with no rate at all
-- strictly worse than the constant it replaced. The rate itself was a literal
`1000000 Hz` buried in the UART setup inside `SdramExerciserTop`.

Fixed at the source rather than by reinstating the constant. The baud is now
DECLARED on the device, where the JOP path already keeps it:

```scala
val uartBaud = 1000000
val devices  = Map("uart" -> DeviceInstance(DeviceType.Uart, ...,
                     params = Map("txOnly" -> true, "baudRate" -> uartBaud)))
```

The RTL divider reads it, `SdramExerciserBuild` writes it into a summary, and
`console.mk` finds it. Verified end to end: `BAUD` resolves to 1000000, and the
generated divider is unchanged at `20'h00013` -- 100 MHz / (1 Mbaud x 5) - 1.
**The summary and the divider can no longer disagree**, which is the property
that mattered; a constant that happens to be right is not the same as one that
cannot be wrong.

**`CONSOLE_TXONLY`.** This design's UART reports results and listens to nothing,
so `download`, `redownload` and `reset` -- which `console.mk` offers every board
-- are meaningless here. Overriding the three recipes in the board Makefile
works but draws `overriding recipe for target` warnings, and **warnings that are
normal are warnings nobody reads**; the flag is the third of the same shape as
`GEN_MAKES_PROJECT`. They now fail with the reason instead of a serial timeout.

**Still open in phase 2:** the MAX1000 stays in-tree -- its `jop_max1000.qsf`
reads `spinalhdl/generated/`, so folding it in needs a MAX1000 `BoardDesign`
first, not just an include.

All six `quartus.mk` boards dry-run clean; 63/63 config and generator tests pass,
`ConstraintDriftTest` included.
