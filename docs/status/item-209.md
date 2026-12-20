# Item 209 — ~~The clock-pin check covers Xilinx only; Altera and Lattice accept a clock on an ordinary pin silently~~ — CLOSED 2026-12-20: every vendor's dedicated clock inputs are data, and a clock on an ordinary pin is a listed decision

Moved out of `docs/current-status.md` on 2026-12-20 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 209](../current-status.md#item-209).

> **CLOSED 2026-12-20.** `hw.ClockCapablePins` now holds every device's
> dedicated single-ended clock inputs, each vendor's rows from that vendor's
> own device data, and `ClockPinTest` holds every preset's board and PHY
> clocks to it. On Altera and Lattice a clock on an ordinary pin fails unless
> it is in `ClockCapablePins.acceptedOrdinary` with its reason. Three are,
> all PHY receive/transmit clocks the boards route to ordinary I/O: the
> EP4CGX150 DB_FPGA's RX_CLK (B10, item 166) and TX_CLK (B17), and the
> A-E115FB's RX_CLK (P5). Every board oscillator, on every vendor, is on a
> dedicated input.
>
> Guard: `ClockPinTest` resolves every snapshotted preset and requires each
> board and PHY clock to be on a dedicated input or an accepted exception
> (Altera, Lattice), or clock-capable (Xilinx board clocks).

## What was done (2026-12-20)

**The pin data, from each vendor's tool:**

| vendor | rule | source |
|---|---|---|
| Xilinx 7-series | P side of each MRCC/SRCC pair (unchanged, item 208) | `fpga/scripts/clock_capable_pins.tcl` (Vivado) |
| Altera | every bonded pad Quartus marks `BOOL_IS_CLOCK_PAD` whose function is CLKn / CLKnp / CLKnn / CLKIOn, both sides | `fpga/scripts/clock_capable_pins_quartus.tcl` (Quartus 18.1, `quartus_cdb`, `advanced_device`) |
| Lattice ECP5 | the TRUE side of each primary clock pair (PCLKTn_m) and of each PLL input pair (GPLLnT_IN) | `fpga/scripts/clock_capable_pins_ecp5.py` (Trellis `iodb.json`) |

Counts: EP4CGX150 DF27 16, EP4CE115 F23 15, 5CEBA2 U15 14, 10M08SA U169 8
and E144 8, EP4CE6 E22 7, LFE5U-25F BG381 14. Two judgment calls, stated in
the scripts: on the Cyclone IV GX the four transceiver REFCLK pads without a
CLKIO function are left out (Quartus flags them clock pads, but they feed the
transceivers); on the ECP5 the complement sides and the GR_PCLK pins (general
routing to the primary network) are left out.

Two traps in Quartus's database, for the next table: `get_pad_data` exists
only in `quartus_cdb` (and the fitter-side executables), not `quartus_sh`;
and walking pads by `INT_PAD_COUNT` misses the dedicated clock pads
entirely -- the walk has to go by package pin (`INT_PIN_COUNT`,
`LIST_PAD_IDS`).

**The check, `ClockPinTest` (jop.config, CI's unit-test job):** for every
snapshotted preset, its board clock port and every port `TimingConstraints`
creates a clock on, at the pins the generators assign:

- Altera and Lattice: a dedicated input, or an `acceptedOrdinary` entry;
- Xilinx board clocks: clock-capable (no waiver covers them; Vivado would
  stop at Place 30-574 after synthesis). Xilinx PHY clocks stay
  `PhyClockPinTest`'s waiver check;
- every accepted exception is a pin that needs one, and one some preset uses;
- not vacuous: clocks of all three vendors are checked, and B14 (dedicated),
  B10 (not), L19 (PCLKT3_0) and P3 (LLC_GPLL0T_IN) occur as expected.

**Proved red:** with no exceptions it failed naming exactly B10, B17 (the
EP4CGX150 DB presets) and P5 (`ae115fbDdr2Eth`); a planted exception on a
dedicated pin (B14) and a planted unused one each failed their test.

**What it found:** nothing new -- the three ordinary-pin clocks were all
known (item 166's B10; P5 already documented as unable to feed a PLL), and
the EP4CGX150's TX_CLK on B17 runs at 25 MHz in MII. What changed is that a
new board's clock on ordinary I/O now stops the unit tests instead of
building silently.

## The item as filed (2026-12-12)


**Filed 2026-12-12** from item 208; for later by the owner's decision, not a
top priority.

Item 208 gave the board model the pins of each Xilinx package that can take a
single-ended clock (`hw.ClockCapablePins`) and made `XdcGenerator` derive
Vivado's `CLOCK_DEDICATED_ROUTE FALSE` from them; `PhyClockPinTest` holds
every Xilinx preset to it. That waiver is Xilinx-specific -- only Vivado
REFUSES a clock on an ordinary pin (Place 30-574). Quartus and nextpnr accept
it and carry it to a global network through general routing, so a board that
routes a clock to ordinary I/O builds without a word, with the extra delay and
skew that costs. The EP4CGX150's RX_CLK on B10 is such a pin, and one of item
166's suspects.

**What to do:** make the table vendor-neutral -- each device's dedicated clock
inputs: Xilinx MRCC/SRCC P side (as now), Altera CLKn, Lattice ECP5 PCLK (the
open toolchain's database lists them: `/usr/share/trellis/database/ECP5/
<device>/iodb.json`, 36 PCLK functions on the LFE5U-25F); Altera's from
Quartus's pin-out for the EP4CGX150, EP4CE115, 5CEBA2 and 10M08. Then hold
every preset's PHY and board clocks to it: on Xilinx the waiver as now, on
Altera and Lattice a failure unless the pin is on a short list of accepted
exceptions, each with its reason (B10 -> item 166), so a new board's clock on
ordinary I/O is a decision rather than a silence.
