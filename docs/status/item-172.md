# Item 172 — ~~Parts.scala named every Artix-7 at speed grade -1, and three of the four Vivado boards build -2~~ — CLOSED 2026-10-28: a part lists its grades and defaults to the slowest; each board sets its own

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 172](../current-status.md#item-172).


**Found 2026-10-28** with item 168's rebuild. The build summary said
`FPGA: XC7A100T-1FGG676C` while Vivado built and timed for `xc7a100tfgg676-2`.
Parts.scala held one fixed ordering code per device, so the single XC7A100T,
-1, served both the Wukong and the QMTECH core board, whose board docs say -2.
Each Vivado flow carried its own `PART` constant, and three of the four
boards disagreed with their Board: the Wukong, the QMTECH XC7A100T core and
the Alchitry Au V2. All three flows build -2. Only the i9+ matched (-1). A
timing pass at -2 says nothing about a -1 chip.

**The fix.** `FpgaDevice` is now a die, a package, the
grades the vendor sells it in, and one grade. The grade defaults to the
slowest commercial one: -1 on Artix-7, -6 on ECP5, 8 on the Cyclones. Timing
closed there holds on every faster grade of the die. `name` (the ordering
code, Quartus's DEVICE) and `vivadoPart` are derived from those fields. A Board
sets its chip's grade with `withGrade`, and a grade the die is not sold in
fails at elaboration. The boards:
- the Wukong and the QMTECH XC7A100T core: -2, from their board docs;
- the Alchitry Au V2: -2, from its flows and the two docs with build results.
  It has no board doc, and the chip marking is unread;
- the i9+: keeps -1, since its grade is unknown under the heat sinks.

Every Altera and Lattice name is byte-identical to before. The EP4CGX150 and
EP4CE115 boards get I7 by override.

**Not done: a single source for the part.** The Vivado Makefiles keep their
`PART` constants. The bring-up designs need a part where no build summary
exists: the UART echo, loopback and TX generator, the DDR3 and SDRAM
exercisers, the flash programmer, and the i9+'s clock IP. The guard holds
every constant to its board instead.

Guard: `spinalhdl/src/test/scala/jop/config/FpgaPartTest.scala` -- every
fpga/*/Makefile that sets PART is mapped to its board and must match it, every
board's ordering code exactly, the slowest default and the refused grade. Red
before the fix on the four mismatched flows.
