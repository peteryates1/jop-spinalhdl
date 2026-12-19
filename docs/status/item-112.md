# Item 112 — ~~`ConstraintDriftTest` covers 2 presets of 46~~ — CLOSED 2026-12-08: every hardware-verified preset has an oracle; every preset has a snapshot

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 112](../current-status.md#item-112).


It compares generator output against tracked oracles for `wukongSdram` and
`wukongDdr3` — and nothing else. `JopTopVerilog.resolveBase` accepts 46 names.

That is the STRONGEST check in the tree: an actual diff against a known-good
file, as opposed to `GeneratedConstraintsTest`'s completeness assertions. It has
roughly 4 % coverage.

The obstacle is real: most tracked `.qsf` files are BOARD pin references whose
port names are the board's rather than the design's, so a direct diff needs a
name mapping. Worth solving for the Altera boards, where the generators had no
drift coverage at all until 2026-08-31.

**Closed 2026-12-08.**

- **It covered 4, not 2.** `wukongSmp` and `xc7a100tDbSerial` were added in
  September. `resolveBase` now accepts 57 names.
- **54 are now diffed** on pins, I/O standards and clock periods, against
  three kinds of oracle:
  - tracked hand-written files: Wukong, DB_FPGA V5, Alchitry Au;
  - board references: QMTECH's EP4CGX150 core/daughter `.qsf`, the
    `fpga/bringup/` designs, and the A-E115FB document's connector table;
  - the deleted projects the CYC5000, A-E115FB and i5 ran from, restored
    verbatim under `spinalhdl/src/test/resources/constraint-oracles/`, and
    the pin lines of jopmin's MAX1000 project.
- **Board names need a mapping, and it is data a test checks:** every rename
  is used, present in its oracle, and one-to-one.
- **No pin disagreed.** There are two known gaps, both deliberate:
  - the A-E115FB's LEDs and console are 2.5 V since the 2026-10-12 jumper
    measurement;
  - `colorlightDbI5Eth` times `e_rxc` at 25 MHz (`TimingConstraints`,
    "EXCEPT RGMII ON AN ECP5").
- **Snapshot only:** `ep4ce6Sdram`, whose hand-written project assigned no
  pins.
- **Nothing generated:** the two Wukong dual presets, which read
  `wukong_dual.xdc`.
- **Every snapshot is regenerated deliberately**, with
  `JOP_UPDATE_CONSTRAINT_SNAPSHOTS=1 sbt "testOnly jop.config.ConstraintSnapshotTest"`.
  That run fails on purpose, so an update never passes silently.
- **Left open:**
  - `wukong_dual.xdc` is compared with nothing;
  - there is no oracle for the i9+ SDRAM balls, the XC7A100T DB's
    peripherals, the DB V5 console, or the i5 base board's parked SDRAM pins
    and `ser_rxd`;
  - the standalone and exerciser tops are outside `resolveBase`.

Guard: `ConstraintDriftTest` and `ConstraintSnapshotTest` (`jop.config`).
Proved red by six scratch edits:

- an EP4CGX150 SDRAM pin: 11 presets;
- the A-E115FB `clk_in` standard: 4;
- the board clock doubled: 31 drift, 51 snapshot;
- LVCMOS25 on the Xilinx LEDs: 28;
- the console's TXD and RXD crossed: 52 of 54 drift, all 55 snapshots;
- a dead, colliding rename: the mapping test.
