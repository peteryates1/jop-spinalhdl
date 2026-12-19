# Item 187 — ~~The microsecond counter is wrong at a clock that is not a whole number of MHz~~ — CLOSED 2026-12-07: an exact rational accumulator

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 187](../current-status.md#item-187).


**Found 2026-12-03** by boundary review B15 ([item 110](../current-status.md#item-110)).
**Arithmetic verified; no elaborated build of the affected preset exists to
read.**

`Sys.scala:108` sets `divVal = (clkFreq.toLong / 1000000 - 1).toInt`,
dropping the fraction. `wukongDdr3Smp(6, MigProfile.Ddr3_366)` runs at the MIG
`ui_clk`, 91,675,834 Hz (`MigProfile.scala:42,66`, `JopConfig.scala:2134`):
`divVal` = 90, a 91-cycle tick, and a counter **0.74 % fast**. Every RT
period, `sleep` and `IO_US_CNT` reading on the validated 6-core DDR3 board is
off by that much. The prescaler is the only place the clock reaches Java — all
Java timing is in µs — and nothing checks it: the UART had the same fault and
got `UartBaudTick` (item 49); the PLL check that requires whole MHz
(`PllSpec.scala:121`) does not see the MIG clock. Separately, the 8-bit
`preScale` overflows above 256 MHz with no error.

**Failing test first:** elaborate `Sys` at 91,675,834 Hz and require µs drift
under 0.1 % over 10^6 cycles; and an elaboration failure (not a silent wrap)
for a clock above the prescaler's range. A fractional accumulator like
`UartBaudTick`'s is the obvious fix.

**FIXED 2026-12-07.** `Sys`'s prescaler is a rational accumulator: add `inc`
each cycle, tick and subtract `mod` on reaching it, with `inc/mod = 1e6/clkFreq`
reduced by the gcd (`Sys.usTickRatio`; a fractional rate is rounded to the
Hz, under 1e-8). Exact on average at any whole-Hz clock, error never
accumulating; at 91,675,834 Hz it adds 500,000 modulo 45,837,917. **Not**
`UartBaudTick`'s power-of-two accumulator, which would drift slightly even at
100 MHz: here a whole number of MHz reduces to "add 1 modulo MHz", the old
divider's tick on the old divider's cycle, so nothing changes on those
designs. The width comes from the modulus, so there is no 256 MHz limit
(7 bits at 100 MHz, as small as the old prescaler; 26 at 91.676 MHz).

**Test first** -- `jop.io.SysUsCounterTest` (in CI's `jop.io.*`), counting
cycles as `UartBaudTickSim` does:

| case | before | after |
|---|---|---|
| 10^6 cycles at 91,675,834 Hz: true time 10,908 us | 10,989 us (+0.74 %) | within 1 us |
| 300 MHz, above the old prescaler's range | fails | 1,000 us in 300,000 cycles |
| 80 and 100 MHz, every cycle: `us == cycles / MHz` (regression guard) | pass | pass |

DoAll in Verilator (100 MHz): **44,477,039 cycles, unchanged** -- the
whole-MHz schedule is cycle-identical. `SysFormal`, `jop.io.*`, `jop.core.*`:
250 pass.

**JopSim** reproduced the truncation on purpose (item 189); it now counts
`floor(cycles * inc / mod)`, the accumulator's own count. The JopSim
differential takes `CLK_HZ` (JopSim `-Dclkfreq`, `JopGenGcAppSim clk=`):
`TimerIntTest` at 91,675,834 Hz gives 16/16 lines identical, `rate 92` on both
(the old divider gave 91); CI runs it beside the 100 MHz one.

**Hardware, 2026-12-07: the Wukong, `wukongDdr3Smp 6 Ddr3_366`** (the MIG IP
regenerated for 2727 ps, ui_clk 91.675834 MHz; **timing MET, WNS +0.224 ns,
WHS +0.023 ns**). New `test.UsClockTest` prints `IO_US_CNT` and `IO_CNT` each
time the counter passes another second; the host timestamps the lines. Over
29 s, 31 lines:

| | measured |
|---|---|
| cycles per counted microsecond | **91.6758** (nominal 91.675834; the old divider: 91) |
| the board's clock, `IO_CNT` over host time | 91.7104 MHz |
| `IO_US_CNT` against the host clock | +377 ppm |

The counter is now exact against the clock it runs on. The +377 ppm left is
the CLOCK, not the counter: the design's PLL makes the MIG reference ~400 ppm
high (97.826 against 97.787 MHz, `docs/boards/qmtech-wukong-board.md`), and
`IO_CNT` shows the same. The old divider added +7,400 ppm on top. The MIG IP
was regenerated back for `Ddr3_400` afterwards -- through `wukongDdr3Smp 4
Ddr3_400`: plain `wukongDdr3` names no profile, so it writes no MIG config and
refused against the 366 one (the board doc's restore step now says so).

**Guard:** `SysUsCounterTest`; the 91,675,834 Hz JopSim differential in CI's
`card-table-tests`. `UsClockTest` repeats the board check on any build.
