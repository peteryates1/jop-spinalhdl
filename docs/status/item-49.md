# Item 49 — ~~The UART divided the clock by an integer, so the baud was only right on lucky clocks — FIXED~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 49](../current-status.md#item-49).


**FIXED 2026-08-18.** `UartCtrl.setClockDivider` computes
`round(clkFreq / baud / samplesPerBit) - 1` and ticks on an integer count, so
the achievable rate is `clkFreq / (N x 5)` and nothing else. On this project's
clocks that is exact by luck, not design:

| board | clk | want | N | integer divider gives | error |
|---|---|---|---|---|---|
| EP4CGX150 SDR | 80.000 MHz | 2 M | 8 | 2,000,000 | exact |
| XC7A100T DB V5 | 100.000 MHz | 2 M | 10 | 2,000,000 | exact |
| Colorlight i5 | 40.000 MHz | 1 M | 8 | 1,000,000 | exact |
| A-E115FB DDR2 | 75.000 MHz | 1 M | 15 | 1,000,000 | exact |
| **A-E115FB @ 2 M** | 75.000 MHz | 2 M | 7 | 2,142,857 | **+7.14 %** |
| **Wukong Ddr3_366** | 91.676 MHz | 2 M | 9 | 2,037,244 | **+1.86 %** |

The two inexact rows are exactly the two documented gotchas: the A-E115FB's
"baud must divide 75 MHz / 5 exactly, 2 M does NOT", and the Wukong's
`DDR3_UART_BAUD = 2037000`. No integer can fix either -- 2 Mbaud from
91.676 MHz needs 45.838 clocks per bit.

**`jop.io.UartBaudTick`** replaces the divider with a phase accumulator (an
NCO): add `round(2^24 x baud x samplesPerBit / clkFreq)` each clock, tick on
the carry. `JopUartCtrl` wraps the stock `UartCtrlTx`/`UartCtrlRx` with it, and
both `jop.io.Uart` and `UartResetEscape` use it -- from one place, so the reset
escape can never decode at a different rate from the UART the host is tuned to.
Cost is an adder and 24 flip-flops.

Measured in simulation, in clock cycles so the testbench clock cannot flatter
it: Wukong **45.8379 cycles/bit against an ideal 45.8380 (-0.0002 %)** where
the divider was +1.86 %; A-E115FB at 2 M **37.5002 vs 37.5000 (+0.0006 %)**
where the divider was +7.14 %; EP4CGX150 unchanged at exactly 40.0000.

**Hardware.** EP4CGX150 download OK with an unchanged checksum and **8/8**
reset-and-redownload; Wukong downloads at a plain **2000000** instead of
2037000, **6/6** reset-and-redownload, `CARD OK`. Quartus +0.756 ns, Vivado
MET at WNS +0.109 ns.

**PROVEN ON HARDWARE 2026-08-18, both directions.** The A-E115FB now runs at
**2 Mbaud** — download OK, 6/6 then 4/4 reset-and-redownload, Quartus +0.762 ns,
download time roughly halved. The phase increment is `0x222222`, exactly
`round(2^24 x 2M x 5 / 75 MHz)`.

And the counterfactual was measured rather than argued. A CONTROL bitstream was
built with the preset at **2,142,857** — the rate the old integer divider
produced — leaving everything else identical:

| host rate | result against the control board |
|---|---|
| 2,000,000 | download fails, "no ready signal" |
| 2,142,857 (nominal) | garbage `\xda\xd2\xca` |
| 2.1 M / 2.2 M / 2.4 M / 1 M | garbage |

The board was demonstrably alive throughout, transmitting on the ~0.5 s ready
cadence. **No rate the CH340 can produce decodes it.** So 2 Mbaud really was
unreachable here before the fractional generator.

**The reason is stronger than this document used to claim.** The old note said
"+7.14 %, far outside UART tolerance", which is true but incomplete: even
*asking* the host for 2,142,857 does not help, because the CH340's divisors are
quantised and it cannot generate that rate either. There was no host rate that
matched. Tolerance is the second reason, not the first.

**A measurement trap worth keeping.** The first attempt at this control was
invalid and looked like a refutation: reading the 2 Mbaud board at a *requested*
2,142,857 returned 27/27 clean lines, which appears to disprove the intolerance
claim. It does not — the CH340 silently ignored the request and stayed at
2,000,000, so a perfectly matched link was being measured. Worse, opening it at
that rate wedged the bridge and produced a spurious 0/6 on the following reset
loop, which reprogramming cleared. Put the awkward rate on the FPGA side, where
the fractional generator makes it exact, and keep the host on a standard rate it
can actually synthesise.

**Do not oversell this.** On the Wukong it is TIDINESS, not a repair: 1.86 % is
inside 8N1 tolerance, both 2000000 and 2037000 decode cleanly against the new
bitstream, and the old pairing worked. What it buys there is a round number and
one less per-board constant. The functional win is the A-E115FB, where +7.14 %
is outside tolerance and 2 Mbaud was simply unavailable -- and that board is
**not attached, so that row is simulation only**. Its preset still asks for
1 Mbaud; raising it to 2 M would halve download time and should be tried when
the board is next connected.

Bitstreams built before 2026-08-18 still need 2037000 on the Wukong;
`run_bench`, the Makefile and the board doc all say so.
