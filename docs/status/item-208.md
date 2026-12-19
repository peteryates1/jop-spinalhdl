# Item 208 — ~~`xc7a100tDbFull` does not place: its GMII RX clock is on a pin that is not clock-capable~~ — CLOSED 2026-12-12: the waiver follows from the pin now, and the preset runs DoAll on the board

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 208](../current-status.md#item-208).


> **CLOSED 2026-12-12** (21f1883b). Fixed for the class, not the preset: the
> board model now knows which package pins can take a single-ended clock --
> `hw.ClockCapablePins`, the P side of each MRCC/SRCC pair, generated from
> Vivado's own device data by `fpga/scripts/clock_capable_pins.tcl` for the
> three Xilinx packages we build (XC7A100T-FGG676 24 pins, XC7A50T-FGG484 20,
> XC7A35T-FTG256 12). `XdcGenerator` writes `CLOCK_DEDICATED_ROUTE FALSE` for
> `e_rxc` (and MII's `e_txc`) exactly when the clock's pin is not one of them,
> in every Ethernet mode (GMII, MII, RGMII 100/1000), and refuses the old
> `rxClkNotClockCapable` / `txClkNotClockCapable` flags. A device the table
> does not know is refused, never guessed.
>
> - Snapshots: `xc7a100tDbFull` gains the waiver; `xc7a100tDbEth` and
>   `xc7a100tDbMii` keep theirs and gain a comment line; no other preset moves.
> - Built with the board's flow: places, **timing MET, WNS +0.346 ns** (WHS
>   +0.045; `e_rxc` +0.767), `check_timing` no unclocked or unconstrained
>   endpoints. The 12-4739 on `clk_eth_ddr3_clk` appears once, in
>   `synth_design` with the clock wizard black-boxed; the routed design has
>   no inter-clock row between `clk_eth_ddr3_clk` and `clk_pll_i`, so the
>   asynchronous group did apply.
> - On the board (XC7A100T + DB_FPGA V5): **DoAll 68/68 x2**, timing MET,
>   through `hw_verify` -- the preset's first verified run.
>
> Guard: `PhyClockPinTest` generates every Xilinx preset's XDC and requires
> the waiver on each PHY clock exactly when its pin cannot take a clock, and
> that both outcomes occur (DB_FPGA presets waived, at least one board not).
> Proved red on the unfixed generator: `xc7a100tDbFull: e_rxc is on L5, NOT
> clock-capable ... the XDC does not waive its dedicated route`.

**Filed 2026-12-10** from items 8/168's Vivado runs (agent).

- Placement stops at `Place 30-574`: `e_rxc_IBUF` is on IOB_X1Y92 (pin L5),
  which is not clock-capable.
- `JopConfig.xc7a100tDbFull` passes `params = Map("gmii" -> true,
  "phyDataWidth" -> 8)` WITHOUT `"rxClkNotClockCapable" -> true`, which
  `xc7a100tDbEth` has -- so its generated XDC lacks the
  `CLOCK_DEDICATED_ROUTE FALSE` waiver.
- Its XDC also draws `CRITICAL WARNING [Vivado 12-4739] set_clock_groups ...
  clk_eth_ddr3_clk` (line 130); per earlier findings that may be only the
  synth-time parse -- judge it after link.

**What to do:** set the parameter (or derive it from the board's pin, so a
preset cannot forget it), update `constraint-snapshots/xc7a100tDbFull.snapshot`,
build it, and check the 12-4739 after link. Nothing builds this preset in CI
or cold-check, which is why it went unseen.
