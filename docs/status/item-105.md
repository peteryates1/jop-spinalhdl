# Item 105 — ~~assembly navigation assumes the first board is the FPGA~~ — CLOSED 2026-12-08: board order is held irrelevant; uart= resolves per system

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 105](../current-status.md#item-105).


`HwVerifyDescriptor.scala:124` and `LpfGenerator.scala:70` use
`assembly.boards.head`; everything else uses `fpgaBoard`
(`boards.find(_.hasFpga).get`). `SystemAssembly`'s `require` guarantees SOME
board carries an FPGA, not the first one.

Safe today only because every composite happens to list the core board first. A
daughter-board-first assembly gives `HwVerifyDescriptor` `FAMILY=unknown` and no
`PROBE_ALIAS`/`CONSOLE_ALIAS` lines, and hands `LpfGenerator` the daughter
board's `ioStandard` and `parkedPins`.

Same root: `UartPartOverride` (`JopConfig.scala:179`) validates against
`fpgaBoard.devices` only, so `JopTopVerilog wukongDualIndependent uart=J11_UART`
is refused even though `assembly.pinMapping` resolves it — `J11UartAdapter` is a
second board in the assembly. Loud rather than silent, but wrong.

**Closed 2026-12-08.**

- **The `boards.head` reads were already gone.** `HwVerifyDescriptor` and
  `LpfGenerator` had used `fpgaBoard` since a87ea06e (2026-10-10), with no
  test.
- **`uart=` still answered a weaker question than the constraints ask.** It
  checked for a part NAME on any board.
  - That passed an LED and an SDRAM chip.
  - On a two-system design it moved both consoles onto one part:
    `wukongDualIndependent uart=J11_UART` put both UARTs on balls A5/A4
    without complaint.
- **Now the part's TXD and RXD must resolve through the assembly**, which is
  the question `PinResolver` asks.
  - `uart=<system>:<part>` moves one system's console.
  - Two systems sharing a ball are refused, and so is `ddr3:PICO_UART0`: it
    reaches J11 too, under another name.
  - An unknown system is refused.
  - The comment at `wukongConsolePart` that said the dual builds "cannot use"
    `uart=` is corrected.

Guard: `AssemblyOrderTest` and `UartPartOverrideTest` (`jop.config`).

- **`AssemblyOrderTest`.** Every multi-board preset, with its FPGA board
  listed last, must generate identical timing, QSF/project, XDC, LPF and
  descriptor. A base-board-first i5 is checked too, with a distinguishing I/O
  standard. Red with `boards.head` restored: colorlightDbI5Eth's descriptor
  said `BOARD=colorlight-atari800-base-v1.0`.
- **`UartPartOverrideTest`.** 5 of 7 were red on the unfixed code. The other
  2 are red with the `fpgaBoard.devices` check restored.
