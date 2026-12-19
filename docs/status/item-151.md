# Item 151 — ~~`XdcGenerator` is wrong for the DB V5: TX/RX crossed, reset missing~~ — FIXED, hardware-proven 2026-09-10

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 151](../current-status.md#item-151).


Found 2026-09-10 while attempting [item 149](../current-status.md#item-149). Generating constraints
for `xc7a100tDbSerial` and diffing against the tracked, **hardware-proven**
`xc7a100t_dbv5_base.xdc` (the +0.117 ns flagship, DoAll 66/66):

```
generated:  ser_rxd -> A5    ser_txd -> B5    (no resetn at all)
tracked:    ser_txd -> A5    ser_rxd -> B5    resetn -> P4
```

The tracked file states the wiring and why:

```
# RP2040 GPIO0 (TX) -> J3 pin 7 -> FPGA B5 (FPGA rxd)
# RP2040 GPIO1 (RX) <- J3 pin 8 <- FPGA A5 (FPGA txd)
```

**Crossing TX and RX gives silence at every baud**, which is indistinguishable
from a design that never boots — the exact failure the Wukong's own constraint
file carries a warning about. Had the conversion gone ahead, the flagship board
would have come back dead and the constraints would have been the last place
anyone looked.

`resetn` is a separate omission: the generator **does** emit it for the Wukong,
so the capability exists; the DB V5 board model does not declare the core
board's SW2 reset.

**Root cause NOT resolved, deliberately.** `Board.scala:978` maps this UART as
`"TXD" -> "J3:5", "RXD" -> "J3:6"`, while the tracked XDC says J3 pins **7 and
8**. Both resolve to `{A5, B5}`, oppositely assigned. Two sources disagree about
which connector pins carry the console, and this needs the DB_FPGA V5 schematic,
not inference — changing pin assignments on a guess is how a board is bricked.

Note the convention is already documented elsewhere and was already got wrong
once: `Board.scala:1126` records *"TXD/RXD were SWAPPED here before"* for the
MAX1000's FT2232H, establishing that `"TXD"` in a board mapping means the
**FPGA's** `ser_txd`. This is the same defect on a different board.

**FIXED and HARDWARE-PROVEN 2026-09-10.** Both causes were in `Board.scala`,
each against a convention documented in that same file: the RP2040 UART was
named from the BRIDGE's side (`"TXD"` means the FPGA's `ser_txd` — the rule
recorded at the MAX1000's FT2232H, *"TXD/RXD were SWAPPED here before"*), and
the reset key was `"sw2"` where `PinResolver` looks for `"reset"`.

`DoAll` 3/3 on the DB V5 at 2 Mbaud with the generated constraints, timing MET.

Guard: `spinalhdl/src/test/scala/jop/config/ConstraintDriftTest.scala` and
`ConnectorResolutionTest.scala`. The drift test did its job — it fired
*"a known gap is GONE — ser_txd, ser_rxd, resetn"* the moment the fix landed,
forcing the conversion to be reconsidered rather than forgotten. The resolution
test asserts the RESOLVED FPGA pins, so it survives any future renumbering; it
is red-proved on a crossed console, on a half-migration, and on two ports
sharing a pin.
