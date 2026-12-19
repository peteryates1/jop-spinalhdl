# Item 104 — ~~the generators restate board facts as literals~~ — CLOSED 2026-12-08: the clock port, the I/O standard and the PLL clocks come from the config

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 104](../current-status.md#item-104).


From the 2026-08-30 review, "suspected" tier. Three findings, one fix pass —
each restates in a generator something the config already knows.

- `TimingConstraints.scala:127` — `pllOutputs = Seq(1, 2, 3)` and
  `Board.scala:105` `alteraClockPath` encode the EP4CGX150's altpll hierarchy.
  MAX1000 uses `c0/c1`; CYC5000 uses `outclk_*` on a path that is not
  `altpll_component` at all. Neither consults `PllSpec`, which exists as the
  single source for PLL shape.
- `QuartusProject.scala:72` states `"3.3-V LVCMOS"` device-wide, three lines
  below a comment reading *"what Quartus CANNOT know stays here: which I/O
  voltage the board wires its banks to"*. `XdcGenerator.scala:128` defaults
  every pin to `LVCMOS33` and never reads `portIoStandards` at all.
- `TimingConstraints.scala:123` says `clk_in`, `XdcGenerator.scala:37` says
  `sys_clk` on port `clk`, `LpfGenerator.scala:85` states it a third way. The
  fact is already in `manufacturer.explicitClockPort`.

**Why this is not urgent and is still real.** What protects the other boards
from the PLL literal is `instanceName.isEmpty` — a DIFFERENT fact from "this
PLL has three outputs". Add an instance name to the MAX1000 and Quartus
discards the entire `set_clock_groups` with a warning.

**The I/O standard half got sharper on 2026-08-31**: see [item 103](../current-status.md#item-103).
Board voltages in this project have been wrong in the docs for weeks at a time,
and a generator that hardcodes one is a place that cannot be corrected by
measuring.

**Closed 2026-12-08.**

- **The PLL third was already gone.** Item 173 made every constraint name the
  design's PLL by its instance and output order (`designPll`,
  `PllVendor.clockPath`).
- **The clock port was live.** `TimingConstraints` put the board clock on
  `clk_in` for every vendor, so its Vivado rendering named a port no Xilinx
  top has, and `XdcGenerator` wrote its own `create_clock` on `clk` beside it.
  - `BoardDesign.clockPort` is now the one answer, from
    `Manufacturer.explicitClockPort`.
  - `TimingConstraints.boardClock` is the one constraint. On Vivado it is
    still named `sys_clk`, the name the tracked `sdr_cdc.xdc` files use.
- **The I/O standard was live.**
  - `Board.ioStandard`/`portIoStandards` are `hw.IoStandard`, rendered per
    toolchain. They used to be each toolchain's own spelling: "LVCMOS33" in
    one field, "2.5 V" in another.
  - One lookup, `PinResolver.ioStandard`, serves QSF, XDC and LPF. Two
    boards disagreeing on a port are refused.
  - The XDC no longer writes LVCMOS33 on every pin, nor the Quartus project
    "3.3-V LVCMOS" device-wide.
- **Output:**
  - QSF, project Tcl, XDC, LPF and hw_verify descriptor are byte-identical
    for 27 presets.
  - The RTL is byte-identical for 11.
  - Only `TimingConstraints`' own Xilinx rendering changes, and no flow reads
    it.
- **Left open:**
  - `XdcGenerator` still writes `CFGBVS VCCO`/`CONFIG_VOLTAGE 3.3` for every
    board.
  - `MeshPrbsTop` writes its own XDC with LVCMOS33.
  - `TimingConstraints`' DDR2 false paths name ports as literals. They are
    held to the real top by the new port test.

Guard: `ConstraintFactsTest` (`jop.config`), 10 tests.

- 5 were red on the unfixed code: the port check on wukongSdram, and the four
  I/O-standard checks.
- The PLL check was proved red by restoring the pre-173 literal.
