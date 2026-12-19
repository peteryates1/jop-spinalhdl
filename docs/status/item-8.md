# Item 8 — ~~XC7A100T timing margin is +0.001 ns — one bad run in seven~~ — CLOSED 2026-12-12: item 163 gave it +0.43..+0.65 ns

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 8](../current-status.md#item-8).


> **CLOSED 2026-12-12 by [item 163](../current-status.md#item-163).** With all three steps in
> (60a66279), `xc7a100tDbSerial` meets by **+0.427..+0.649 ns** over five
> placer runs from one `post_synth.dcp` (make flow +0.568), against
> +0.002..+0.071 before; its worst path is now in the memory controller and
> the DDR3 cache adapter, not the core. On the board: **DoAll 68/68 x3 and
> DeepAll 4/4 x2**, timing MET, through `hw_verify`. The margin was never a flow
> setting; it was the stack cache's same-cycle decisions.
>
> Guard: none in CI, which has no Vivado. `hw_verify` refuses a violating
> bitstream, so a board result cannot be claimed on one.

**XC7A100T timing margin is +0.001 ns**, with one bad run in seven during
regression testing. A regression platform with no margin manufactures false
failures. Re-implement for margin.

**2026-12-10: see [item 168](../current-status.md#item-168)'s note of this date.** The same core
cone ([item 163](../current-status.md#item-163)'s family A) sets every DB_FPGA preset's margin;
with the closure directives already in the flow, 13 placer runs over three
presets spread −0.442..+0.207 ns, and `xc7a100tDbSerial`'s own make flow
meets by +0.071. The margin is not a flow setting to re-implement for; it is
item 163's restructuring.

**Same day, at 3eae8946 (items 17/204 merged): WNS +0.014 ns** on
`xc7a100tDbSerial`'s make flow -- the margin moves with every unrelated change.
On the board through `hw_verify`: **DoAll 68/68 x3, timing=MET**. (The first
attempt found the board's Pico wedged -- JTAG worked, its UART bridge sent
nothing for any bitstream, the 10-28 known-good one included -- and a power
cycle cleared it; not this build.)
