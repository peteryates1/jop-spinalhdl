# Item 78b — a vendor DRAM PHY owns its own clock constraints

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 78b](../current-status.md#item-78b).


> **Rediscovered the hard way 2026-08-31.** This item had no anchor and nothing
> linked to it, so writing `GeneratedConstraintsTest` I asserted that every
> board emits a `create_clock`, watched the A-E115FB fail, and briefly took it
> for a serious defect in a board validated on hardware the day before. The fact
> below is what settles it, and the STA report confirms it independently:
> "Unconstrained Clocks: 0", worst-case setup slack +1.050 ns.
>
> An item that cannot be linked to is an item that gets rediscovered.

The generated `.sdc` created the board clock and called `derive_pll_clocks`,
which is right for every other Altera board and wrong here. ALTMEMPHY ships
`ddr2_64bit_phy_ddr_timing.sdc` (pulled in by its `.qip`) and already does both.
Doing it again re-derived the PHY's internal clocks under our constraint instead
of its own, and the board went from the **+0.584 ns** its hand-written project
achieved to **-4.807 ns, TNS -14,397** -- identical RTL, identical pins.

`TimingConstraints` now emits, for Altera + DDR2, only what the PHY does not own:
the four JOP-side I/O false paths. That reproduces the hand-written
`jop_ddr2.sdc` exactly, whose header said so in one line all along.

**Adding a constraint is not conservative.** The instinct that a generated `.sdc`
should say MORE than a hand-written one had it backwards; here the extra two
lines cost 5.4 ns.

## Gotcha — `hw_verify.py` took 2m09s on a DDR2 timing report

The DDR2 `.sta.rpt` is **297,552 lines** of very wide tables and the corner-header
regex backtracked across all of them -- reading as a hang, on a script whose
whole purpose is to fail fast. A substring test before the regex: **0.081s**,
same answer.
