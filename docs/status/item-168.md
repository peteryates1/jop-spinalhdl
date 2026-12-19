# Item 168 — ~~`xc7a100tDbEth` misses timing by 0.058 ns, on a core path~~ — CLOSED 2026-12-12: item 163 took the path away; +0.52..+0.78 ns

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 168](../current-status.md#item-168).


> **CLOSED 2026-12-12 by [item 163](../current-status.md#item-163).** At 60a66279 the make flow
> meets by **+0.780 ns** and the four placer variants by +0.516..+0.780 --
> against −0.313 (make) and −0.251..+0.073 at ae69cec4. The worst path is in
> the memory controller and the DDR3 cache adapter; family A, the
> `ir_reg` -> `rotBusy` -> ROM-address path this item was filed on, has
> +1.07 ns. On the board: **DoAll 68/68 x3, timing MET** (`hw_verify`, no
> `--allow-violated`). Item 170's 1 Gb/s receive loss is a separate fault and
> stays open.
>
> Guard: none in CI, which has no Vivado; `hw_verify` refuses a violated
> bitstream.

**Found 2026-10-12** building [item 166](../current-status.md#item-166)'s module-swap presets
(`f7e435f`). The XC7A100T + DB_FPGA V5 with GMII Ethernet reaches WNS
**-0.058 ns** at 100 MHz once the clock wizard's Ethernet output is grouped,
and the failing path is in the core, not the MAC: fetch `ir_reg` ->
`romAddrReg`, 13 logic levels. Before the group it missed by 2.591 ns, on
crossings that were never synchronous. `hw_verify` refuses a violated
bitstream, so any hardware run of this preset is a measurement, not a
verification.

The same shape as [item 73](../current-status.md#item-73) (`ep4cgx150DbVgaDma`, -1.011 ns): a
preset adds a peripheral, and the core's own path loses its margin.

**Measured 2026-10-27, on this violating build** (so a measurement, not a
verification): DoAll 68/68 twice (`hw_verify --allow-violated`), and
EthRxDiag shows the Ethernet clean both ways at 1000M -- 19 frames received
byte-exact with no errors, its broadcasts on the LAN. NetTest crashes at start
here, but that is [item 169](../current-status.md#item-169), not this miss: the same crash happens
on a timing-clean ECP5 build, and it comes from the serial-boot handshake, not
the bitstream.

**Rebuilt 2026-10-28 with item 169's fix: timing MET, WNS +0.007 ns**, 0 failing
endpoints, on the same path (fetch `ir_reg[9]` -> `romAddrReg`, 78 % routing)
with the same directives. So the 10-12 miss was placement noise around zero,
and the margin is still nil: the next rebuild can miss again. On this build
`hw_verify` ran without `--allow-violated`: **DoAll 68/68, timing=MET** -- the
preset's first verified result. Its Ethernet is NOT clean, though: see
[item 170](../current-status.md#item-170). The "clean both ways at 1000M" above came from 19
frames of zeros and pings, a test that cannot show item 170's failure.

**2026-12-10 (agent, items 8/168): the closure directives were ALREADY in this
flow, and the make flow now misses.** `ddr3-build` passed all six directives
inline with `CLOSURE_DIRECTIVES`' values, so every margin above was measured
WITH them; it now passes `$(CLOSURE_DIRECTIVES)` and
`check-vivado-directives.sh` holds it (7 closure flows; red with the
directives removed or one changed). 19 runs at ae69cec4, final routed reports,
all `clk_pll_i`, hold met everywhere:

| preset | make (ExtraTimingOpt) | Explore | ExtraNetDelay_high | ExtraPostPlacementOpt | AltSpreadLogic_high |
|---|---|---|---|---|---|
| xc7a100tDbSerial | +0.071 | **−0.442** | +0.029 | +0.040 | +0.207 |
| xc7a100tDbEth | **−0.313** | **−0.144** | +0.008 | +0.073 | **−0.251** |
| xc7a100tDbMii | +0.001 | +0.109 | — | +0.013 | 0.000 |

(Placer variants from the same `post_synth.dcp`.) No directive wins on every
preset. A pblock on core 0's pipeline (Eth: −0.013 / +0.096 / −0.010) only
moves the worst path to the second cone. The worst path is [item
163](../current-status.md#item-163)'s family A: `ir_reg` -> `selRda` -> `rdaddr`/`sp` -> bank
compare (two CARRY4) -> `rotBusy` -> freeze enable (fanout 201) ->
`romAddrReg_reg_rep_*` (the microcode ROM BRAM), 11-14 levels, 76-80 %
routing; the stack-cache RAMs in BRAM column X0, the ROM in X1. The second
cone is family B (victim choice / bank state, 5-6 CARRY4). Options, none
taken: (1) item 163 -- compute the rotation/region check a cycle earlier, the
only one covering both cones; (2) freeze the ROM by its port ENABLE rather
than the address mux (~3 LUT levels off family A, but B then sets WNS: about
+0.1-0.3 ns net, and it changes every board's Generic ROM path); (3) pblock
and (4) directive shopping, measured above, are not fixes.
