# Item 94 — Nothing generates into the source tree any more (CLOSED)

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 94](../current-status.md#item-94).


The eight generators listed as OPEN under item 93 are converted. Every FPGA
flow in the tree now writes to `build/<config>/`, and the legacy
`*TopVerilog` objects that wrote to `spinalhdl/generated` are deleted rather
than left as a trap — running one by hand would have recreated the directory.

| generator | now |
|---|---|
| `UartEcho`, `Ddr3Exerciser`, `FlashProgrammerDdr3`, `SdramExerciserWukong` | `build/<cfg>/rtl` via `StandaloneBuild` |
| `ConfigFlashExerciser`, `FlashProgrammer`, `UartTest` | generated Quartus project, `.qsf`/`.qpf` deleted |
| `Ddr2Exerciser` | generated Quartus project, `.qsf`/`.qpf`/`.sdc` deleted |
| `JopTopVerilog max1000Sdram` | see item 93's MAX1000 entry |

**Every switch was diffed against the file it replaced before being made**, and
the diffs are what made it safe:

- config-flash exerciser: all 8 pins identical; programmer: all 9. Builds are
  637 LEs / 8 pins and 337 LEs / 9 pins.
- DDR2 exerciser: the 8 board pins identical. The 110 `mem_*` assignments in
  the old `.qsf` were redundant -- `ddr2_pins.qsf`, which the generated project
  `source`s, carries them. 7,620 LEs / 118 pins.

**Three generator gaps this exposed, all of the same shape** -- a generator
encoding one flow's naming as if it were universal:

1. `QuartusProject` emitted `ENABLE_CONFIGURATION_PINS OFF` unconditionally. A
   design driving the EPCS needs it `ON` plus four `RESERVE_*` lines or its
   pins stay reserved and it is wired to nothing. Now keyed off whether the
   DESIGN declares a `cfgflash` device, not off what the board carries.
2. `Board.QmtechEP4CGX150` had **no config-flash device at all**, so a
   generated project would silently have dropped all four EPCS pins.
3. `QsfGenerator.toIoStandards` looked up I/O standards by port name, and
   boards spell the reset `"reset"`. The DDR2 exerciser calls it `rst_n`, got
   no standard, and inherited the global 3.3-V LVCMOS on a pin in the 1.8 V
   DDR2 bank -- `Error (169029): Pin rst_n is incompatible with I/O bank 5`. A
   reset port now falls back to the board's `"reset"` entry whatever it is
   called.

**Ports were renamed to the convention rather than aliased in the generators.**
`flash_*` -> `cf_*` on the two EPCS tops, and `clk`/`uart_tx`/`uart_rx` ->
`clk_in`/`ser_txd`/`ser_rxd` on the DDR2 exerciser. Justified because the pins
those names resolve to are *identical* to the ones the board's converted JOP
flow already generates -- the RTL's own comments recorded them.

**The XDC side is still NOT converted**, and deliberately: `XdcGenerator`
filters UART pins on `verilogPort.startsWith("ser_")` and emits the clock as
`clk`, so for the Vivado tops it silently drops pins. See item 93. The Quartus
generators did not have that problem because those tops already used the JOP
spelling.

`uart_test` was a bonus find: a `.qsf` and RTL with **no Makefile target at
all**, so neither could be built by anything. Converted and given a target.

**2026-11-03: six steps that LOAD a bitstream stayed behind.** The builds
moved on 2026-08-29; not every step reading their output moved with them.
`make program` on the Au's DDR3 exerciser ran a Vivado script of its own that
looked in `fpga/alchitry-au-ddr3-test/vivado/build/` and programmed whichever
JTAG target hw_server listed first. The guard written for it found five more:

| board | step | loaded | now |
|---|---|---|---|
| Au | DDR3 exerciser `program` | its own `vivado/build/` | openFPGALoader, the unit's probe and loader, as hw_verify loads it |
| Au | `flash-programmer` | the script's default, `vivado/build/` | openFPGALoader through the unit's probe (item 90) |
| Wukong | `program`, `program-flash` (the default flow, BRAM) | `vivado/build/wukong_jop_bram/` | `build/wukongBram/` |
| Wukong | `sdram-program` | `vivado/build/wukong_sdram_exerciser/` | `build/sdramExerciserWukong/` |
| A-E115FB | `exerciser-program` | `output_files/ddr2_exerciser.sof` | the shared `program-sof` in the exerciser's flow (`assert-device`, cable by serial) |

The Au's flash programmer is the item 90 fix done by half: its script had
taken the path from its caller since then, but `make flash-programmer` never
passed one, so it fell back to the old path -- a default pointing where
nothing writes is the old path surviving the conversion. Both Au program
scripts went later the same day: the Au loads through openFPGALoader now
(item 90).

**Guard: `check-no-intree-bitstream.sh`** (in `make check-build`). In the
fpga/ flows' code, a path to a `.bit`/`.rbf`/`.sof`/`.jic`/`.pof` must start
at a directory the flow computes, or at `build/` through `../`. Red first on
the unfixed tree: six lines in four boards. It cannot see a variable that is
itself a source-tree directory (the bring-up jigs build beside their sources on
purpose).

**Checked:** on `jop-au-1`, `make program` loaded the exerciser through the
unit's probe and `make run` showed 131,981 PASS lines and no FAIL; the Au is
parked on `auSerial` again. The other four by dry run only (`make -n` names
the build-tree file and the unit's probe or cable): none of their builds
exists here.
