# Item 71 — the EP4CGX150 BRAM presets do not close timing at 80 MHz

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 71](../current-status.md#item-71).


**Found 2026-08-26** while filling in the hardware record for that board.

| preset | setup (Slow 100C) | TNS | on hardware |
|---|---|---|---|
| `ep4cgx150BramSerial` | **−2.544 ns** | −170.3 | prints `Hello World!` |
| `ep4cgx150Bram` | **−3.745 ns** | −447.9 | nothing — no app is embedded |
| `ep4cgx150BramGc` | **−2.870 ns** | −238.9 | 180 bytes of garbage |

All three run at `clkFreq = 80 MHz`, the board's maximum. The SDRAM presets on
the same board close comfortably (`ep4cgx150Serial` +0.626 ns), so this is
specific to the BRAM configurations.

**`BramSerial` passing is the dangerous part.** It downloads and prints
`Hello World!` on a bitstream missing timing by 2.5 ns, and was recorded here as
a hardware pass on that basis before anyone looked at the slack. This document
already says why that is worthless -- *a passing DoAll on a violated bitstream
proves nothing; it can misbehave arbitrarily and the failure would be
intermittent* -- and the check was skipped anyway.

**FIXED three ways.**

*1. The cause.* The critical path is the BRAM READ-DATA path, identical in all
three builds: from an M9K address register inside `BmbOnChipRam`, through the
memory's clock-to-out, through the read mux across the block array, through the
BMB response fabric and into `BmbMemoryController.rdDataReg` -- and on to the
UART FIFO -- in ONE combinational cycle. 15.1 ns for a 32-block array, 16.3 ns
for the 126 blocks the 512KB preset needs, against a 12.5 ns period.
`ep4cgx150Serial` closes at +0.626 ns on the same device at the same 80 MHz
because `BmbSdramCtrl32` REGISTERS read data and breaks the path. Array size is
the SECONDARY term: 32 blocks is already 2.5 ns over.

*2. Why nobody noticed for five months.* `dram_pll.vhd` used to be hardwired to
60 MHz whatever the preset declared, so the silicon ran at 60 while the `.sdc`
claimed 80 -- violated on paper, fine in practice. The declared frequency was
understood to be decorative, and `ep4cgx150BramSmp`'s doc comment says so in as
many words. `DramPllGen` generates the PLL from the preset now
(`clk1 = 50 MHz x 8 / 5 = 80`), which made the declared frequency real and the
violation real with it. **A comment explaining why a value can be ignored
outlives the reason.**

*3. The fix.* Reclocked, all three now MET, all verified on hardware:

| preset | clock | slack | hardware |
|---|---|---|---|
| `ep4cgx150BramSerial` | 60 MHz | **+0.968** | `Hello World!` 3/3 |
| `ep4cgx150BramGc` | 60 MHz | **+0.745** | `Hello World!` (after item 72) |
| `ep4cgx150Bram` | 50 MHz | **+0.388** | fit only -- embeds no app |

`ep4cgx150Bram` needs the lower clock for its 126-block array; it still missed by
0.431 ns at 60 when the others had cleared. `ep4cgx150BramGc` sets 60
explicitly rather than inheriting, so shrinking the base's memory cannot
silently reclock it.

**`hw_verify.py` now REFUSES a violated bitstream** (`--allow-violated` to
override, and the log line records the override). It reads the timing report
that sits beside the bitstream, for all three toolchains: Quartus `.sta.rpt`
(worst setup slack over EVERY corner, not a corner picked by name), Vivado
`fit_summary.txt`, and nextpnr's log -- taking the LAST Fmax verdict per clock,
never the first, because the post-place estimate and the post-route result
disagree (32.56 MHz FAIL then 49.40 MHz PASS on the i5). Every log line now
carries `timing=MET|VIOLATED|unknown`, and a run whose timing is not MET prints
`NOT A VERIFICATION`.

**Two smaller things found alongside**, both config rather than conversion:

- `ep4cgx150Bram` embeds NO application. `JopTopVerilog` sets a `jopFile` only
  for `ep4cgx150BramGc`, so the plain preset produces a bitstream with an empty
  main memory. It is a fit-measurement configuration, not a runnable one, and
  nothing said so.
- `ep4cgx150BramGc`'s garbage output was NOT this violation -- see item 72. It
  survived the reclock unchanged. Attributing it here would have been wrong, and
  plausible.
