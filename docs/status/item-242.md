# Item 242 — ~~The debugger shares the console's serial port, also where a board has two~~ — CLOSED 2026-12-30: `debug=<part>` gives it the second one

Its entry in the index is [item 242](../current-status.md#item-242).

> **CLOSED 2026-12-30,** the day it was opened (owner, who wants two serial ports on a board for
> this: one the console, one the debugger's).
>
> **Guard:** `DebugLineTest`, the pins on four boards and what is refused; `DebugLineTopTest`, a
> question and its answer at the pins of the whole top, with the console silent;
> `.github/scripts/check-debug.py --port <console> --debug-port <debugger's>` on a board.

---

## What it was

`jop debug --port` took the console's line over: a break and a `D` made it the debugger's, and
what the program printed came in frames. No other program could have the console open meanwhile,
and a program that read it found a zero byte or two. A board with one line still works so.

## What it is

[A line of its own](../architecture/serial-remote-debug.md#a-line-of-its-own): a second UART in
`JopTop`, ports `dbg_txd` and `dbg_rxd`, before the port that the simulations already used
(`DebugConfig(console = false)`). `jop debug` halts the cores over the one line, loads the program
over the other, and prints what comes there as it is.

## Checked, 2026-12-30

| Design | Slack | `check-debug.py`, console and debugger apart |
|---|---|---|
| `xc7k325tDdr3 debug=PICO_UART0` | +0.952 ns | all of it |
| `wukongDdr3 debug=PICO_UART0` | +0.554 ns | all of it |
| `xc7a100tDbSerial debug=RP2040` | +0.110 ns | all of it |
| `colorlightDbI9PlusSdram debug=STAMP_CDC1` | +2.778 ns | all of it |

All have one core, so the part with two cores was not run. The tests were red with the two pins
crossed, with the RP2040's second channel not told from its first, with the console's pins
allowed under another name, with the transmitter left off, with the receiver on the console's
pin, and with the answers on the console's.

The i5's second channel is not connected on its unit. Not made: the switch on a design with two
systems, which refuses it.

## Seen on the way: a port at another speed than it says

The Kintex's second port was at 9,600 baud, twice, while the computer had set 115,200 once and
2,000,000 the other time: JOP did not answer, and a loopback passed, only too slowly. Asking for the same speed again changed
nothing; asking for another did. A USB reset, a load of the FPGA and a restart of the Pico do not
bring it about, and the cause is not known. `jop debug` and `jop run` ask for another speed first.
The Wukong's port that took characters and sent none on 2026-12-29
([item 226](../current-status.md#item-226)) may have been the same.
